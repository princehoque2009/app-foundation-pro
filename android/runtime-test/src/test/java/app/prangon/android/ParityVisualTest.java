package app.prangon.android;
import android.app.Dialog;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import java.io.*;
import java.util.*;
import java.lang.reflect.Field;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParityVisualTest {
 static final String ME="11111111-1111-4111-8111-111111111111",ARI="22222222-2222-4222-8222-222222222222",PID="33333333-3333-4333-8333-333333333333";
 static final String PHOTO=SupabaseApi.BASE+"/storage/v1/object/public/post-media/"+ARI+"/synthetic.png";
 private File out;private static JSONObject person(String id,String name,String username)throws Exception{return SupabaseApi.json("id",id,"display_name",name,"username",username,"bio","Learning, creating and sharing the little things.","account_type","public","profile_theme","default","is_verified",false,"followers_count",84,"following_count",126,"avatar_url",null,"cover_photo_url",null,"is_suspended",false,"posting_disabled",false,"messaging_disabled",false);}
 private void save(View root,String name,NativeActivity a)throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();float density=a.getResources().getDisplayMetrics().density;
  int w=Math.round(390*density),h=Math.round(844*density);
  // Layout twice so media natural-size updates and one-line story row stabilize.
  for(int i=0;i<3;i++){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xfff9f7f6);root.draw(canvas);File target=new File(out,"framework-"+name+".png");try(FileOutputStream stream=new FileOutputStream(target)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));}assertTrue(target.length()>10000);bitmap.recycle();
 }
 static View findExact(View v,String t){if(v instanceof TextView&&((TextView)v).getText().toString().equals(t))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=findExact(g.getChildAt(i),t);if(found!=null)return found;}}return null;}
 @Test public void actualNativeHomeAndNavigation()throws Exception{
  Assume.assumeTrue(System.getProperty("prangon.preview.dir")!=null);out=new File(System.getProperty("prangon.preview.dir"));assertTrue(out.exists()||out.mkdirs());
  StartupTest.Memory m=new StartupTest.Memory();JSONObject own=person(ME,"Demo user","demo"),arif=person(ARI,"Arif Rahman","arif");
  JSONObject post=SupabaseApi.json("id",PID,"user_id",ARI,"caption","A slow morning, a little sunlight, and a reminder to find joy in the everyday.","profiles",arif,"media_url",PHOTO,"media_type","image","visibility","public","post_media",new JSONArray().put(SupabaseApi.json("id","media-1","media_url",PHOTO,"media_type","image","display_order",0)),"created_at",new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX").format(new java.util.Date()),"likes_count",12,"comments_count",3,"is_archived",false,"circle_id",null,"is_reel",false);
  SupabaseApi api=new SupabaseApi(m,(method,url,headers,body)->{
    if(url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",ME,"email","fixture@example.invalid")).toString());
    if(!"Bearer fixture-token".equals(headers.get("Authorization")))throw new AssertionError("Unexpected unauthenticated request");
    if(url.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(own).toString());
    if(url.contains("/posts?"))return new SupabaseApi.Reply(200,new JSONArray().put(post).toString());
    if(url.contains("/functions/v1/personalized-feed"))return new SupabaseApi.Reply(200,SupabaseApi.json("posts",new JSONArray().put(post),"hasMore",false).toString());
    if(url.contains("/community_groups?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id","88888888-8888-4888-8888-888888888888","name","Creative minds","privacy","public","category","Art","description","A place to share ideas and make things together.","created_by",ME,"members_count",128,"created_at","2026-12-20T09:00:00Z")).toString());
    if(url.contains("/notifications?")){JSONArray alerts=new JSONArray();for(int i=0;i<30;i++)alerts.put(SupabaseApi.json("id","aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa","title","New message","message","sent you a message","from_user",arif,"is_read",false,"created_at","2026-12-31T09:05:00Z"));return new SupabaseApi.Reply(200,alerts.toString());}
    return new SupabaseApi.Reply(200,"[]");
  });StartupTest.session(api);
  var c=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=c.get();StartupTest.waitText(a,"Welcome back");save(StartupTest.root(a),"login",a);
  Field cache=NativeActivity.class.getDeclaredField("imageCache");cache.setAccessible(true);((Map<String,Bitmap>)cache.get(a)).put(ME+"|"+PHOTO,BitmapFactory.decodeFile(new File(out,"fixture.png").getAbsolutePath()));
  List<EditText> inputs=StartupTest.inputs(StartupTest.root(a));inputs.get(0).setText("fixture@example.invalid");inputs.get(1).setText("fixturePassword1!");assertTrue(findExact(StartupTest.root(a),"Sign in").performClick());
  StartupTest.waitText(a,"A slow morning");assertTrue(StartupTest.hasText(StartupTest.root(a),"For you"));assertTrue(StartupTest.hasText(StartupTest.root(a),"What's on your mind?"));assertTrue(StartupTest.hasText(StartupTest.root(a),"Your Story"));assertNotNull(StartupTest.findDesc(StartupTest.root(a),"Reels"));assertNotNull(StartupTest.findDesc(StartupTest.root(a),"Create"));
  save(StartupTest.root(a),"home",a);
  StartupTest.findDesc(StartupTest.root(a),"Profile").performClick();StartupTest.waitText(a,"Demo user");save(StartupTest.root(a),"profile",a);
  StartupTest.findDesc(StartupTest.root(a),"Circles").performClick();StartupTest.waitText(a,"Creative minds");save(StartupTest.root(a),"circles",a);
  c.pause().stop().destroy();StartupTest.session(null);
 }
}
