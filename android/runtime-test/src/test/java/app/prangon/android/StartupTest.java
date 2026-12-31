package app.prangon.android;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Resources;
import android.util.TypedValue;
import android.os.Looper;
import android.content.Context;
import android.widget.*;
import android.view.*;
import org.json.*;
import java.lang.reflect.Field;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,26,30,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class StartupTest {
 static final String ID="11111111-1111-4111-8111-111111111111";
 static boolean hasText(View v,String t){return findText(v,t)!=null;}
 static View exact(View v,String t){if(v instanceof TextView&&t.equals(((TextView)v).getText().toString()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=exact(((ViewGroup)v).getChildAt(i),t);if(found!=null)return found;}return null;}
 static boolean click(View v){if(v==null)return false;for(View x=v;x!=null;){if(x.isClickable()&&x.isEnabled())return x.performClick();ViewParent p=x.getParent();x=p instanceof View?(View)p:null;}return false;}
 static View waitDesc(NativeActivity a,String desc)throws Exception{long end=System.currentTimeMillis()+30000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();View v=findDesc(root(a),desc);if(v!=null&&v.isShown())return v;Thread.sleep(15);}throw new AssertionError("Missing "+desc);}

 static View findText(View v,String t){if(v instanceof TextView&&((TextView)v).getText().toString().contains(t))return v;if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;for(int i=0;i<group.getChildCount();i++){View r=findText(group.getChildAt(i),t);if(r!=null)return r;}}return null;}
 static View findDesc(View v,String t){if(t.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View r=findDesc(g.getChildAt(i),t);if(r!=null)return r;}}return null;}
 static List<EditText> inputs(View v){List<EditText> out=new ArrayList<>();if(v instanceof EditText)out.add((EditText)v);else if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)out.addAll(inputs(g.getChildAt(i)));}return out;}
 static View root(NativeActivity a){return a.findViewById(android.R.id.content);}
 static void waitText(NativeActivity a,String text)throws Exception{long end=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();if(hasText(root(a),text))return;Thread.sleep(10);}assertTrue("Missing "+text,hasText(root(a),text));}
 static void waitDialog(String title)throws Exception{long end=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Dialog d=ShadowDialog.getLatestDialog();if(d!=null&&d.isShowing()&&d.findViewById(android.R.id.content)!=null&&hasText(d.findViewById(android.R.id.content),title))return;Thread.sleep(15);}Dialog d=ShadowDialog.getLatestDialog();assertNotNull(d);assertTrue("Dialog missing "+title,hasText(d.findViewById(android.R.id.content),title));}
 static void session(SupabaseApi a)throws Exception{Field f=NativeSession.class.getDeclaredField("client");f.setAccessible(true);f.set(null,a);}
 @After public void clear()throws Exception{session(null);}
 @Test public void coldLaunchAndResume()throws Exception{
  session(null);var controller=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=controller.get();
  assertFalse(a.isFinishing());assertTrue(hasText(root(a),"Welcome back"));assertFalse(hasText(root(a),"couldn't start"));
  ActivityInfo info=a.getPackageManager().getActivityInfo(new ComponentName(a,NativeActivity.class),0);
  int starting=a.getResources().getIdentifier("PrangonStartingTheme","style",a.getPackageName());assertTrue("APK resources not loaded",starting!=0);assertEquals(starting,info.theme);
  Resources.Theme theme=a.getResources().newTheme();theme.applyStyle(starting,true);TypedValue value=new TypedValue();
  if(android.os.Build.VERSION.SDK_INT>=31){assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenAnimatedIcon,value,true));assertTrue(value.resourceId!=0);assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenBackground,value,true));}
  else{assertTrue(theme.resolveAttribute(android.R.attr.windowBackground,value,true));assertTrue(value.resourceId!=0);}
  controller.pause().resume();assertTrue(hasText(root(a),"Sign in"));controller.pause().stop().destroy();
 }
 @Test public void corruptSavedAuthDoesNotCrash()throws Exception{
  session(null);Context app=RuntimeEnvironment.getApplication();app.getSharedPreferences("native-auth-v1",Context.MODE_PRIVATE).edit().putString("iv","invalid").putString("session","invalid").commit();
  var c=Robolectric.buildActivity(NativeActivity.class).setup();assertTrue(hasText(root(c.get()),"Welcome back"));c.pause().stop().destroy();
 }
 static class Memory implements SupabaseApi.Store{String saved;public String load(){return saved;}public void save(String value){saved=value;}public void clear(){saved=null;}}
 @Test public void mockedSignInNavigation()throws Exception{
  Memory m=new Memory();SupabaseApi backend=new SupabaseApi(m,(method,url,headers,body)->{
   if(url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","test-token","refresh_token","refresh","expires_in",3600,"user",SupabaseApi.json("id",ID,"email","fixture@example.invalid")).toString());
   if(!"Bearer test-token".equals(headers.get("Authorization")))throw new AssertionError("Unauthenticated API");
   if(url.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",ID,"username","fixture","display_name","Fixture member","is_suspended",false,"posting_disabled",false)).toString());
   if(url.contains("/community_groups?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id","22222222-2222-4222-8222-222222222222","name","Fixture circle","privacy","public","category","General","description","Fixture community","created_by",ID,"members_count",1)).toString());
   return new SupabaseApi.Reply(200,"[]");
  });session(backend);
  var c=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=c.get();List<EditText> f=inputs(root(a));assertEquals(2,f.size());f.get(0).setText("fixture@example.invalid");f.get(1).setText("testPassword!");
  assertTrue(click(exact(root(a),"Sign in")));waitText(a,"What's on your mind?");assertTrue(backend.signedIn());assertTrue(hasText(root(a),"For you"));
  assertTrue(click(waitDesc(a,"Search")));waitDialog("Search");ShadowDialog.getLatestDialog().dismiss();Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertTrue(click(waitDesc(a,"Create")));waitDialog("New post");Dialog creator=ShadowDialog.getLatestDialog();
  assertTrue(click(exact(creator.getWindow().getDecorView(),"Story")));waitDialog("New story");
  assertTrue(click(exact(creator.getWindow().getDecorView(),"Choose music from Prangon Originals")));waitDialog("Velvet Sky");Dialog music=ShadowDialog.getLatestDialog();music.dismiss();creator.dismiss();Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertTrue(click(waitDesc(a,"Messages")));waitText(a,"Chats");assertTrue(click(waitDesc(a,"Create a note")));waitDialog("New note");Dialog note=ShadowDialog.getLatestDialog();assertTrue(click(exact(note.getWindow().getDecorView(),"Add music")));waitDialog("Velvet Sky");ShadowDialog.getLatestDialog().dismiss();note.dismiss();Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertTrue(click(waitDesc(a,"Back to home")));waitText(a,"What's on your mind?");
  assertTrue(click(waitDesc(a,"Circles")));waitText(a,"Fixture circle");
  assertTrue(click(waitDesc(a,"Notifications")));waitText(a,"Notifications");
  assertTrue(click(waitDesc(a,"Profile")));waitText(a,"Fixture member");
  assertTrue(click(waitDesc(a,"Home")));waitText(a,"What's on your mind?");
  c.pause().stop().destroy();
 }
}
