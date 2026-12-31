package app.prangon.android;
import android.content.*;import android.os.SystemClock;import android.webkit.*;import java.lang.reflect.*;import java.time.Duration;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.shadows.ShadowSystemClock;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class HybridUpdateBridgeTest {
 static final String A="11111111-1111-4111-8111-111111111111";
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static class Fake implements SupabaseApi.Transport{
  public SupabaseApi.Reply execute(String m,String p,java.util.Map<String,String> h,byte[] body)throws Exception{
   if(p.contains("grant_type=password"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_at",System.currentTimeMillis()/1000+3600,"user",SupabaseApi.json("id",A,"aud","authenticated")).toString());
   throw new AssertionError("Unexpected network");
  }
 }
 static Field f(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static void open(HybridBridge bridge,int version)throws Exception{Method m=HybridBridge.class.getDeclaredMethod("handleUpdate",long.class,WebMessagePort.class,String.class,String.class,JSONObject.class);m.setAccessible(true);m.invoke(bridge,0L,null,"fixture","update/open",new JSONObject().put("versionCode",version));}
 @Test public void explicitNativeGestureHomeAndExactVersionRequired()throws Exception{
  var controller=Robolectric.buildActivity(NativeActivity.class).setup().visible().windowFocusChanged(true);NativeActivity a=controller.get();
  SupabaseApi api=new SupabaseApi(new Store(),new Fake());api.login("fixture@example.invalid","FixturePassword1!");WebView web=(WebView)f(NativeActivity.class,"web").get(a);web.loadUrl(HybridAssets.ORIGIN+"/");
  NativePushController push=new NativePushController(a,api,Runnable::run,null);HybridBridge bridge=new HybridBridge(a,web,api,push,()->{},()->{});
  try{
   assertTrue(a.hasWindowFocus());String raw=new JSONObject().put("enabled",true).put("versionCode",17).put("versionName","1.3.1").put("downloadPath","/downloads/prangon-1.3.1.apk").put("sizeBytes",10000000).put("sha256","a".repeat(64)).put("releaseNotes",new JSONArray().put("New release")).toString();
   ReleaseUpdateChecker checker=new ReleaseUpdateChecker(a.getSharedPreferences("fixture-update-bridge",Context.MODE_PRIVATE),16,()->raw);assertNotNull(checker.check(System.currentTimeMillis()));f(HybridBridge.class,"updates").set(bridge,checker);
   f(NativeActivity.class,"lastGesture").setLong(a,0L);open(bridge,17);assertNull(Shadows.shadowOf(a).getNextStartedActivity());
   ShadowSystemClock.advanceBy(Duration.ofMillis(20));f(NativeActivity.class,"lastGesture").setLong(a,SystemClock.elapsedRealtime());
   open(bridge,18);assertNull(Shadows.shadowOf(a).getNextStartedActivity());
   web.loadUrl(HybridAssets.ORIGIN+"/messages");open(bridge,17);assertNull(Shadows.shadowOf(a).getNextStartedActivity());
   web.loadUrl(HybridAssets.ORIGIN+"/");f(NativeActivity.class,"lastGesture").setLong(a,SystemClock.elapsedRealtime());open(bridge,17);
   Intent started=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(started);assertEquals(Intent.ACTION_VIEW,started.getAction());assertEquals("https://prangon.lovable.app/downloads/prangon-1.3.1.apk",started.getDataString());assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE));assertNull(started.getPackage());
  }finally{bridge.close();push.close();controller.pause().stop().destroy();}
 }
}
