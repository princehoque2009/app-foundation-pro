package app.prangon.android;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.os.*;
import java.lang.ref.WeakReference;

/** Foreground-only local music playback. A single active player across
 * Notes/Stories/picker, bounded clip timing, no network or persistent audio. */
final class NativeMusicPlayer {
    interface Listener{void state(boolean playing,String error);}
    interface Position{boolean playing();int positionMs();}
    private static WeakReference<NativeMusicPlayer> active=new WeakReference<>(null);
    private final AudioManager audio;private final NativeMusicCatalog catalog;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaPlayer player;private int generation,clip,offset,actualDuration;
    private NativeMusicCatalog.Selection selected;private Listener listener;private Position source;
    private boolean prepared,seeking,started,focus;private Runnable timer;
    private final AudioManager.OnAudioFocusChangeListener focusListener=change->{if(change<0)stop();};
    NativeMusicPlayer(Context context,NativeMusicCatalog catalog){this.catalog=catalog;audio=(AudioManager)context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);}
    boolean playing(){return player!=null;}
    String trackId(){return selected==null?null:selected.track.id;}
    void play(NativeMusicCatalog.Selection select,int length,Position video,Listener callback){
        stop();if(select==null||length<=0)return;NativeMusicPlayer prior=active.get();if(prior!=null&&prior!=this)prior.stop();active=new WeakReference<>(this);
        int token=++generation;selected=select.fit(length);listener=callback;source=video;clip=NativeMusicMetadata.clip(length,selected.track.durationMs);offset=selected.offsetMs;
        if(audio!=null&&source==null){try{focus=audio.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}catch(Exception ignored){}if(!focus){finish("Audio focus unavailable.");return;}}
        MediaPlayer mp;try{mp=new MediaPlayer();player=mp;}catch(Exception e){finish("Music player unavailable.");return;}
        try(AssetFileDescriptor fd=catalog.open(selected.track)){
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
            mp.setOnPreparedListener(p->{if(!valid(p,token))return;try{prepared=true;actualDuration=Math.max(1,p.getDuration());clip=Math.min(clip,actualDuration);offset=NativeMusicMetadata.offset(offset,actualDuration,clip);p.setVolume(selected.volume,selected.volume);p.setLooping(false);int relative=relative();if(relative>=clip){finish(null);return;}if(offset+relative==0){if(source==null||source.playing()){p.start();started=true;}notifyState(true,null);schedule(token);}else seek(p,offset+relative);}catch(Exception e){finish("Music couldn't be played.");}});
            mp.setOnSeekCompleteListener(p->{if(!valid(p,token))return;seeking=false;try{if(source==null||source.playing()){p.start();started=true;}notifyState(true,null);schedule(token);}catch(Exception e){finish("Music couldn't be played.");}});
            mp.setOnCompletionListener(p->{if(valid(p,token))finish(null);});
            mp.setOnErrorListener((p,w,e)->{if(valid(p,token))finish("Music couldn't be played.");return true;});
            notifyState(true,null);mp.prepareAsync();
        }catch(Exception ex){finish("Track unavailable.");}
    }
    private int relative(){if(source==null)return 0;try{return Math.max(0,source.positionMs());}catch(Exception e){return clip;}}
    private boolean valid(MediaPlayer p,int token){return player==p&&generation==token;}
    private void seek(MediaPlayer p,int position){seeking=true;p.seekTo(Math.max(0,Math.min(actualDuration-1,position)));}
    private void schedule(int token){
        if(timer!=null)handler.removeCallbacks(timer);
        timer=()->tick(token);handler.postDelayed(timer,120);
    }
    private void tick(int token){
        MediaPlayer p=player;if(p==null||generation!=token||!prepared)return;
        try{
            if(source==null){if(p.getCurrentPosition()>=offset+clip){finish(null);return;}}
            else{
                int relative=relative();if(relative>=clip){finish(null);return;}
                if(!source.playing()){if(p.isPlaying())p.pause();}
                else if(!seeking){int target=offset+relative;if(Math.abs(target-p.getCurrentPosition())>650){if(p.isPlaying())p.pause();seek(p,target);}else if(!p.isPlaying()){p.start();started=true;}}
            }
            schedule(token);
        }catch(Exception e){finish("Music couldn't be played.");}
    }
    private void notifyState(boolean playing,String error){Listener l=listener;if(l!=null)l.state(playing,error);}
    private void finish(String error){Listener l=listener;release();if(l!=null)l.state(false,error);}
    void stop(){finish(null);}
    private void release(){generation++;if(timer!=null)handler.removeCallbacks(timer);timer=null;MediaPlayer old=player;player=null;if(old!=null){try{old.setOnPreparedListener(null);old.setOnSeekCompleteListener(null);old.setOnCompletionListener(null);old.setOnErrorListener(null);old.release();}catch(Exception ignored){}}if(focus&&audio!=null)try{audio.abandonAudioFocus(focusListener);}catch(Exception ignored){}focus=false;prepared=false;seeking=false;started=false;selected=null;source=null;listener=null;if(active.get()==this)active.clear();}
}
