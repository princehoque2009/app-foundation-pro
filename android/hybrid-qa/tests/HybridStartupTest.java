package app.prangon.android;
import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class HybridStartupTest {
 static final class FixtureWeb extends WebView {
  boolean documentReady;String address=HybridAssets.ORIGIN+"/";
  final List<FixturePort> offered=new ArrayList<>();
  FixtureWeb(Context a){super(a);}
  @Override public String getUrl(){return address;}
  @Override public void evaluateJavascript(String js,ValueCallback<String> cb){assertEquals("Boolean(window.__prangonNativeBridgeReady === true)",js);cb.onReceiveValue(documentReady?"true":"false");}
  @Override public WebMessagePort[] createWebMessageChannel(){return FixturePort.pair();}
  @Override public void postWebMessage(WebMessage message,Uri target){assertEquals(HybridAssets.ORIGIN,target.toString());assertEquals("prangon-native-v2",message.getData());offered.add((FixturePort)message.getPorts()[0]);}
 }
 static void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
 static void request(FixturePort port,String id,String method)throws Exception{port.postMessage(new WebMessage(SupabaseApi.json("id",id,"method",method,"args",new JSONObject()).toString()));}
 static final class Memory implements SupabaseApi.Store {public String load(){return null;}public void save(String s){}public void clear(){}}
 @Test public void delayedDocumentAndLateFirstOfferHandshake()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();
  ExecutorService io=Executors.newSingleThreadExecutor();
  SupabaseApi api=new SupabaseApi(new Memory(),(m,u,h,b)->{throw new AssertionError("No backend calls expected");});
  FixtureWeb w=new FixtureWeb(a);NativePushController push=new NativePushController(a,api,io);
  int[] ready={0};HybridBridge bridge=new HybridBridge(a,w,api,push,()->{},()->ready[0]++);
  bridge.connect();advance(400);assertTrue(w.offered.isEmpty());w.documentReady=true;advance(350);assertEquals(1,w.offered.size());
  FixturePort first=w.offered.get(0);advance(1300);assertEquals(2,w.offered.size());FixturePort second=w.offered.get(1);
  assertFalse("prior offer survives retry",first.peer.closed);
  request(first,"hello-late","bridge/hello");assertTrue(bridge.readyForNavigation());assertFalse(first.peer.closed);assertTrue("losing offer revoked",second.peer.closed);
  JSONObject ack=new JSONObject(first.inbox.get(0));assertEquals("hello-late",ack.getString("id"));assertTrue(ack.getJSONObject("result").getBoolean("ready"));
  request(first,"visible","bridge/ui-ready");assertEquals(1,ready[0]);assertTrue(new JSONObject(first.inbox.get(1)).getBoolean("ok"));
  advance(3000);assertEquals(2,w.offered.size());bridge.invalidate();assertTrue(first.peer.closed);assertFalse(bridge.readyForNavigation());
  w.address="https://not-trusted.invalid/";bridge.connect();advance(1000);assertEquals(2,w.offered.size());
  w.address=HybridAssets.ORIGIN+"/auth";bridge.connect();assertEquals(3,w.offered.size());FixturePort third=w.offered.get(2);request(third,"new-page","bridge/hello");assertTrue(bridge.readyForNavigation());
  bridge.close();push.close();io.shutdownNow();w.destroy();a.finish();
 }
 @Test public void nativeWatchdogProvidesRetryAndCanRecover()throws Exception{
  var ctl=Robolectric.buildActivity(NativeActivity.class).setup();NativeActivity a=ctl.get();
  Field panel=NativeActivity.class.getDeclaredField("startupPanel");panel.setAccessible(true);assertNull(panel.get(a));
  advance(26000);View failure=(View)panel.get(a);assertNotNull("No indefinite native loading",failure);assertTrue(hasText(failure,"Try again"));assertTrue(hasText(failure,"Couldn't open Prangon"));
  Method ready=NativeActivity.class.getDeclaredMethod("startupReady");ready.setAccessible(true);ready.invoke(a);assertNull("late valid UI-ready removes fallback",panel.get(a));
  ctl.pause().stop().destroy();
 }
 static boolean hasText(View v,String s){if(v instanceof TextView&&((TextView)v).getText().toString().contains(s))return true;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(hasText(g.getChildAt(i),s))return true;}return false;}
}
