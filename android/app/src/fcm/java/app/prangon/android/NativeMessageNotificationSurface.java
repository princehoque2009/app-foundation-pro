package app.prangon.android;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
/** Native notification UI only. The FCM provider never sees preview text. */
final class NativeMessageNotificationSurface {
 static final String REPLY_ACTION="app.prangon.android.action.NOTIFICATION_REPLY";
 static final String LIKE_ACTION="app.prangon.android.action.NOTIFICATION_LIKE";
 static final String REMOTE_INPUT="prangon_reply_text";
 static int icon(Context c){int icon=c.getResources().getIdentifier("ic_prangon_notification","drawable",c.getPackageName());return icon==0?android.R.drawable.ic_dialog_info:icon;}
 static boolean unlocked(Context c){KeyguardManager k=(KeyguardManager)c.getSystemService(Context.KEYGUARD_SERVICE);return k==null||!k.isDeviceLocked();}
 static String channel(String type){return "message".equals(type)||"incoming_call".equals(type)?"prangon_messages":"prangon_activity";}
 static NotificationManager manager(Context c){return (NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);}
 static void channels(Context c){
  NotificationManager nm=manager(c);if(nm!=null&&Build.VERSION.SDK_INT>=26){nm.createNotificationChannel(new NotificationChannel("prangon_messages","Messages and calls",NotificationManager.IMPORTANCE_HIGH));nm.createNotificationChannel(new NotificationChannel("prangon_activity","Activity",NotificationManager.IMPORTANCE_DEFAULT));}
 }
 static PendingIntent open(Context c,String notice,String recipient){
  Intent intent=new Intent(c,NativeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("prangon_notification_id",notice).putExtra("prangon_notification_recipient",recipient);
  intent.setData(Uri.parse("prangon-notification://open/"+notice));
  return PendingIntent.getActivity(c,notice.hashCode(),intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
 private static Notification.Builder base(Context c,String notice,String recipient,String type,long exp){
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,channel(type)):new Notification.Builder(c);
  b.setSmallIcon(icon(c)).setColor(0xffed3e53).setContentIntent(open(c,notice,recipient)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
  if(Build.VERSION.SDK_INT<26)b.setPriority(channel(type).equals("prangon_messages")?Notification.PRIORITY_HIGH:Notification.PRIORITY_DEFAULT).setDefaults(Notification.DEFAULT_ALL);
  if(Build.VERSION.SDK_INT>=26)b.setTimeoutAfter(Math.max(1000,exp-System.currentTimeMillis()));
  return b;
 }
 static Notification generic(Context c,String notice,String recipient,String type,long exp){
  String text="message".equals(type)?"You have a new message.":"incoming_call".equals(type)?"You have an incoming call.":"You have a new notification.";
  return base(c,notice,recipient,type,exp).setContentTitle("Prangon").setContentText(text).build();
 }
 private static PendingIntent action(Context c,NativeRichNotificationApi.Preview p,String nonce,boolean reply){
  Intent i=new Intent(c,NativeNotificationActionReceiver.class).setAction(reply?REPLY_ACTION:LIKE_ACTION)
    .setData(Uri.parse("prangon-notification://action/"+p.notificationId+"/"+nonce+"/"+(reply?"reply":"like")))
    .putExtra("notice",p.notificationId).putExtra("recipient",p.recipientId).putExtra("nonce",nonce);
  int flags=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_ONE_SHOT;
  // RemoteInput needs mutability on Android 12+, only this explicit,
  // non-exported, one-shot receiver is mutable. Like/open never mutable.
  flags|=reply?(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0):PendingIntent.FLAG_IMMUTABLE;
  return PendingIntent.getBroadcast(c,(p.notificationId+":"+(reply?"reply":"like")).hashCode(),i,flags);
 }
 static Notification rich(Context c,NativeRichNotificationApi.Preview p,NativeNotificationTickets.Ticket ticket,long exp){
  Notification.Builder b=base(c,p.notificationId,p.recipientId,"message",exp)
    .setContentTitle(p.title).setContentText(p.text).setStyle(new Notification.BigTextStyle().bigText(p.text))
    .setPublicVersion(generic(c,p.notificationId,p.recipientId,"message",exp)).setOnlyAlertOnce(true);
  if(ticket!=null){
   if(ticket.like)b.addAction(new Notification.Action.Builder(icon(c),"Like",action(c,p,ticket.nonce,false)).build());
   if(ticket.reply){
    RemoteInput input=new RemoteInput.Builder(REMOTE_INPUT).setLabel("Reply to Prangon").build();
    Notification.Action.Builder a=new Notification.Action.Builder(icon(c),"Reply",action(c,p,ticket.nonce,true)).addRemoteInput(input);
    if(Build.VERSION.SDK_INT>=24)a.setAllowGeneratedReplies(false);
    b.addAction(a.build());
   }
  }
  return b.build();
 }
 static void status(Context c,String notice,String recipient,String status){
  SupabaseApi api=NativeSession.get(c);
  if(!recipient.equals(api.userId())||!NativePushController.opted(c,recipient)||!NativePushController.permission(c))return;
  NotificationManager nm=manager(c);if(nm==null)return;
  Notification.Builder b=base(c,notice,recipient,"message",System.currentTimeMillis()+15000L).setContentTitle("Prangon").setContentText(status).setOnlyAlertOnce(true).setPublicVersion(generic(c,notice,recipient,"message",System.currentTimeMillis()+15000L));
  nm.notify(notice,1,b.build());
 }
}
