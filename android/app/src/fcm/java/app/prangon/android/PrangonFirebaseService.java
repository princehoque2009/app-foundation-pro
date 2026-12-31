package app.prangon.android;
import android.app.*;
import android.content.*;
import android.os.Build;
import android.graphics.Color;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;

/** Data-only FCM delivery; no auth/session, message content or notification
 * opt-in is inferred from remote data. Never launch an Activity in background. */
public final class PrangonFirebaseService extends FirebaseMessagingService {
 @Override public void onNewToken(String token){super.onNewToken(token);try{NativePushController.rotate(this,token);}catch(RuntimeException|LinkageError ignored){}}
 @Override public void onMessageReceived(RemoteMessage message){
  super.onMessageReceived(message);
  try{handle(message);}catch(RuntimeException|LinkageError ignored){}
 }
 private void handle(RemoteMessage message){
  Map<String,String> data=message.getData();
  String id=data.get("notification_id"),recipient=data.get("recipient_id"),type=data.get("type"),exp=data.get("expires_at");
  try{SupabaseApi.uuid(id);SupabaseApi.uuid(recipient);long expires=Long.parseLong(exp);if(expires<=System.currentTimeMillis()||expires>System.currentTimeMillis()+3600_000L+30_000L)return;}catch(Exception e){return;}
  SupabaseApi api=NativeSession.get(this);
  if(!api.signedIn()||api.recoverySession()||!recipient.equals(api.userId())||!NativePushController.opted(this,recipient)||!NativePushController.permission(this))return;
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);if(nm==null)return;
  boolean urgent="message".equals(type)||"incoming_call".equals(type);
  String channel=urgent?"prangon_messages":"prangon_activity";
  if(Build.VERSION.SDK_INT>=26){
   nm.createNotificationChannel(new NotificationChannel("prangon_messages","Messages and calls",NotificationManager.IMPORTANCE_HIGH));
   nm.createNotificationChannel(new NotificationChannel("prangon_activity","Activity",NotificationManager.IMPORTANCE_DEFAULT));
  }
  Intent open=new Intent(this,NativeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("prangon_notification_id",id);
  PendingIntent pending=PendingIntent.getActivity(this,id.hashCode(),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  int icon=getResources().getIdentifier("ic_prangon_notification","drawable",getPackageName());
  if(icon==0)icon=android.R.drawable.ic_dialog_info;
  String title="Prangon",description="You have a new notification.";
  if("message".equals(type))description="You have a new message.";
  else if("incoming_call".equals(type))description="You have an incoming call.";
  Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,channel):new Notification.Builder(this);
  builder.setSmallIcon(icon).setContentTitle(title).setContentText(description).setColor(0xffed3e53).setContentIntent(pending).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
  if(Build.VERSION.SDK_INT<26)builder.setPriority(urgent?Notification.PRIORITY_HIGH:Notification.PRIORITY_DEFAULT).setDefaults(Notification.DEFAULT_ALL);
  if(Build.VERSION.SDK_INT>=26)builder.setTimeoutAfter(Math.max(0,Long.parseLong(exp)-System.currentTimeMillis()));
  // Recheck local account/permission after preparing notification, so a
  // concurrent sign-out cannot render an old account's alert.
  if(recipient.equals(api.userId())&&NativePushController.opted(this,recipient)&&NativePushController.permission(this))nm.notify(id,1,builder.build());
 }
}
