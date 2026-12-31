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
 static final int PERMISSION_REQUEST=172;
 private static final String PREFS="native-push-v1";
 private static final Object LOCK=new Object();
 interface Result {void complete(String token,Exception error);}
 interface Driver {void token(Context c,Result r);void autoInit(boolean value);void deleteToken();}
 private final Activity activity;
 private final SupabaseApi api;
 private final Executor io;
 private final Driver driver;
 private volatile int generation;
 NativePushController(Activity a,SupabaseApi api,Executor io){activity=a;this.api=api;this.io=io;driver=loadDriver();}
 private static Driver loadDriver(){try{return (Driver)Class.forName("app.prangon.android.FcmNativePushDriver").getDeclaredConstructor().newInstance();}catch(Exception|LinkageError e){return null;}}
 private static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
 static String installation(Context c){synchronized(LOCK){SharedPreferences p=prefs(c);String id=p.getString("installation_id",null);if(id==null){id=UUID.randomUUID().toString();p.edit().putString("installation_id",id).commit();}return id;}}
 static boolean previews(Context c,String user){return opted(c,user)&&user.equals(prefs(c).getString("preview_user",""));}
 static void previews(Context c,String user,boolean enabled){if(enabled&&opted(c,user))prefs(c).edit().putString("preview_user",user).commit();else{prefs(c).edit().remove("preview_user").commit();NativeNotificationTickets.clear(c);}}
 static boolean opted(Context c,String user){return user!=null&&!user.isEmpty()&&user.equals(prefs(c).getString("opted_user",""));}
 static boolean permission(Context c){if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;if(Build.VERSION.SDK_INT>=24){NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null&&!nm.areNotificationsEnabled())return false;}return true;}
 static void register(Context c,SupabaseApi api,String token,String expectedUser)throws Exception{
  if(!api.signedIn()||api.recoverySession()||!expectedUser.equals(api.userId()))throw new IllegalStateException("Sign-in changed");
  if(!permission(c))throw new IllegalStateException("Notification permission is off");
  api.auth("POST","/rest/v1/rpc/register_native_push_device",SupabaseApi.json("p_installation_id",installation(c),"p_token",token).toString().getBytes("UTF-8"),"application/json",null);
  if(!expectedUser.equals(api.userId()))throw new IllegalStateException("Sign-in changed");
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
 void maybeOffer(){
  if(driver==null||!api.signedIn()||api.recoverySession()||opted(activity,api.userId()))return;
  String user=api.userId();SharedPreferences p=prefs(activity);long now=System.currentTimeMillis();
  if(user.equals(p.getString("offered_user",""))&&now-p.getLong("offered_at",0)<7*86400_000L)return;
  p.edit().putString("offered_user",user).putLong("offered_at",now).apply();
  new AlertDialog.Builder(activity).setTitle("Stay in the loop").setMessage("Get Prangon messages and activity on this device, even when the app isn't open. You can turn them off anytime.").setNegativeButton("Later",null).setPositiveButton("Enable",(d,w)->enable()).show();
 }
 void settings(){
  if(driver==null){new AlertDialog.Builder(activity).setTitle("Native notifications").setMessage(status()).setPositiveButton("OK",null).show();return;}
  if(!opted(activity,api.userId())||!permission(activity)){new AlertDialog.Builder(activity).setTitle("Notifications").setMessage(status()).setNegativeButton("Close",null).setPositiveButton("Enable",(d,w)->enable()).show();return;}
  final String user=api.userId();
  String detail=status()+"\n\nMessage previews and quick actions are "+(NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY?(previews(activity,user)?"on (unlocked device only).":"off. Lock-screen text remains generic."):"not yet configured.");
  AlertDialog.Builder b=new AlertDialog.Builder(activity).setTitle("Notifications").setMessage(detail).setNegativeButton("Close",null)
    .setPositiveButton("Disable",(d,w)->io.execute(this::disable));
  if(NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY)b.setNeutralButton(previews(activity,user)?"Hide previews":"Show previews",(d,w)->{if(previews(activity,user))previews(activity,user,false);else new AlertDialog.Builder(activity).setTitle("Show message previews?").setMessage("Prangon will display decoded message text and reply/like actions when your device is unlocked. On the lock screen only a generic alert appears.").setNegativeButton("Cancel",null).setPositiveButton("Show previews",(x,y)->previews(activity,user,true)).show();});
  b.show();
 }
 void enable(){
  if(driver==null||!api.signedIn()||api.recoverySession()){toast("Native notifications aren't configured.");return;}
  if(Build.VERSION.SDK_INT>=33&&activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
    activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},PERMISSION_REQUEST);return;
  }
  if(!permission(activity)){Intent settings=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName());try{activity.startActivity(settings);}catch(Exception e){toast("Enable notifications in Android Settings.");}return;}
  enroll(true);
 }
 boolean permissionResult(int request,int[] grants){
  if(request!=PERMISSION_REQUEST)return false;
  if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)enroll(true);else toast("Notifications remain off.");return true;
 }
 void resume(){
  if(driver==null||!api.signedIn()||api.recoverySession())return;
  if(opted(activity,api.userId())&&!permission(activity)){io.execute(this::disable);return;}
  if(opted(activity,api.userId())&&System.currentTimeMillis()-prefs(activity).getLong("registered_at",0)>24*3600_000L)enroll(false);
 }
 private void enroll(boolean feedback){
  final int g=++generation;final String user=api.userId();final Context app=activity.getApplicationContext();
  try{
   driver.token(app,(token,error)->{
    if(error!=null||token==null){if(feedback)toast("Couldn't obtain a device token. Check Google Play services and try again.");return;}
    io.execute(()->{try{
      if(g!=generation||!user.equals(api.userId()))return;
      register(app,api,token,user);
      if(g!=generation||!user.equals(api.userId()))return;
      prefs(app).edit().putString("opted_user",user).putLong("registered_at",System.currentTimeMillis()).commit();driver.autoInit(true);
      if(feedback)toast("Device registered. Delivery also requires the server setup.");
    }catch(Exception e){if(feedback)toast("Couldn't register notifications. Check account notification settings and try again.");}});
   });
  }catch(Exception|LinkageError e){if(feedback)toast("Google Play notification service is unavailable.");}
 }
 private static void unregister(Context c,SupabaseApi api,String user)throws Exception{
  if(user==null||user.isEmpty()||!user.equals(api.userId())||!api.signedIn())return;
  api.auth("POST","/rest/v1/rpc/unregister_native_push_device",SupabaseApi.json("p_installation_id",installation(c)).toString().getBytes("UTF-8"),"application/json",null);
 }
 /** Called on background executor before clearing the auth session. Local
  * opt-out is committed first, so offline sign-out cannot display old pushes. */
 void disable(){
  generation++;String user=api.userId();
  clearLocal();
  try{unregister(activity,api,user);}catch(Exception ignored){}
 }
 void clearLocal(){
  prefs(activity).edit().remove("opted_user").remove("registered_at").remove("preview_user").commit();NativeNotificationTickets.clear(activity);
  if(driver!=null){try{driver.autoInit(false);}catch(Exception|LinkageError ignored){}}
  NotificationManager nm=(NotificationManager)activity.getSystemService(Context.NOTIFICATION_SERVICE);if(nm!=null)nm.cancelAll();
 }
 void close(){generation++;}
 private void toast(String s){activity.runOnUiThread(()->{if(!activity.isFinishing())Toast.makeText(activity,s,Toast.LENGTH_LONG).show();});}
}
