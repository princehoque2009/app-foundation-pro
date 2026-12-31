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
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w390dp-h844dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CircleVisualParityTest {
 static final String ME="11111111-1111-4111-8111-111111111111",G="88888888-8888-4888-8888-888888888888",MID="99999999-9999-4999-8999-999999999999",PID="33333333-3333-4333-8333-333333333333";
 private File out;
 private void save(View root,String name,NativeActivity a)throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();float density=a.getResources().getDisplayMetrics().density;int w=Math.round(390*density),h=Math.round(844*density);
  for(int i=0;i<3;i++){root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);Shadows.shadowOf(Looper.getMainLooper()).idle();}
  Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xfff9f7f6);root.draw(canvas);
  File target=new File(out,"framework-"+name+".png");try(FileOutputStream stream=new FileOutputStream(target)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));}assertTrue(target.length()>10000);bitmap.recycle();
 }
 private View clickableText(View view,String s){if(view instanceof TextView&&view.isClickable()&&s.equals(((TextView)view).getText().toString()))return view;if(view instanceof ViewGroup){ViewGroup vg=(ViewGroup)view;for(int i=0;i<vg.getChildCount();i++){View r=clickableText(vg.getChildAt(i),s);if(r!=null)return r;}}return null;}
 @Test public void mountedDirectoryFiltersAndDetail()throws Exception{
  Assume.assumeTrue(System.getProperty("prangon.preview.dir")!=null);out=new File(System.getProperty("prangon.preview.dir"));assertTrue(out.exists()||out.mkdirs());StartupTest.Memory m=new StartupTest.Memory();
  JSONObject own=SupabaseApi.json("id",ME,"display_name","Demo user","username","demo","bio","Photography notes.","account_type","public","profile_theme","default","is_verified",false,"followers_count",0,"following_count",0,"avatar_url",null,"cover_photo_url",null,"is_suspended",false,"posting_disabled",false,"messaging_disabled",false);
  JSONObject group=SupabaseApi.json("id",G,"name","Photography","privacy","public","category","Art","description","A place for creative photos","created_by",ME,"members_count",4,"posts_count",0,"created_at","2026-12-20T09:00:00Z");
  JSONObject home=SupabaseApi.json("id",PID,"user_id",ME,"caption","Circle smoke test","profiles",own,"media_url",null,"media_type",null,"visibility","public","post_media",new JSONArray(),"created_at","2026-12-31T09:05:00Z","likes_count",0,"comments_count",0,"is_archived",false,"circle_id",null,"is_reel",false);
  SupabaseApi api=new SupabaseApi(m,(method,url,headers,body)->{
   if(url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",ME,"email","fixture@example.invalid")).toString());
   if(!"Bearer fixture-token".equals(headers.get("Authorization")))throw new AssertionError("Unexpected unauthenticated request");
   if(!method.equals("GET")&&!url.contains("/functions/v1/"))throw new AssertionError("Unexpected fixture write: "+url);
   if(url.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(own).toString());
   if(url.contains("/posts?"))return new SupabaseApi.Reply(200,new JSONArray().put(home).toString());
   if(url.contains("/functions/v1/personalized-feed"))return new SupabaseApi.Reply(200,SupabaseApi.json("posts",new JSONArray().put(home),"hasMore",false).toString());
   if(url.contains("/community_groups?"))return new SupabaseApi.Reply(200,new JSONArray().put(group).toString());
   if(url.contains("/community_group_members?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",MID,"group_id",G,"user_id",ME,"role","admin","joined_at","2026-12-20T09:00:00Z")).toString());
   return new SupabaseApi.Reply(200,"[]");
  });StartupTest.session(api);
  var controller=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=controller.get();StartupTest.waitText(a,"Welcome back");
  List<EditText> inputs=StartupTest.inputs(StartupTest.root(a));inputs.get(0).setText("fixture@example.invalid");inputs.get(1).setText("fixturePassword1!");StartupTest.findText(StartupTest.root(a),"Sign in").performClick();StartupTest.waitText(a,"Circle smoke test");
  StartupTest.findDesc(StartupTest.root(a),"Circles").performClick();StartupTest.waitText(a,"Photography");assertNotNull(StartupTest.findDesc(StartupTest.root(a),"Home"));save(StartupTest.root(a),"circles-directory",a);
  StartupTest.findDesc(StartupTest.root(a),"Filter circles").performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(StartupTest.hasText(StartupTest.root(a),"Visibility"));assertTrue(StartupTest.hasText(StartupTest.root(a),"Sort by"));save(StartupTest.root(a),"circles-filters",a);
  StartupTest.findDesc(StartupTest.root(a),"Open Photography").performClick();StartupTest.waitDialog("Photography");Dialog dialog=ShadowDialog.getLatestDialog();View root=dialog.getWindow().getDecorView();
  assertTrue(StartupTest.hasText(root,"No matching posts"));assertTrue(StartupTest.hasText(root,"Write something to this Circle"));save(root,"circles-detail",a);
  View members=clickableText(root,"Members");assertNotNull(members);members.performClick();StartupTest.waitDialog("Member directory");StartupTest.waitDialog("Demo user");save(dialog.getWindow().getDecorView(),"circles-members",a);
  View about=clickableText(dialog.getWindow().getDecorView(),"About");assertNotNull(about);about.performClick();StartupTest.waitDialog("About Photography");save(dialog.getWindow().getDecorView(),"circles-about",a);
  StartupTest.findDesc(dialog.getWindow().getDecorView(),"Circles").performClick();StartupTest.waitText(a,"Photography");assertNotNull(StartupTest.findDesc(StartupTest.root(a),"Home"));controller.pause().stop().destroy();StartupTest.session(null);
 }
}
