package app.prangon.android;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowWebView;
import android.net.Uri;
import android.webkit.*;
import java.io.*;
import java.lang.reflect.Field;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class HybridShellTest {
 static byte[] read(InputStream input)throws Exception{try(InputStream i=input){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] block=new byte[4096];for(int n;(n=i.read(block))!=-1;)b.write(block,0,n);return b.toByteArray();}}
 @Test public void actualNativeShellAndBundledAssets()throws Exception{
  var c=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=c.get();Field f=NativeActivity.class.getDeclaredField("web");f.setAccessible(true);WebView view=(WebView)f.get(a);
  ShadowWebView shadow=Shadows.shadowOf(view);assertEquals(HybridAssets.ORIGIN+"/",shadow.getLastLoadedUrl());
  assertTrue(view.getSettings().getJavaScriptEnabled());assertFalse(view.getSettings().getAllowFileAccess());assertFalse(view.getSettings().getAllowUniversalAccessFromFileURLs());
  assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW,view.getSettings().getMixedContentMode());
  WebResourceResponse index=HybridAssets.serve(a.getAssets(),Uri.parse(HybridAssets.ORIGIN+"/profile/11111111-1111-4111-8111-111111111111"),"GET",true,null);
  assertEquals(200,index.getStatusCode());String html=new String(read(index.getData()),java.nio.charset.StandardCharsets.UTF_8);assertTrue(html.contains("/assets/index-"));assertFalse(html.contains("adsbygoogle.js"));assertTrue(index.getResponseHeaders().get("Content-Security-Policy").contains("script-src 'self'"));
  WebResourceResponse font=HybridAssets.serve(a.getAssets(),Uri.parse(HybridAssets.ORIGIN+"/fonts/Inter-Variable.ttf"),"HEAD",false,null);assertEquals(200,font.getStatusCode());assertEquals("font/ttf",font.getMimeType());assertEquals(0,read(font.getData()).length);
  WebResourceResponse track=HybridAssets.serve(a.getAssets(),Uri.parse(HybridAssets.ORIGIN+"/music/velvet-sky.mp3"),"GET",false,"bytes=10-19");assertEquals(206,track.getStatusCode());assertEquals("audio/mpeg",track.getMimeType());assertArrayEquals(java.util.Arrays.copyOfRange(read(a.getAssets().open("web/music/velvet-sky.mp3")),10,20),read(track.getData()));
  WebResourceResponse denied=HybridAssets.serve(a.getAssets(),Uri.parse("https://evil.example/index.html"),"GET",true,null);assertEquals(404,denied.getStatusCode());
  WebResourceResponse traversal=HybridAssets.serve(a.getAssets(),Uri.parse(HybridAssets.ORIGIN+"/assets/%2e%2e/index.html"),"GET",false,null);assertEquals(404,traversal.getStatusCode());
  c.pause().stop().destroy();
 }
}
