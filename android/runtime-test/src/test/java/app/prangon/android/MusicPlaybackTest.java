package app.prangon.android;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import android.app.Activity;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.time.Duration;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk={23,35},qualifiers="w360dp-h800dp")
public class MusicPlaybackTest{
 static void idle(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
 @Test public void realPlayerLifecycleWithShadowAudioEngine()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();
  File folder=new File(System.getProperty("prangon.music.dir"));
  JSONArray rows=new JSONArray(new String(Files.readAllBytes(new File(folder,"catalog.json").toPath()),"UTF-8"));
  NativeMusicCatalog c=new NativeMusicCatalog(rows,name->{File f=new File(folder,name);return new AssetFileDescriptor(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY),0,f.length());});
  assertEquals(8,c.tracks().size());assertNull(c.note("Legacy title"));assertNull(c.note("prangon-music:no-such-track"));
  assertNull(c.story(SupabaseApi.json("music",SupabaseApi.json("id","../evil","offsetMs",0,"volume",1)),6000));
  assertNull(c.story(SupabaseApi.json("music",SupabaseApi.json("id","velvet-sky","offsetMs",0,"volume",2)),6000));
  NativeMusicCatalog.Track track=c.track("velvet-sky");assertNotNull(track);
  ShadowMediaPlayer.setMediaInfoProvider(ds->new ShadowMediaPlayer.MediaInfo(track.durationMs,0));
  final ShadowMediaPlayer[] latest={null};
  ShadowMediaPlayer.setCreateListener((mp,shadow)->latest[0]=shadow);
  AudioManager am=(AudioManager)a.getSystemService(Context.AUDIO_SERVICE);
  Shadows.shadowOf(am).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
  final boolean[] state={false};final String[] error={null};
  NativeMusicPlayer p=new NativeMusicPlayer(a,c);
  p.play(new NativeMusicCatalog.Selection(track,5000,.4f,6000),6000,null,(playing,e)->{state[0]=playing;error[0]=e;});
  idle(800);assertNull(error[0]);assertTrue(p.playing());assertTrue(state[0]);assertNotNull(latest[0]);assertTrue(latest[0].isReallyPlaying());assertEquals(.4f,latest[0].getLeftVolume(),.02f);assertTrue(latest[0].getCurrentPositionRaw()>=5000);
  idle(6500);assertFalse("six-second clip stops",p.playing());assertFalse(state[0]);
  // A story's soundtrack follows video pause/seek and can never run past clip.
  final boolean[] videoPlaying={true};final int[] position={0};
  NativeMusicPlayer.Position video=new NativeMusicPlayer.Position(){public boolean playing(){return videoPlaying[0];}public int positionMs(){return position[0];}};
  p.play(new NativeMusicCatalog.Selection(track,2000,.7f,12000),12000,video,(playing,e)->error[0]=e);idle(600);assertTrue(p.playing());assertTrue(latest[0].isReallyPlaying());
  videoPlaying[0]=false;idle(400);assertFalse("soundtrack pauses with video",latest[0].isReallyPlaying());
  position[0]=3000;videoPlaying[0]=true;idle(800);assertTrue("soundtrack resumes",latest[0].isReallyPlaying());assertTrue("seek follows video position",latest[0].getCurrentPositionRaw()>=4500);
  position[0]=12000;idle(300);assertFalse("video clip boundary stops",p.playing());
  // New note or preview stops an older music player; explicit lifecycle pause
  // removes the pending timer and releases the current platform player.
  p.play(new NativeMusicCatalog.Selection(track,0,1f,15000),15000,null,(playing,e)->{});idle(200);
  NativeMusicPlayer other=new NativeMusicPlayer(a,c);other.play(new NativeMusicCatalog.Selection(track,0,1f,15000),15000,null,(playing,e)->{});idle(200);assertFalse(p.playing());assertTrue(other.playing());other.stop();idle(1000);assertFalse(other.playing());
 }
}
