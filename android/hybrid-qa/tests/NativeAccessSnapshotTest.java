package app.prangon.android;
import android.app.Activity;import android.webkit.WebView;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.lang.reflect.*;import java.util.concurrent.*;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,manifest=Config.NONE)
public class NativeAccessSnapshotTest {
 static final String U="11111111-1111-4111-8111-111111111111",V="22222222-2222-4222-8222-222222222222";
 static class Store implements SupabaseApi.Store{String saved;public String load(){return saved;}public void save(String s){saved=s;}public void clear(){saved=null;}}
 static class Fake implements SupabaseApi.Transport{String actor=U,rowActor=U;boolean suspended=false;String until;int reads,refreshes;
  JSONObject auth()throws Exception{return SupabaseApi.json("access_token","fixture-token-"+refreshes,"refresh_token","fixture-refresh","expires_at",System.currentTimeMillis()/1000+3600,"user",SupabaseApi.json("id",actor,"aud","authenticated"));}
  public SupabaseApi.Reply execute(String method,String path,java.util.Map<String,String> h,byte[] body)throws Exception{
   if(path.contains("grant_type=refresh_token")){refreshes++;return new SupabaseApi.Reply(200,auth().toString());}if(path.contains("grant_type=password"))return new SupabaseApi.Reply(200,auth().toString());if(path.contains("/auth/v1/logout"))return new SupabaseApi.Reply(200,"{}");
   if(path.contains("/profiles?")){reads++;return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",rowActor,"is_suspended",suspended,"suspended_until",until,"posting_disabled",false)).toString());}throw new AssertionError("Unexpected request");
  }
 }
 static JSONObject result(HybridBridge bridge,boolean refresh)throws Exception{Method m=HybridBridge.class.getDeclaredMethod("sessionResult",boolean.class,boolean.class);m.setAccessible(true);try{return (JSONObject)m.invoke(bridge,refresh,true);}catch(InvocationTargetException e){throw (Exception)e.getCause();}}
 @Test public void exactOwnSnapshotShortDeadlineAndNoDuplicateCheck()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();ExecutorService io=Executors.newSingleThreadExecutor();Store store=new Store();Fake fake=new Fake();SupabaseApi api=new SupabaseApi(store,fake);api.login("fixture@example.invalid","fixture");WebView web=new WebView(a);NativePushController push=new NativePushController(a,api,io);HybridBridge bridge=new HybridBridge(a,web,api,push,()->{},()->{});
  JSONObject first=result(bridge,false),snapshot=first.getJSONObject("accountAccess");assertEquals(U,snapshot.getString("userId"));assertEquals(first.getLong("revision"),snapshot.getLong("revision"));assertEquals(10000,snapshot.getLong("expiresAt")-snapshot.getLong("checkedAt"));assertFalse(snapshot.getBoolean("isSuspended"));assertFalse(snapshot.toString().contains("token"));assertEquals(1,fake.reads);
  JSONObject next=result(bridge,false);assertEquals(1,fake.reads);assertEquals(next.getLong("revision"),next.getJSONObject("accountAccess").getLong("revision"));result(bridge,true);assertEquals(1,fake.refreshes);assertEquals(1,fake.reads);
  Field t=HybridBridge.class.getDeclaredField("verifiedAt");t.setAccessible(true);t.setLong(bridge,System.currentTimeMillis()-11000);assertTrue(result(bridge,false).isNull("accountAccess"));assertEquals(1,fake.reads);
  api.logout();fake.actor=V;fake.rowActor=V;api.login("fixture@example.invalid","fixture");JSONObject replaced=result(bridge,false);assertEquals(V,replaced.getJSONObject("accountAccess").getString("userId"));assertEquals(2,fake.reads);
  api.logout();fake.actor=U;fake.rowActor=V;api.login("fixture@example.invalid","fixture");try{result(bridge,false);fail("other actor must fail closed");}catch(SupabaseApi.ApiError expected){assertEquals(403,expected.status);}assertFalse(api.signedIn());
  fake.rowActor=U;fake.suspended=true;api.login("fixture@example.invalid","fixture");try{result(bridge,false);fail("suspended actor must fail closed");}catch(SupabaseApi.ApiError expected){assertEquals(403,expected.status);}assertFalse(api.signedIn());bridge.close();push.close();io.shutdownNow();web.destroy();a.finish();
 }
}
