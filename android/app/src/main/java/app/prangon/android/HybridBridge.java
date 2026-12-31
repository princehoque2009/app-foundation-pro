package app.prangon.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import org.json.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Origin-targeted MessagePort only. No injected global Java/JS interface and no refresh token exposure. */
final class HybridBridge {
 private final Activity activity; private final WebView web; private final SupabaseApi api; private final NativePushController push;
 private final ExecutorService updateWorker=Executors.newSingleThreadExecutor(); private final ReleaseUpdateChecker updates;
 private final ExecutorService worker=Executors.newSingleThreadExecutor(); private final Handler ui=new Handler(Looper.getMainLooper());
 private final AtomicLong revision=new AtomicLong(); private WebMessagePort port; private volatile long pageEpoch; private boolean closed,received,polling; private int offers;
 private final java.util.ArrayList<WebMessagePort> pendingPorts=new java.util.ArrayList<>();
 private volatile String verifiedUser=""; private volatile long verifiedAt,verifiedEpoch=-1; private JSONObject verifiedAccess;
 interface Ready{void received();}
 private final Ready ready; private final Runnable startupReady;
 HybridBridge(Activity a,WebView w,SupabaseApi api,NativePushController push,Ready ready,Runnable startupReady){activity=a;web=w;this.api=api;this.push=push;this.ready=ready;this.startupReady=startupReady;this.updates=new ReleaseUpdateChecker(a);}
 void invalidate(){pageEpoch++;received=false;polling=false;offers=0;verifiedUser="";verifiedAccess=null;verifiedEpoch=-1;if(port!=null){closePort(port);port=null;}for(WebMessagePort candidate:pendingPorts)closePort(candidate);pendingPorts.clear();ui.removeCallbacksAndMessages(null);}
 private static void closePort(WebMessagePort candidate){try{candidate.close();}catch(Exception ignored){}}
 boolean readyForNavigation(){return received&&port!=null&&current();}
 boolean current(){return !closed&&HybridAssets.local(Uri.parse(web.getUrl()==null?"":web.getUrl()));}
 void connect(){
  if(closed||!current()||received||polling)return;
  polling=true;final long epoch=pageEpoch;final long deadline=SystemClock.elapsedRealtime()+16000;
  pollDocument(epoch,deadline);
 }
 private void pollDocument(long epoch,long deadline){
  if(closed||epoch!=pageEpoch||!current()||received)return;
  if(SystemClock.elapsedRealtime()>deadline){polling=false;return;}
  // Read a single readiness flag from the trusted LOCAL document. No secret
  // or privileged callable interface is injected into the JavaScript world.
  try{web.evaluateJavascript("Boolean(window.__prangonNativeBridgeReady === true)",value->{
   if(closed||epoch!=pageEpoch||!current()||received)return;
   if("true".equals(value)){offer(epoch,deadline);return;}
   ui.postDelayed(()->pollDocument(epoch,deadline),250);
  });}catch(RuntimeException e){ui.postDelayed(()->pollDocument(epoch,deadline),350);}
 }
 private void offer(long epoch,long deadline){
  if(closed||epoch!=pageEpoch||!current()||received)return;
  if(SystemClock.elapsedRealtime()>deadline||offers>=8){polling=false;return;}
  offers++;
  WebMessagePort[] pair;
  try{pair=web.createWebMessageChannel();}catch(RuntimeException e){ui.postDelayed(()->offer(epoch,deadline),500);return;}
  WebMessagePort own=pair[0];pendingPorts.add(own);
  try{
   own.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){@Override public void onMessage(WebMessagePort source,WebMessage message){
    if(closed||epoch!=pageEpoch||!current())return;
    if(message.getPorts()!=null&&message.getPorts().length>0)return;
    String data=message.getData();if(data==null||data.length()>32768)return;
    try{JSONObject request=new JSONObject(data);String id=request.optString("id");String method=request.optString("method");
     if(!id.matches("[A-Za-z0-9_-]{1,128}")||!method.matches("[A-Za-z/-]{1,48}"))return;
     if("bridge/hello".equals(method)){
      if(!received){if(!pendingPorts.contains(own))return;port=own;received=true;polling=false;for(WebMessagePort candidate:pendingPorts)if(candidate!=own)closePort(candidate);pendingPorts.clear();}
      if(port!=own)return;
      // Ack synchronously, not queued behind native network or auth work.
      own.postMessage(new WebMessage(SupabaseApi.json("id",id,"ok",true,"result",SupabaseApi.json("ready",true)).toString()));return;
     }
     if(!received||port!=own)return;
     if("bridge/ui-ready".equals(method)){
      startupReady.run();own.postMessage(new WebMessage(SupabaseApi.json("id",id,"ok",true,"result",SupabaseApi.json("ok",true)).toString()));return;
     }
     JSONObject args=request.optJSONObject("args");if(args==null)args=new JSONObject();JSONObject params=args;
     if(method.startsWith("update/")){handleUpdate(epoch,own,id,method,params);return;}
     worker.execute(()->respond(epoch,own,id,method,params));
    }catch(Exception ignored){}
   }});
   web.postWebMessage(new WebMessage("prangon-native-v2",new WebMessagePort[]{pair[1]}),Uri.parse(HybridAssets.ORIGIN));
  }catch(RuntimeException e){pendingPorts.remove(own);closePort(own);closePort(pair[1]);}
  // Do not revoke earlier offers while JavaScript is still receiving them.
  // The first valid explicit hello selects the port; delayed hellos cannot
  // orphan an already-accepted session or mutate another page's state.
  ui.postDelayed(()->{if(!received&&epoch==pageEpoch&&current())offer(epoch,deadline);},1150);
 }
 private boolean updateHome(){Uri url=Uri.parse(web.getUrl()==null?"":web.getUrl());return current()&&"/".equals(url.getPath())&&api.signedIn()&&!api.recoverySession()&&!activity.isFinishing()&&!activity.isDestroyed();}
 private void handleUpdate(long epoch,WebMessagePort destination,String id,String method,JSONObject args){
  try{
   if(!updateHome()) { send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",JSONObject.NULL));return; }
   if("update/check".equals(method)){
    if(!activity.hasWindowFocus()){send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",JSONObject.NULL));return;}
    updateWorker.execute(()->{try{JSONObject result=updates.check(System.currentTimeMillis());send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",result==null?JSONObject.NULL:result));}catch(Exception ignored){}});return;
   }
   Object raw=args.opt("versionCode");if(!(raw instanceof Integer)&&!(raw instanceof Long))throw new IllegalArgumentException("Invalid version");
   long code=((Number)raw).longValue();
   if("update/snooze".equals(method)){
    updateWorker.execute(()->{try{boolean ok=updates.snooze(code,System.currentTimeMillis());send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",SupabaseApi.json("ok",ok)));}catch(Exception ignored){}});return;
   }
   if("update/open".equals(method)){
    boolean ok=updateHome()&&activity.hasWindowFocus()&&activity instanceof NativeActivity&&((NativeActivity)activity).recentGesture()&&updates.open(activity,code,System.currentTimeMillis());
    send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",SupabaseApi.json("ok",ok)));return;
   }
   throw new IllegalArgumentException("Unsupported update operation");
  }catch(Exception e){try{send(epoch,destination,SupabaseApi.json("id",id,"ok",false,"error",SupabaseApi.json("message","Couldn't check for updates. Try again.")));}catch(Exception ignored){}}
 }
 private void send(long epoch,WebMessagePort destination,JSONObject payload){ui.post(()->{if(!closed&&epoch==pageEpoch&&destination==port&&current())try{destination.postMessage(new WebMessage(payload.toString()));}catch(Exception ignored){}});}
 private JSONObject sessionResult(boolean refresh,boolean verify)throws Exception{
  if(!api.signedIn()||api.recoverySession()){verifiedAccess=null;verifiedEpoch=-1;if(!api.signedIn())push.clearLocal();return SupabaseApi.json("session",null,"user",null,"revision",revision.incrementAndGet(),"accountAccess",null);}
  // Resolve/refresh the native session once first. Validation then uses that
  // token, avoiding double forced refresh if the profile check itself needed one.
  JSONObject value=api.browserSession(refresh);if(value==null){verifiedAccess=null;verifiedEpoch=-1;push.clearLocal();return SupabaseApi.json("session",null,"user",null,"revision",revision.incrementAndGet(),"accountAccess",null);}
  String user=api.userId();long epoch=api.browserAuthEpoch();
  if(verify&&(!user.equals(verifiedUser)||epoch!=verifiedEpoch||System.currentTimeMillis()-verifiedAt>300000)){
   try{JSONObject row=api.validateActiveAccount();if(!user.equals(api.userId())||epoch!=api.browserAuthEpoch()||!user.equals(row.optString("id")))throw new SupabaseApi.ApiError(401,"Sign-in changed. Please try again.");
    verifiedUser=user;verifiedEpoch=epoch;verifiedAt=System.currentTimeMillis();verifiedAccess=SupabaseApi.json("userId",user,"isSuspended",row.optBoolean("is_suspended",false),"suspendedUntil",row.isNull("suspended_until")?null:row.optString("suspended_until"),"checkedAt",verifiedAt,"expiresAt",verifiedAt+10000L);
   }catch(Exception e){verifiedAccess=null;verifiedEpoch=-1;if(e instanceof SupabaseApi.ApiError&&(((SupabaseApi.ApiError)e).status==401||((SupabaseApi.ApiError)e).status==403)){api.clear();push.clearLocal();}throw e;}
  }
  value=api.browserSession(false);if(value==null){verifiedAccess=null;push.clearLocal();}
  long rev=revision.incrementAndGet();JSONObject access=null;
  if(value!=null&&verifiedAccess!=null&&user.equals(api.userId())&&user.equals(value.optJSONObject("user").optString("id"))&&user.equals(verifiedUser)&&epoch==api.browserAuthEpoch()&&epoch==verifiedEpoch&&verifiedAt+10000L>System.currentTimeMillis()){
   access=new JSONObject(verifiedAccess.toString());access.put("revision",rev);
  }
  return SupabaseApi.json("session",value,"user",value==null?null:value.optJSONObject("user"),"revision",rev,"accountAccess",access);
 }
 private void respond(long epoch,WebMessagePort destination,String id,String method,JSONObject a){
  if(closed||epoch!=pageEpoch)return;String previous=api.signedIn()?api.userId():"";try{
   Object result;boolean notify=false;
   switch(method){
    case "session/get":result=sessionResult(false,true);notify=true;break;
    case "refresh":result=sessionResult(true,true);notify=true;break; // native worker alone owns rotation
    case "getUser":if(api.signedIn()&&!api.recoverySession())api.browserUser();result=sessionResult(false,true);break;
    case "login":if(api.signedIn()){push.disable();api.logout();}verifiedUser="";api.login(require(a,"email",320),require(a,"password",1024));result=sessionResult(false,true);notify=true;break;
    case "signup":if(api.signedIn()){push.disable();api.logout();}verifiedUser="";
      api.signup(require(a,"email",320),require(a,"password",1024),require(a,"username",32),require(a,"displayName",100),require(a,"dob",10));result=sessionResult(false,true);notify=true;break;
    case "logout":push.disable();api.logout();verifiedUser="";result=sessionResult(false,false);notify=true;break;
    case "updateUser":api.browserUpdateUser(a);result=sessionResult(false,true);notify=true;break;
    case "recovery/request":api.requestRecovery(require(a,"email",320),null);result=SupabaseApi.json("ok",true);break;
    case "verifyRecovery":throw new IllegalArgumentException("Complete password recovery in your browser, then sign in here.");
    case "push/status":{
      String actor=api.signedIn()&&!api.recoverySession()?api.userId():"";long authEpoch=api.browserAuthEpoch();
      result=SupabaseApi.json("userId",actor,"available",!actor.isEmpty()&&push.available(),"enabled",!actor.isEmpty()&&NativePushController.opted(activity,actor)&&NativePushController.permission(activity),"permission",push.permissionState(),"optedOut",NativePushController.explicitOptOut(activity,actor),"pending",push.pending(actor,authEpoch),"status",push.status());break;}
    case "push/settings":case "push/enable":{
      String actor=api.userId();long authEpoch=api.browserAuthEpoch();if(!api.signedIn()||api.recoverySession()||!actor.equals(require(a,"userId",36)))throw new IllegalArgumentException("Sign-in changed. Please try again.");
      ui.post(()->{if(epoch==pageEpoch&&current()&&actor.equals(api.userId())&&authEpoch==api.browserAuthEpoch()){if("push/settings".equals(method))push.settings();else push.enableFor(actor,authEpoch);}});result=SupabaseApi.json("ok",true,"userId",actor);break;}
    case "push/disable":{
      String actor=api.userId();long authEpoch=api.browserAuthEpoch();if(!api.signedIn()||api.recoverySession()||!actor.equals(require(a,"userId",36)))throw new IllegalArgumentException("Sign-in changed. Please try again.");push.disableExplicit(actor,authEpoch);result=SupabaseApi.json("ok",true,"userId",actor);break;}
    case "ui/theme":boolean dark=a.optBoolean("dark",false);ui.post(()->{if(epoch==pageEpoch&&current())theme(dark);});result=SupabaseApi.json("ok",true);break;
    case "share":String title=optional(a,"title",160),text=optional(a,"text",4096),url=optional(a,"url",4096);Uri link=Uri.parse(url);if(!url.isEmpty()&&(!"https".equals(link.getScheme())||!"prangon.lovable.app".equals(link.getHost())||link.getUserInfo()!=null||link.getPort()!=-1))throw new IllegalArgumentException("Unsupported share URL");ui.post(()->{if(epoch==pageEpoch&&current()){Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT,title).putExtra(Intent.EXTRA_TEXT,text+(url.isEmpty()?"":"\n"+url));activity.startActivity(Intent.createChooser(i,"Share"));}});result=SupabaseApi.json("ok",true);break;
    default:throw new IllegalArgumentException("Unsupported Android action");
   }
   clearChangedAccountCache(method,previous);
   if(epoch!=pageEpoch)return;
   send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",result));
   if(notify&&result instanceof JSONObject){JSONObject session=(JSONObject)result;send(epoch,destination,SupabaseApi.json("event","session","session",session.opt("session"),"revision",session.optLong("revision"),"accountAccess",session.opt("accountAccess")));}
   if("session/get".equals(method)||"login".equals(method)||"signup".equals(method)){ui.post(()->{if(epoch==pageEpoch&&current()){if(api.signedIn()&&!api.recoverySession()){push.resume();}ready.received();}});}
  }catch(Exception e){clearChangedAccountCache(method,previous);try{String detail=e instanceof SupabaseApi.ApiError||e instanceof IllegalArgumentException?e.getMessage():"Couldn't complete the request. Try again.";if(detail==null||detail.length()>240)detail="Couldn't complete the request. Try again.";if(!api.signedIn())push.clearLocal();send(epoch,destination,SupabaseApi.json("id",id,"ok",false,"error",SupabaseApi.json("message",detail,"status",e instanceof SupabaseApi.ApiError?((SupabaseApi.ApiError)e).status:400)));if(!api.signedIn()){send(epoch,destination,SupabaseApi.json("event","session","session",null,"revision",revision.incrementAndGet()));}}catch(Exception ignored){}}
 }
 static boolean shouldClearChangedAccountCache(String method,String previous,String current){return ("logout".equals(method)||"login".equals(method)||"signup".equals(method))&&previous!=null&&!previous.isEmpty()&&!previous.equals(current);}
 private void clearChangedAccountCache(String method,String previous){if(shouldClearChangedAccountCache(method,previous,api.signedIn()?api.userId():"")){activity.runOnUiThread(()->{if(!closed)try{web.clearCache(true);}catch(RuntimeException ignored){}});}}
 private static String require(JSONObject a,String name,int max){String v=a.optString(name,"");if(v.isEmpty()||v.length()>max)throw new IllegalArgumentException("Invalid "+name);return v;}
 private static String optional(JSONObject a,String name,int max){String v=a.optString(name,"");if(v.length()>max)throw new IllegalArgumentException("Invalid "+name);return v;}
 void navigate(String path,String recipient){if(!received||port==null||!current()||recipient==null||!recipient.equals(api.userId()))return;try{send(pageEpoch,port,SupabaseApi.json("event","navigate","path",path,"recipientId",recipient));}catch(Exception ignored){}}
 private void theme(boolean dark){int tone=dark?0xff131316:0xfff9f7f6;activity.getWindow().setStatusBarColor(tone);activity.getWindow().setNavigationBarColor(tone);if(Build.VERSION.SDK_INT>=30){android.view.WindowInsetsController ctl=activity.getWindow().getInsetsController();if(ctl!=null){int mask=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;ctl.setSystemBarsAppearance(dark?0:mask,mask);}}else activity.getWindow().getDecorView().setSystemUiVisibility(dark?0:android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));}
 void close(){closed=true;invalidate();worker.shutdownNow();updateWorker.shutdownNow();}
}
