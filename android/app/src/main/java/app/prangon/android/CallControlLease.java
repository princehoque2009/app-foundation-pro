package app.prangon.android;

import java.lang.ref.WeakReference;
import java.util.UUID;

/** Main-thread only, process-local service lease; no persisted call ID,
 * authentication token or Activity reference after its owner disappears. */
final class CallControlLease<T> {
    private String token;
    private boolean video,ready;
    private WeakReference<T> owner=new WeakReference<>(null);
    String arm(T listener,boolean videoMode){
        if(listener==null||token!=null)return null;
        token=UUID.randomUUID().toString();video=videoMode;ready=false;owner=new WeakReference<>(listener);return token;
    }
    T current(String candidate){return candidate!=null&&candidate.equals(token)?owner.get():null;}
    boolean ready(String candidate,T listener){return ready&&listener!=null&&current(candidate)==listener;}
    boolean markReady(String candidate){if(current(candidate)==null)return false;ready=true;return true;}
    boolean video(String candidate){return current(candidate)!=null&&video;}
    boolean clear(String candidate){if(candidate==null||!candidate.equals(token))return false;token=null;video=false;ready=false;owner.clear();return true;}
}
