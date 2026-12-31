package app.prangon.android;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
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
import static org.junit.Assert.*;
/** Actual Android framework View layout/drawing, synthetic records only.
 * Not a physical device screenshot or a website rendering. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VisualPreviewTest {
 static final String ME="11111111-1111-4111-8111-111111111111",MAYA="22222222-2222-4222-8222-222222222222",ARI="33333333-3333-4333-8333-333333333333";
 private File out;
 private static JSONObject person(String id,String name,String username)throws Exception{return SupabaseApi.json("id",id,"display_name",name,"username",username,"bio","Learning, creating and sharing the little things.","account_type","public","profile_theme","default","is_verified",false,"followers_count",84,"following_count",126,"avatar_url",null,"cover_photo_url",null,"is_suspended",false,"posting_disabled",false,"messaging_disabled",false);}
 private static JSONObject post(String id,JSONObject who,String caption,int likes,int comments)throws Exception{return SupabaseApi.json("id",id,"user_id",who.getString("id"),"caption",caption,"profiles",who,"media_url",null,"media_type",null,"visibility","public","post_media",new JSONArray(),"created_at","2026-12-31T09:05:00Z","likes_count",likes,"comments_count",comments,"is_archived",false,"circle_id",null,"is_reel",false);}
 private void save(View root,String name,NativeActivity a)throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  float density=a.getResources().getDisplayMetrics().density;
  int w=Math.round(393*density),h=Math.round(852*density);
  root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
  root.layout(0,0,w,h);Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xfff7f6f5);root.draw(canvas);
  File target=new File(out,"framework-"+name+".png");
  try(FileOutputStream stream=new FileOutputStream(target)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));}
  bitmap.recycle();assertTrue(target.length()>10000);
 }
 @Test public void renderNativeFixtureScreens()throws Exception{
  String dir=System.getProperty("prangon.preview.dir");Assume.assumeTrue(dir!=null&&!dir.isEmpty());out=new File(dir);assertTrue(out.exists()||out.mkdirs());
  StartupTest.Memory m=new StartupTest.Memory();JSONObject own=person(ME,"Rafi Ahmed","rafi.design"),maya=person(MAYA,"Maya Rahman","maya.notes"),ari=person(ARI,"Ari Khan","ari.creates");
  SupabaseApi api=new SupabaseApi(m,(method,url,headers,body)->{
    if(url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",ME,"email","fixture@example.invalid")).toString());
    if(url.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(own).toString());
    if(url.contains("/posts?")){
      JSONArray data=new JSONArray();
      if(url.contains("user_id=eq."+ME))data.put(post("55555555-5555-4555-8555-555555555555",own,"A little progress every day adds up. Excited to share what I'm working on!",23,4));
      else data.put(post("66666666-6666-4666-8666-666666666666",maya,"A slow morning, a good coffee, and a fresh start. What are you looking forward to today?",24,7)).put(post("77777777-7777-4777-8777-777777777777",ari,"Made something new today. The best part was sharing the process with friends.",18,3));
      return new SupabaseApi.Reply(200,data.toString());
    }
    if(url.contains("/community_groups?")){
     JSONArray groups=new JSONArray().put(SupabaseApi.json("id","88888888-8888-4888-8888-888888888888","name","Creative minds","privacy","public","category","General","description","A place to share ideas and make things together.","created_by",ME,"members_count",128,"created_at","2026-12-20T09:00:00Z")).put(SupabaseApi.json("id","99999999-9999-4999-8999-999999999999","name","Campus life","privacy","public","category","Education","description","Classes, clubs and campus conversations.","created_by",MAYA,"members_count",74,"created_at","2026-12-18T09:00:00Z"));
     return new SupabaseApi.Reply(200,groups.toString());
    }
    if(url.contains("/notifications?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id","aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa","title","New message","message","sent you a message","from_user",maya,"is_read",false,"created_at","2026-12-31T09:05:00Z")).toString());
    return new SupabaseApi.Reply(200,"[]");
  });StartupTest.session(api);
  var c=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=c.get();
  StartupTest.waitText(a,"Welcome back");save(StartupTest.root(a),"login",a);
  List<EditText> inputs=StartupTest.inputs(StartupTest.root(a));inputs.get(0).setText("fixture@example.invalid");inputs.get(1).setText("fixturePassword1!");StartupTest.findText(StartupTest.root(a),"Sign in").performClick();
  StartupTest.waitText(a,"Latest posts");save(StartupTest.root(a),"home",a);
  StartupTest.findDesc(StartupTest.root(a),"Profile").performClick();StartupTest.waitText(a,"Rafi Ahmed");save(StartupTest.root(a),"profile",a);
  StartupTest.findDesc(StartupTest.root(a),"Circles").performClick();StartupTest.waitDialog("Creative minds");
  Dialog circle=ShadowDialog.getLatestDialog();save(circle.getWindow().getDecorView(),"circles",a);circle.dismiss();
  c.pause().stop().destroy();StartupTest.session(null);
 }
}
