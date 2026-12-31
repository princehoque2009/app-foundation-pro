package app.prangon.android;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.*;
import android.net.Uri;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
public final class HybridSecurityTest {
 @Test public void routesAndByteRanges(){
  assertEquals("index.html",HybridAssets.relative(Uri.parse(HybridAssets.ORIGIN+"/")));
  assertEquals("assets/index-abc.js",HybridAssets.relative(Uri.parse(HybridAssets.ORIGIN+"/assets/index-abc.js")));
  assertNull(HybridAssets.relative(Uri.parse(HybridAssets.ORIGIN+"/assets/%2e%2e/native-secret")));
  assertNull(HybridAssets.relative(Uri.parse("https://example.org/assets/index.js")));
  assertNull(HybridAssets.relative(Uri.parse("https://appassets.androidplatform.net:444/index.html")));
  assertNull(HybridAssets.relative(Uri.parse("https://evil@appassets.androidplatform.net/index.html")));
  assertNull(HybridAssets.relative(Uri.parse(HybridAssets.ORIGIN+"/downloads/a.apk")));
  assertEquals(HybridAssets.ORIGIN+"/profile/11111111-1111-4111-8111-111111111111",NativeActivity.localRoute(Uri.parse("https://prangon.lovable.app/profile/11111111-1111-4111-8111-111111111111#access_token=secret")));
  assertNull(NativeActivity.localRoute(Uri.parse("https://evil.example/profile/11111111-1111-4111-8111-111111111111")));
  assertNull(NativeActivity.localRoute(Uri.parse("app.prangon.android://auth/callback?code=bad")));
  assertArrayEquals(new long[]{0,9},HybridAssets.parseRange("bytes=0-9",100));
  assertArrayEquals(new long[]{90,99},HybridAssets.parseRange("bytes=-10",100));
  assertArrayEquals(new long[]{90,99},HybridAssets.parseRange("bytes=90-",100));
  assertArrayEquals(new long[]{90,99},HybridAssets.parseRange("bytes=90-200",100));
  assertNull(HybridAssets.parseRange("bytes=100-",100));assertNull(HybridAssets.parseRange("bytes=6-5",100));assertNull(HybridAssets.parseRange("bytes=0-1,3-4",100));
 }
 static final class Memory implements SupabaseApi.Store {String data;public String load(){return data;}public void save(String v){data=v;}public void clear(){data=null;}}
 @Test public void nativeOnlyRefreshAndBrowserAccess()throws Exception{
  Memory store=new Memory();final String user="11111111-1111-4111-8111-111111111111";final int[] refresh={0};
  SupabaseApi api=new SupabaseApi(store,(method,url,headers,body)->{
   JSONObject person=SupabaseApi.json("id",user,"email","fixture@example.invalid","is_anonymous",false,"app_metadata",new JSONObject(),"user_metadata",new JSONObject());
   if(url.contains("grant_type=refresh_token")){refresh[0]++;assertTrue(new String(body).contains("native-refresh-secret"));return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","access-new","refresh_token","native-refresh-rotated","expires_in",3600,"user",person).toString());}
   if(url.contains("grant_type=password"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","access-old","refresh_token","native-refresh-secret","expires_in",3600,"user",person).toString());
   if(url.contains("/auth/v1/user"))return new SupabaseApi.Reply(200,person.toString());
   return new SupabaseApi.Reply(200,"{}");
  });
  api.login("fixture@example.invalid","credential");JSONObject snap=api.browserSession(false);
  assertEquals("access-old",snap.getString("access_token"));assertEquals(user,snap.getJSONObject("user").getString("id"));assertFalse(snap.has("refresh_token"));assertFalse(snap.toString().contains("native-refresh"));assertEquals(0,refresh[0]);assertTrue(store.data.contains("native-refresh-secret"));
  JSONObject next=api.browserSession(true);assertEquals("access-new",next.getString("access_token"));assertFalse(next.toString().contains("native-refresh"));assertEquals(1,refresh[0]);assertTrue(store.data.contains("native-refresh-rotated"));
  api.logout();assertNull(api.browserSession(false));assertNull(store.data);
 }
}
