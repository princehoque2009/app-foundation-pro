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
 private final ExecutorService worker=Executors.newSingleThreadExecutor(); private final Handler ui=new Handler(Looper.getMainLooper());
 private final AtomicLong revision=new AtomicLong(); private WebMessagePort port; private volatile long pageEpoch; private boolean closed,received;
 private volatile String verifiedUser=""; private volatile long verifiedAt;
 interface Ready{void received();}
 private final Ready ready;
 HybridBridge(Activity a,WebView w,SupabaseApi api,NativePushController push,Ready ready){activity=a;web=w;this.api=api;this.push=push;this.ready=ready;}
 void invalidate(){pageEpoch++;received=false;verifiedUser="";if(port!=null){try{port.close();}catch(Exception ignored){}port=null;}ui.removeCallbacksAndMessages(null);}
 boolean readyForNavigation(){return received&&port!=null&&current();}
 boolean current(){return !closed&&HybridAssets.local(Uri.parse(web.getUrl()==null?"":web.getUrl()));}
 void connect(){
  if(closed||!current()||received)return;invalidate();final long epoch=pageEpoch;
  WebMessagePort[] pair=web.createWebMessageChannel();port=pair[0];WebMessagePort own=port;
  own.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){@Override public void onMessage(WebMessagePort source,WebMessage message){
   if(closed||epoch!=pageEpoch||source!=own||!current())return;
   if(message.getPorts()!=null&&message.getPorts().length>0)return;
   received=true;String data=message.getData();if(data==null||data.length()>32768)return;
   try{JSONObject request=new JSONObject(data);String id=request.optString("id");String method=request.optString("method");if(!id.matches("[A-Za-z0-9_-]{1,128}")||!method.matches("[A-Za-z/]{1,48}"))return;JSONObject args=request.optJSONObject("args");if(args==null)args=new JSONObject();JSONObject params=args;
    worker.execute(()->respond(epoch,own,id,method,params));
   }catch(Exception ignored){}
  }});
  web.postWebMessage(new WebMessage("prangon-native-v1",new WebMessagePort[]{pair[1]}),Uri.parse(HybridAssets.ORIGIN));
  // onPageFinished can race a lazy module's listener. Retry only until first request.
  ui.postDelayed(()->{if(!received&&epoch==pageEpoch&&current())connect();},1200);
 }
 private void send(long epoch,WebMessagePort destination,JSONObject payload){ui.post(()->{if(!closed&&epoch==pageEpoch&&destination==port&&current())try{destination.postMessage(new WebMessage(payload.toString()));}catch(Exception ignored){}});}
 private JSONObject sessionResult(boolean refresh,boolean verify)throws Exception{
  if(!api.signedIn()||api.recoverySession()){if(!api.signedIn())push.clearLocal();return SupabaseApi.json("session",null,"user",null,"revision",revision.incrementAndGet());}
  String user=api.userId();if(verify&&(!user.equals(verifiedUser)||System.currentTimeMillis()-verifiedAt>300000)){try{api.validateActiveAccount();verifiedUser=user;verifiedAt=System.currentTimeMillis();}catch(Exception e){if(e instanceof SupabaseApi.ApiError&&(((SupabaseApi.ApiError)e).status==401||((SupabaseApi.ApiError)e).status==403)){api.clear();push.clearLocal();}throw e;}}
  JSONObject value=api.browserSession(refresh);if(value==null)push.clearLocal();
  return SupabaseApi.json("session",value,"user",value==null?null:value.optJSONObject("user"),"revision",revision.incrementAndGet());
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
    case "push/status":result=SupabaseApi.json("available",push.available(),"enabled",api.signedIn()&&NativePushController.opted(activity,api.userId())&&NativePushController.permission(activity),"permission",NativePushController.permission(activity),"status",push.status());break;
    case "push/settings":case "push/enable":if(!api.signedIn()||api.recoverySession())throw new IllegalArgumentException("Please sign in");ui.post(()->{if(epoch==pageEpoch&&current()){if("push/settings".equals(method))push.settings();else push.enable();}});result=SupabaseApi.json("ok",true);break;
    case "push/disable":push.disable();result=SupabaseApi.json("ok",true);break;
    case "ui/theme":boolean dark=a.optBoolean("dark",false);ui.post(()->{if(epoch==pageEpoch&&current())theme(dark);});result=SupabaseApi.json("ok",true);break;
    case "share":String title=optional(a,"title",160),text=optional(a,"text",4096),url=optional(a,"url",4096);Uri link=Uri.parse(url);if(!url.isEmpty()&&(!"https".equals(link.getScheme())||!"prangon.lovable.app".equals(link.getHost())||link.getUserInfo()!=null||link.getPort()!=-1))throw new IllegalArgumentException("Unsupported share URL");ui.post(()->{if(epoch==pageEpoch&&current()){Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT,title).putExtra(Intent.EXTRA_TEXT,text+(url.isEmpty()?"":"\n"+url));activity.startActivity(Intent.createChooser(i,"Share"));}});result=SupabaseApi.json("ok",true);break;
    default:throw new IllegalArgumentException("Unsupported Android action");
   }
   clearChangedAccountCache(method,previous);
   if(epoch!=pageEpoch)return;
   send(epoch,destination,SupabaseApi.json("id",id,"ok",true,"result",result));
   if(notify&&result instanceof JSONObject){JSONObject session=(JSONObject)result;send(epoch,destination,SupabaseApi.json("event","session","session",session.opt("session"),"revision",session.optLong("revision")));}
   if("session/get".equals(method)||"login".equals(method)||"signup".equals(method)){ui.post(()->{if(epoch==pageEpoch&&current()){if(api.signedIn()&&!api.recoverySession()){push.resume();}ready.received();}});}
  }catch(Exception e){clearChangedAccountCache(method,previous);try{String detail=e instanceof SupabaseApi.ApiError||e instanceof IllegalArgumentException?e.getMessage():"Couldn't complete the request. Try again.";if(detail==null||detail.length()>240)detail="Couldn't complete the request. Try again.";if(!api.signedIn())push.clearLocal();send(epoch,destination,SupabaseApi.json("id",id,"ok",false,"error",SupabaseApi.json("message",detail,"status",e instanceof SupabaseApi.ApiError?((SupabaseApi.ApiError)e).status:400)));if(!api.signedIn()){send(epoch,destination,SupabaseApi.json("event","session","session",null,"revision",revision.incrementAndGet()));}}catch(Exception ignored){}}
 }
 static boolean shouldClearChangedAccountCache(String method,String previous,String current){return ("logout".equals(method)||"login".equals(method)||"signup".equals(method))&&previous!=null&&!previous.isEmpty()&&!previous.equals(current);}
 private void clearChangedAccountCache(String method,String previous){if(shouldClearChangedAccountCache(method,previous,api.signedIn()?api.userId():"")){activity.runOnUiThread(()->{if(!closed)try{web.clearCache(true);}catch(RuntimeException ignored){}});}}
 private static String require(JSONObject a,String name,int max){String v=a.optString(name,"");if(v.isEmpty()||v.length()>max)throw new IllegalArgumentException("Invalid "+name);return v;}
 private static String optional(JSONObject a,String name,int max){String v=a.optString(name,"");if(v.length()>max)throw new IllegalArgumentException("Invalid "+name);return v;}
 void navigate(String path,String recipient){if(!received||port==null||!current()||recipient==null||!recipient.equals(api.userId()))return;try{send(pageEpoch,port,SupabaseApi.json("event","navigate","path",path,"recipientId",recipient));}catch(Exception ignored){}}
 private void theme(boolean dark){int tone=dark?0xff131316:0xfff9f7f6;activity.getWindow().setStatusBarColor(tone);activity.getWindow().setNavigationBarColor(tone);if(Build.VERSION.SDK_INT>=30){android.view.WindowInsetsController ctl=activity.getWindow().getInsetsController();if(ctl!=null){int mask=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;ctl.setSystemBarsAppearance(dark?0:mask,mask);}}else activity.getWindow().getDecorView().setSystemUiVisibility(dark?0:android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));}
 void close(){closed=true;invalidate();worker.shutdownNow();}
}
