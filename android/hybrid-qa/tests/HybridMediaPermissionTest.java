package app.prangon.android;
import android.Manifest;import android.content.pm.PackageManager;import android.net.Uri;import android.os.SystemClock;import android.app.Activity;import android.webkit.*;import java.lang.reflect.*;import java.util.*;import java.time.Duration;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;import org.robolectric.shadows.ShadowSystemClock;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class HybridMediaPermissionTest {
 static final String A="11111111-1111-4111-8111-111111111111",B="22222222-2222-4222-8222-222222222222";
 static final String AUDIO=PermissionRequest.RESOURCE_AUDIO_CAPTURE,VIDEO=PermissionRequest.RESOURCE_VIDEO_CAPTURE;
 static final String MIC=Manifest.permission.RECORD_AUDIO,CAMERA=Manifest.permission.CAMERA;
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static class Transport implements SupabaseApi.Transport{
  String actor=A;
  public SupabaseApi.Reply execute(String m,String p,Map<String,String> h,byte[] bytes)throws Exception{
   if(p.contains("grant_type=password"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-"+actor,"refresh_token","fixture-refresh","expires_at",System.currentTimeMillis()/1000+3600,"user",SupabaseApi.json("id",actor,"aud","authenticated")).toString());
   if(p.contains("/logout"))return new SupabaseApi.Reply(200,"{}");
   throw new AssertionError("Unexpected request");
  }
 }
 static class Request extends PermissionRequest{
  final Uri origin;final String[] resources;String[] granted;boolean denied;int requests;
  Request(String origin,String... resources){this.origin=Uri.parse(origin);this.resources=resources;}
  @Override public Uri getOrigin(){return origin;} @Override public String[] getResources(){return resources;}
  @Override public void grant(String[] values){assertFalse(denied);assertNull(granted);granted=values.clone();requests++;}
  @Override public void deny(){assertNull(granted);assertFalse(denied);denied=true;requests++;}
 }
 static Field field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static void invoke(NativeActivity a,String name,Class<?>[] types,Object... values)throws Exception{Method m=NativeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(a,values);}
 static void gesture(NativeActivity a)throws Exception{ShadowSystemClock.advanceBy(Duration.ofMillis(20));field(NativeActivity.class,"lastGesture").setLong(a,SystemClock.elapsedRealtime());}
 static Object pending(NativeActivity a)throws Exception{return field(NativeActivity.class,"pendingMedia").get(a);}
 static int code(NativeActivity a)throws Exception{Object p=pending(a);assertNotNull(p);return field(p.getClass(),"code").getInt(p);}
 static WebView web(NativeActivity a)throws Exception{return (WebView)field(NativeActivity.class,"web").get(a);}
 static void request(NativeActivity a,Request r)throws Exception{invoke(a,"requestWebMedia",new Class[]{PermissionRequest.class},r);}
 static void callback(NativeActivity a,int code,String[] permissions,int[] results)throws Exception{
  // Dispatch through the actual Android framework path; it clears the
  // system's one-in-flight permission-request bit before Activity callback.
  android.content.Intent intent=new android.content.Intent();
  intent.putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES",permissions);
  intent.putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS",results);
  Method dispatch=Activity.class.getDeclaredMethod("dispatchRequestPermissionsResult",int.class,android.content.Intent.class);
  dispatch.setAccessible(true);dispatch.invoke(a,code,intent);
 }
 static void grant(NativeActivity a,String... p){Shadows.shadowOf(a.getApplication()).grantPermissions(p);}
 static void revoke(NativeActivity a,String... p){Shadows.shadowOf(a.getApplication()).denyPermissions(p);}
 static class Fixture{
  final ActivityController<NativeActivity> controller=Robolectric.buildActivity(NativeActivity.class).setup();final NativeActivity a=controller.get();final Transport t=new Transport();final SupabaseApi api=new SupabaseApi(new Store(),t);
  Fixture()throws Exception{api.login("fixture@example.invalid","FixturePassword1!");field(NativeActivity.class,"api").set(a,api);web(a).loadUrl(HybridAssets.ORIGIN+"/messages");gesture(a);}
  void dispose(){controller.pause().stop().destroy();}
 }
 @Test public void repeatedAlreadyGrantedResourcesNeverRequestOsAgain()throws Exception{
  Fixture f=new Fixture();try{
   grant(f.a,MIC,CAMERA);assertEquals(PackageManager.PERMISSION_GRANTED,f.a.checkSelfPermission(MIC));
   Request one=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,one);assertArrayEquals(new String[]{AUDIO},one.granted);assertNull(pending(f.a));assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
   gesture(f.a);Request two=new Request(HybridAssets.ORIGIN,VIDEO,AUDIO);request(f.a,two);assertArrayEquals(new String[]{VIDEO,AUDIO},two.granted);assertNull(pending(f.a));assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());
   revoke(f.a,CAMERA);gesture(f.a);Request three=new Request(HybridAssets.ORIGIN,VIDEO);request(f.a,three);assertNotNull(pending(f.a));assertNull(three.granted);int c=code(f.a);callback(f.a,c,new String[]{CAMERA},new int[]{PackageManager.PERMISSION_DENIED});assertTrue(three.denied);assertNull(pending(f.a));
  }finally{f.dispose();}
 }
 @Test public void missingPermissionUsesOnlyOsPromptAndPartialDenialIsRespected()throws Exception{
  Fixture f=new Fixture();try{
   revoke(f.a,MIC,CAMERA);Request both=new Request(HybridAssets.ORIGIN,AUDIO,VIDEO);request(f.a,both);assertNull(both.granted);assertNotNull(pending(f.a));assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());int c=code(f.a);
   grant(f.a,MIC);callback(f.a,c,new String[]{MIC,CAMERA},new int[]{PackageManager.PERMISSION_GRANTED,PackageManager.PERMISSION_DENIED});assertArrayEquals(new String[]{AUDIO},both.granted);assertFalse(both.denied);
   revoke(f.a,MIC);gesture(f.a);Request denied=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,denied);assertNotEquals(c,code(f.a));callback(f.a,code(f.a),new String[]{MIC},new int[]{PackageManager.PERMISSION_DENIED});assertTrue(denied.denied);
  }finally{f.dispose();}
 }
 @Test public void untrustedOriginNoGestureUnknownAndUnsignedAreDenied()throws Exception{
  Fixture f=new Fixture();try{grant(f.a,MIC,CAMERA);
   Request unknown=new Request(HybridAssets.ORIGIN,AUDIO,PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID);request(f.a,unknown);assertTrue(unknown.denied);
   Request remote=new Request("https://evil.invalid",AUDIO);request(f.a,remote);assertTrue(remote.denied);
   field(NativeActivity.class,"lastGesture").setLong(f.a,0L);Request noGesture=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,noGesture);assertTrue(noGesture.denied);
   gesture(f.a);web(f.a).loadUrl("https://evil.invalid/");Request topLevel=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,topLevel);assertTrue(topLevel.denied);
   web(f.a).loadUrl(HybridAssets.ORIGIN+"/messages");gesture(f.a);f.api.clear();Request unsigned=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,unsigned);assertTrue(unsigned.denied);assertNull(pending(f.a));
  }finally{f.dispose();}
 }
 @Test public void staleCallbackCanceledNavigationOrActorSwitchCannotGrant()throws Exception{
  Fixture f=new Fixture();try{
   revoke(f.a,MIC);Request old=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,old);int oldCode=code(f.a);
   invoke(f.a,"cancelWebMedia",new Class[]{});assertTrue(old.denied);callback(f.a,oldCode,new String[]{MIC},new int[]{PackageManager.PERMISSION_DENIED});gesture(f.a);Request next=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,next);int newCode=code(f.a);assertNotEquals(oldCode,newCode);
   grant(f.a,MIC);callback(f.a,oldCode,new String[]{MIC},new int[]{PackageManager.PERMISSION_GRANTED});assertNull(next.granted);assertEquals(newCode,code(f.a));
   // Callback for correct request but different document must fail closed.
   web(f.a).loadUrl(HybridAssets.ORIGIN+"/profile");callback(f.a,newCode,new String[]{MIC},new int[]{PackageManager.PERMISSION_GRANTED});assertTrue(next.denied);assertNull(pending(f.a));
   revoke(f.a,MIC);web(f.a).loadUrl(HybridAssets.ORIGIN+"/messages");gesture(f.a);Request actor=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,actor);int actorCode=code(f.a);
   f.api.logout();f.t.actor=B;f.api.login("fixture2@example.invalid","FixturePassword1!");grant(f.a,MIC);callback(f.a,actorCode,new String[]{MIC},new int[]{PackageManager.PERMISSION_GRANTED});assertTrue(actor.denied);assertNull(pending(f.a));
  }finally{f.dispose();}
 }
 @Test public void canceledOrDestroyedRequestIgnoresLateCallback()throws Exception{
  Fixture f=new Fixture();try{
   revoke(f.a,MIC);Request first=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,first);int c=code(f.a);
   @SuppressWarnings("unchecked") Set<PermissionRequest> cancelled=(Set<PermissionRequest>)field(NativeActivity.class,"cancelledMedia").get(f.a);cancelled.add(first);field(NativeActivity.class,"pendingMedia").set(f.a,null);
   grant(f.a,MIC);callback(f.a,c,new String[]{MIC},new int[]{PackageManager.PERMISSION_GRANTED});assertEquals(0,first.requests);assertNull(pending(f.a));
   revoke(f.a,MIC);gesture(f.a);Request destroyed=new Request(HybridAssets.ORIGIN,AUDIO);request(f.a,destroyed);int oldCode=code(f.a);
   f.controller.pause().stop().destroy();assertTrue(destroyed.denied);callback(f.a,oldCode,new String[]{MIC},new int[]{PackageManager.PERMISSION_GRANTED});assertNull(destroyed.granted);assertEquals(1,destroyed.requests);
  }finally{if(!f.a.isDestroyed())f.dispose();}
 }
}
