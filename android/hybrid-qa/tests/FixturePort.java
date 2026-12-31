package android.webkit;
import android.os.Handler;
import java.util.ArrayList;
import java.util.List;
/** Deterministic MessagePort transport; delivers a late hello from first offer even after later offer. */
public final class FixturePort extends WebMessagePort {
 public FixturePort peer; public boolean closed; private WebMessageCallback callback;
 public final List<String> inbox=new ArrayList<>();
 public void postMessage(WebMessage message){if(closed)throw new IllegalStateException("closed port");if(peer!=null&&!peer.closed){peer.inbox.add(message.getData());if(peer.callback!=null)peer.callback.onMessage(peer,message);}}
 public void close(){closed=true;}
 public void setWebMessageCallback(WebMessageCallback cb){callback=cb;}
 public void setWebMessageCallback(WebMessageCallback cb,Handler handler){callback=cb;}
 public static FixturePort[] pair(){FixturePort a=new FixturePort(),b=new FixturePort();a.peer=b;b.peer=a;return new FixturePort[]{a,b};}
}
