package app.prangon.android;
import android.app.*;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;
import java.util.concurrent.*;

/** Recipient-scoped data-only FCM. Display generic alert first; optional
 * authorized preview is fetched/decrypted on device only when unlocked. */
public final class PrangonFirebaseService extends FirebaseMessagingService {
 @Override public void onNewToken(String token){super.onNewToken(token);try{NativePushController.rotate(this,token);}catch(RuntimeException|LinkageError ignored){}}
 @Override public void onMessageReceived(RemoteMessage msg){super.onMessageReceived(msg);try{handle(msg);}catch(RuntimeException|LinkageError ignored){}}
 private void handle(RemoteMessage message){
  Map<String,String> data=message.getData();
  String id=data.get("notification_id"),recipient=data.get("recipient_id"),type=data.get("type"),exp=data.get("expires_at");final long expires;
  try{SupabaseApi.uuid(id);SupabaseApi.uuid(recipient);expires=Long.parseLong(exp);if(expires<=System.currentTimeMillis()||expires>System.currentTimeMillis()+3630_000L)return;}catch(Exception e){return;}
  SupabaseApi api=NativeSession.get(this);
  if(!api.signedIn()||api.recoverySession()||!recipient.equals(api.userId())||!NativePushController.opted(this,recipient)||!NativePushController.permission(this))return;
  NotificationManager nm=NativeMessageNotificationSurface.manager(this);if(nm==null)return;
  if("incoming_call".equals(type)){
   // Never render a provider-only call alert: recheck the exact live invite.
   ExecutorService callWorker=Executors.newSingleThreadExecutor();
   Future<NativeIncomingCallNotification.Ring> ring=callWorker.submit(()->NativeIncomingCallNotification.resolve(api,id,recipient,expires));
   try{
    NativeIncomingCallNotification.Ring r=ring.get(5,TimeUnit.SECONDS);
    if(r!=null&&r.expiry>System.currentTimeMillis()&&recipient.equals(api.userId())&&NativePushController.opted(this,recipient)&&NativePushController.permission(this))nm.notify(NativeIncomingCallNotification.tag(r.call),1,NativeIncomingCallNotification.build(this,r));
   }catch(Exception ignored){ring.cancel(true);}finally{callWorker.shutdownNow();}
   return;
  }
  NativeMessageNotificationSurface.channels(this);
  nm.notify(id,1,NativeMessageNotificationSurface.generic(this,id,recipient,type,expires));
  if(!"message".equals(type)||!NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY||!NativePushController.previews(this,recipient)||!NativeMessageNotificationSurface.unlocked(this))return;
  ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"prangon-notification-preview");t.setDaemon(true);return t;});
  Future<NativeRichNotificationApi.Preview> future=worker.submit(()->new NativeRichNotificationApi(api).preview(id));
  try{
   NativeRichNotificationApi.Preview preview=future.get(4,TimeUnit.SECONDS);
   if(preview==null||!recipient.equals(api.userId())||!NativePushController.previews(this,recipient)||!NativePushController.permission(this)||!NativeMessageNotificationSurface.unlocked(this))return;
   if(preview.read){nm.cancel(id,1);return;}
   NativeNotificationTickets.Ticket ticket=NativeNotificationTickets.issue(this,id,recipient);
   nm.notify(id,1,NativeMessageNotificationSurface.rich(this,preview,ticket,expires));
  }catch(Exception ignored){future.cancel(true);}finally{worker.shutdownNow();}
 }
}
