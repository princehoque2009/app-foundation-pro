package app.prangon.android;
import android.Manifest;import android.app.Activity;import android.content.Context;import android.content.pm.PackageManager;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.Shadows;import java.util.concurrent.*;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class NativePushConsentTest {
 static final String A="11111111-1111-4111-8111-111111111111",B="22222222-2222-4222-8222-222222222222";
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static class Transport implements SupabaseApi.Transport{
  String actor=A;int registered,unregistered;
  public SupabaseApi.Reply execute(String m,String p,java.util.Map<String,String> h,byte[] bytes)throws Exception{
   if(p.contains("grant_type=password"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-"+actor,"refresh_token","fixture-refresh","expires_at",System.currentTimeMillis()/1000+3600,"user",SupabaseApi.json("id",actor,"aud","authenticated")).toString());
   if(p.contains("/logout"))return new SupabaseApi.Reply(200,"{}");
   if(p.contains("/register_native_push_device")){registered++;return new SupabaseApi.Reply(200,"true");}
   if(p.contains("/unregister_native_push_device")){unregistered++;return new SupabaseApi.Reply(200,"true");}
   throw new AssertionError("Unexpected request");
  }
 }
 static class Driver implements NativePushController.Driver{
  NativePushController.Result pending;int calls;boolean init;
  public void token(Context c,NativePushController.Result r){calls++;pending=r;}
  public void autoInit(boolean b){init=b;}public void deleteToken(){}
  void complete(){NativePushController.Result r=pending;pending=null;r.complete("fixture-token-012345678901234567890",null);}
 }
 @Test public void explicitConsentRecreationOptOutAndStaleActor()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();Transport t=new Transport();SupabaseApi api=new SupabaseApi(new Store(),t);api.login("fixture@example.invalid","FixturePassword1!");Driver driver=new Driver();
  Shadows.shadowOf(a.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
  // Framework shadows allow notifications by default; permission fixture is granted explicitly.
  assertTrue(NativePushController.permission(a));NativePushController c=new NativePushController(a,api,Runnable::run,driver);long ea=api.browserAuthEpoch();
  c.resume();assertEquals(0,driver.calls);c.enableFor(A,ea);assertTrue(c.pending(A,ea));assertEquals(0,t.registered);driver.complete();assertTrue(NativePushController.opted(a,A));assertEquals(1,t.registered);assertFalse(c.pending(A,ea));
  c.close();assertTrue(NativePushController.opted(a,A));assertEquals(0,t.unregistered);NativePushController recreated=new NativePushController(a,api,Runnable::run,driver);recreated.resume();assertEquals(1,driver.calls);assertTrue(NativePushController.opted(a,A));
  recreated.disableExplicit(A,ea);assertTrue(NativePushController.explicitOptOut(a,A));assertFalse(NativePushController.opted(a,A));assertEquals(1,t.unregistered);recreated.resume();assertEquals(1,driver.calls);
  recreated.enableFor(A,ea);assertFalse(NativePushController.explicitOptOut(a,A));assertTrue(recreated.pending(A,ea));recreated.close();NativePushController clone=new NativePushController(a,api,Runnable::run,driver);clone.resume();assertEquals(3,driver.calls);driver.complete();assertTrue(NativePushController.opted(a,A));
  clone.disable();assertFalse(NativePushController.explicitOptOut(a,A));api.logout();t.actor=B;api.login("fixture2@example.invalid","FixturePassword1!");long eb=api.browserAuthEpoch();int oldCalls=driver.calls,oldUnregister=t.unregistered;
  clone.enableFor(A,ea);clone.disableExplicit(A,ea);assertEquals(oldCalls,driver.calls);assertEquals(oldUnregister,t.unregistered);assertFalse(NativePushController.explicitOptOut(a,B));
  // Actor-bound RPC rejects before any authenticated operation for previous login.
  try{api.authForActor(A,ea,"POST","/rest/v1/rpc/register_native_push_device",null,"application/json",null);fail("stale actor");}catch(SupabaseApi.ApiError expected){assertEquals(401,expected.status);}
  clone.enableFor(B,eb);assertEquals(oldCalls+1,driver.calls);api.logout();t.actor=A;api.login("fixture@example.invalid","FixturePassword1!");int before=t.registered;driver.complete();assertEquals(before,t.registered);assertFalse(NativePushController.opted(a,A));clone.close();a.finish();
 }
 static int permissionCode(NativePushController c)throws Exception{java.lang.reflect.Field f=NativePushController.class.getDeclaredField("permissionCode");f.setAccessible(true);return f.getInt(c);}
 @Test public void tokenCallbackAfterActivityCloseCannotCrashOrRegister()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();Transport t=new Transport();SupabaseApi api=new SupabaseApi(new Store(),t);api.login("fixture@example.invalid","FixturePassword1!");Driver driver=new Driver();
  Shadows.shadowOf(a.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);ExecutorService executor=Executors.newSingleThreadExecutor();NativePushController c=new NativePushController(a,api,executor,driver);
  c.enableFor(A,api.browserAuthEpoch());assertTrue(c.pending(A,api.browserAuthEpoch()));c.close();executor.shutdownNow();driver.complete();assertEquals(0,t.registered);assertEquals(0,t.unregistered);a.finish();
 }
 @Test public void permissionCallbackCannotEnrollDifferentAccount()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();Transport t=new Transport();SupabaseApi api=new SupabaseApi(new Store(),t);api.login("fixture@example.invalid","FixturePassword1!");Driver driver=new Driver();
  Shadows.shadowOf(a.getApplication()).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
  NativePushController c=new NativePushController(a,api,Runnable::run,driver);long ea=api.browserAuthEpoch();assertFalse(NativePushController.permission(a));c.enableFor(A,ea);assertTrue(c.pending(A,ea));assertEquals(0,driver.calls);
  int deniedCode=permissionCode(c);c.permissionResult(deniedCode,new int[]{PackageManager.PERMISSION_DENIED});assertFalse(c.pending(A,ea));assertEquals(0,driver.calls);assertEquals("denied",c.permissionState());
  c.enableFor(A,ea);int staleCode=permissionCode(c);assertNotEquals(deniedCode,staleCode);api.logout();t.actor=B;api.login("fixture2@example.invalid","FixturePassword1!");Shadows.shadowOf(a.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);c.permissionResult(staleCode,new int[]{PackageManager.PERMISSION_GRANTED});assertEquals(0,driver.calls);assertFalse(NativePushController.opted(a,B));c.close();a.finish();
 }
}
