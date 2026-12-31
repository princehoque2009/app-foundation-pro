package app.prangon.android;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;
import java.util.UUID;
import java.util.concurrent.Executor;

/** Optional Android FCM provider bridge; ordinary native build never pretends
 * delivery is configured. Firebase dependencies live in the fcm flavor. */
final class NativePushController {
 static final int PERMISSION_REQUEST=0x4400;
 private static final java.util.concurrent.atomic.AtomicInteger REQUEST_SEQUENCE=new java.util.concurrent.atomic.AtomicInteger();
 private static final String PREFS="native-push-v1";
 private static final Object LOCK=new Object();
 interface Result {void complete(String token,Exception error);}
 interface Driver {void token(Context c,Result r);void autoInit(boolean value);void deleteToken();}
 private final Activity activity;
 private final SupabaseApi api;
 private final Executor io;
 private final Driver driver;
 private volatile int generation;
 private volatile String permissionActor="",enrollingActor="";
 private volatile long permissionEpoch=-1,enrollingEpoch=-1;
 private volatile int permissionGeneration=-1,enrollingGeneration=-1,permissionCode=-1;
 private boolean current(String actor,long epoch){return actor!=null&&!actor.isEmpty()&&api.signedIn()&&!api.recoverySession()&&actor.equals(api.userId())&&api.browserAuthEpoch()==epoch;}
 static boolean explicitOptOut(Context c,String actor){return actor!=null&&!actor.isEmpty()&&prefs(c).getBoolean("optout:"+actor,false);}
 private void setOptOut(String actor,boolean value){if(value)prefs(activity).edit().putBoolean("optout:"+actor,true).commit();else prefs(activity).edit().remove("optout:"+actor).commit();}
 boolean pending(String actor,long epoch){return current(actor,epoch)&&((actor.equals(permissionActor)&&permissionEpoch==epoch&&permissionGeneration==generation)||(actor.equals(enrollingActor)&&enrollingEpoch==epoch&&enrollingGeneration==generation));}
 String permissionState(){return permission(activity)?"granted":Build.VERSION.SDK_INT>=33&&!prefs(activity).getBoolean("permission_requested",false)?"default":"denied";}
 private void finishEnrollment(int g){if(enrollingGeneration==g){enrollingActor="";enrollingEpoch=-1;enrollingGeneration=-1;}}
 NativePushController(Activity a,SupabaseApi api,Executor io){this(a,api,io,loadDriver());}
 NativePushController(Activity a,SupabaseApi api,Executor io,Driver driver){activity=a;this.api=api;this.io=io;this.driver=driver;}
 private static Driver loadDriver(){try{return (Driver)Class.forName("app.prangon.android.FcmNativePushDriver").getDeclaredConstructor().newInstance();}catch(Exception|LinkageError e){return null;}}
 private static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
 static String installation(Context c){synchronized(LOCK){SharedPreferences p=prefs(c);String id=p.getString("installation_id",null);if(id==null){id=UUID.randomUUID().toString();p.edit().putString("installation_id",id).commit();}return id;}}
 static boolean previews(Context c,String user){return opted(c,user)&&user.equals(prefs(c).getString("preview_user",""));}
 static void previews(Context c,String user,boolean enabled){if(enabled&&opted(c,user))prefs(c).edit().putString("preview_user",user).commit();else{prefs(c).edit().remove("preview_user").commit();NativeNotificationTickets.clear(c);}}
 static boolean opted(Context c,String user){return user!=null&&!user.isEmpty()&&user.equals(prefs(c).getString("opted_user",""));}
 static boolean permission(Context c){if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;if(Build.VERSION.SDK_INT>=24){NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null&&!nm.areNotificationsEnabled())return false;}return true;}
 static void register(Context c,SupabaseApi api,String token,String expectedUser)throws Exception{
  register(c,api,token,expectedUser,api.browserAuthEpoch());
 }
 private static void register(Context c,SupabaseApi api,String token,String expectedUser,long expectedEpoch)throws Exception{
  if(!api.signedIn()||api.recoverySession()||!expectedUser.equals(api.userId())||api.browserAuthEpoch()!=expectedEpoch)throw new IllegalStateException("Sign-in changed");
  if(!permission(c))throw new IllegalStateException("Notification permission is off");
  api.authForActor(expectedUser,expectedEpoch,"POST","/rest/v1/rpc/register_native_push_device",SupabaseApi.json("p_installation_id",installation(c),"p_token",token).toString().getBytes("UTF-8"),"application/json",null);
  if(!expectedUser.equals(api.userId())||api.browserAuthEpoch()!=expectedEpoch)throw new IllegalStateException("Sign-in changed");
 }
 static void rotate(Context c,String token){
  SupabaseApi api=NativeSession.get(c);String user=api.userId();
  if(opted(c,user)&&permission(c)&&!api.recoverySession())try{register(c,api,token,user);}catch(Exception ignored){}
 }
 boolean available(){return driver!=null;}
 String status(){
  if(driver==null)return "Native push is not configured in this build.";
  if(!permission(activity))return "Notifications are off on this device.";
  return opted(activity,api.userId())?"This device is enrolled for native notifications.":"Enable native notifications to receive activity while the app is closed.";
 }
 void settings(){
  final String user=api.userId();final long epoch=api.browserAuthEpoch();
  if(!current(user,epoch))return;
  if(driver==null){new AlertDialog.Builder(activity).setTitle("Native notifications").setMessage(status()).setPositiveButton("OK",null).show();return;}
  if(!opted(activity,api.userId())||!permission(activity)){new AlertDialog.Builder(activity).setTitle("Notifications").setMessage(status()).setNegativeButton("Close",null).setPositiveButton("Enable",(d,w)->enableFor(user,epoch)).show();return;}
  String detail=status()+"\n\nMessage previews and quick actions are "+(NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY?(previews(activity,user)?"on (unlocked device only).":"off. Lock-screen text remains generic."):"not yet configured.");
  AlertDialog.Builder b=new AlertDialog.Builder(activity).setTitle("Notifications").setMessage(detail).setNegativeButton("Close",null)
    .setPositiveButton("Disable",(d,w)->io.execute(()->disableExplicit(user,epoch)));
  if(NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY)b.setNeutralButton(previews(activity,user)?"Hide previews":"Show previews",(d,w)->{if(!current(user,epoch))return;if(previews(activity,user))previews(activity,user,false);else new AlertDialog.Builder(activity).setTitle("Show message previews?").setMessage("Prangon will display decoded message text and reply/like actions when your device is unlocked. On the lock screen only a generic alert appears.").setNegativeButton("Cancel",null).setPositiveButton("Show previews",(x,y)->{if(current(user,epoch))previews(activity,user,true);}).show();});
  b.show();
 }
 void enable(){enableFor(api.userId(),api.browserAuthEpoch());}
 void enableFor(String user,long epoch){
  if(driver==null||!current(user,epoch)){toast("Native notifications aren't configured.");return;}
  if(pending(user,epoch))return;
  synchronized(api){if(!current(user,epoch))return;setOptOut(user,false);}
  if(Build.VERSION.SDK_INT>=33&&activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
    int g=++generation;permissionActor=user;permissionEpoch=epoch;permissionGeneration=g;
    int code=PERMISSION_REQUEST+(REQUEST_SEQUENCE.getAndIncrement()&511);permissionCode=code;
    prefs(activity).edit().putBoolean("permission_requested",true).commit();
    try{activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},code);}
    catch(RuntimeException e){permissionActor="";permissionEpoch=-1;permissionGeneration=-1;permissionCode=-1;toast("Open Android notification settings and try again.");}return;
  }
  if(!permission(activity)){Intent settings=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName());try{activity.startActivity(settings);}catch(Exception e){toast("Enable notifications in Android Settings.");}return;}
  enroll(true,user,epoch);
 }
 boolean permissionResult(int request,int[] grants){
  if(request<PERMISSION_REQUEST||request>=PERMISSION_REQUEST+512)return false;
  if(request!=permissionCode)return true;
  String actor=permissionActor;long epoch=permissionEpoch;int g=permissionGeneration;
  permissionActor="";permissionEpoch=-1;permissionGeneration=-1;permissionCode=-1;
  if(g!=generation||!current(actor,epoch))return true;
  if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)enroll(true,actor,epoch);else toast("Notifications remain off.");return true;
 }
 void resume(){
  String actor=api.userId();long epoch=api.browserAuthEpoch();
  if(driver==null||!current(actor,epoch)||pending(actor,epoch))return;
  if(opted(activity,actor)&&!permission(activity)){io.execute(()->{if(current(actor,epoch))disableExplicit(actor,epoch);});return;}
  boolean wanted=actor.equals(prefs(activity).getString("desired_user",""));
  if(!explicitOptOut(activity,actor)&&permission(activity)&&((wanted&&!opted(activity,actor))||(opted(activity,actor)&&System.currentTimeMillis()-prefs(activity).getLong("registered_at",0)>24*3600_000L)))enroll(false,actor,epoch);
 }
 private void enroll(boolean feedback,String user,long epoch){
  if(!current(user,epoch)||explicitOptOut(activity,user)||driver==null)return;
  final int g=++generation;final Context app=activity.getApplicationContext();enrollingActor=user;enrollingEpoch=epoch;enrollingGeneration=g;
  // User explicitly consented and Android permission is granted. Keep only
  // this account-bound intent during recreation/process loss; never declare
  // enrollment until registration actually succeeds.
  synchronized(api){if(!current(user,epoch)||!permission(activity)||explicitOptOut(app,user)){finishEnrollment(g);return;}prefs(app).edit().putString("desired_user",user).commit();}
  try{
   driver.token(app,(token,error)->{
    if(g!=generation||!current(user,epoch)){finishEnrollment(g);return;}
    if(error!=null||token==null){finishEnrollment(g);if(feedback&&current(user,epoch))toast("Couldn't obtain a device token. Check Google Play services and try again.");return;}
    try{io.execute(()->{try{
      if(g!=generation||!current(user,epoch))return;
      register(app,api,token,user,epoch);
      synchronized(api){if(g!=generation||!current(user,epoch))return;
       prefs(app).edit().putString("opted_user",user).putLong("registered_at",System.currentTimeMillis()).commit();driver.autoInit(true);}
      if(feedback)toast("Device registered. Delivery also requires the server setup.");
    }catch(Exception e){if(feedback&&current(user,epoch))toast("Couldn't register notifications. Check account notification settings and try again.");}finally{finishEnrollment(g);}});}catch(java.util.concurrent.RejectedExecutionException closedActivity){finishEnrollment(g);}
   });
  }catch(Exception|LinkageError e){finishEnrollment(g);if(feedback&&current(user,epoch))toast("Google Play notification service is unavailable.");}
 }
 private static void unregister(Context c,SupabaseApi api,String user,long epoch)throws Exception{
  if(user==null||user.isEmpty()||!user.equals(api.userId())||!api.signedIn()||api.browserAuthEpoch()!=epoch)return;
  api.authForActor(user,epoch,"POST","/rest/v1/rpc/unregister_native_push_device",SupabaseApi.json("p_installation_id",installation(c)).toString().getBytes("UTF-8"),"application/json",null);
 }
 /** Called on background executor before clearing the auth session. Local
  * opt-out is committed first, so offline sign-out cannot display old pushes. */
 void disable(){
  String user=api.userId();long epoch=api.browserAuthEpoch();
  clearLocal();
  try{unregister(activity,api,user,epoch);}catch(Exception ignored){}
 }
 void disableExplicit(String user,long epoch){
  synchronized(api){if(!current(user,epoch))return;setOptOut(user,true);clearLocal();}
  try{unregister(activity,api,user,epoch);}catch(Exception ignored){}
 }
 void clearLocal(){
  generation++;permissionActor="";permissionEpoch=-1;permissionGeneration=-1;permissionCode=-1;enrollingActor="";enrollingEpoch=-1;enrollingGeneration=-1;
  prefs(activity).edit().remove("opted_user").remove("desired_user").remove("registered_at").remove("preview_user").commit();NativeNotificationTickets.clear(activity);
  if(driver!=null){try{driver.autoInit(false);}catch(Exception|LinkageError ignored){}}
  NotificationManager nm=(NotificationManager)activity.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null)nm.cancelAll();
 }
 void close(){generation++;}
 private void toast(String s){activity.runOnUiThread(()->{if(!activity.isFinishing())Toast.makeText(activity,s,Toast.LENGTH_LONG).show();});}
}
