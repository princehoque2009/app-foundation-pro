package app.prangon.android;
import android.app.RemoteInput;
import android.content.*;
import android.os.Bundle;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
/** Only explicit notification PendingIntents can reach this non-exported
 * receiver. Verify ticket/current account and exact message again on server. */
public final class NativeNotificationActionReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){
  if(intent==null||!NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY)return;
  final Context app=context.getApplicationContext();
  final boolean reply=NativeMessageNotificationSurface.REPLY_ACTION.equals(intent.getAction());
  if(!reply&&!NativeMessageNotificationSurface.LIKE_ACTION.equals(intent.getAction()))return;
  final String notice=intent.getStringExtra("notice"),recipient=intent.getStringExtra("recipient"),nonce=intent.getStringExtra("nonce");
  try{SupabaseApi.uuid(notice);SupabaseApi.uuid(recipient);SupabaseApi.uuid(nonce);}catch(Exception e){return;}
  final SupabaseApi api=NativeSession.get(app);
  if(!recipient.equals(api.userId())||!api.signedIn()||api.recoverySession()||!NativePushController.previews(app,recipient)||
    !NativePushController.permission(app)||!NativeMessageNotificationSurface.unlocked(app))return;
  final String plain;
  if(reply){Bundle result=RemoteInput.getResultsFromIntent(intent);CharSequence value=result==null?null:result.getCharSequence(NativeMessageNotificationSurface.REMOTE_INPUT);plain=value==null?"":value.toString().trim();if(plain.isEmpty()||plain.length()>5000)return;}
  else plain=null;
  if(!NativeNotificationTickets.consume(app,notice,recipient,nonce,reply?NativeNotificationTickets.REPLY:NativeNotificationTickets.LIKE))return;
  PendingResult pending=goAsync();AtomicBoolean released=new AtomicBoolean(false);
  ScheduledExecutorService timeout=Executors.newSingleThreadScheduledExecutor();
  ExecutorService work=Executors.newSingleThreadExecutor();
  Runnable release=()->{if(released.compareAndSet(false,true))pending.finish();};
  // Never block BroadcastReceiver indefinitely. Transport and server
  // operations remain idempotent if network confirmation is ambiguous.
  timeout.schedule(()->{try{NativeMessageNotificationSurface.status(app,notice,recipient,"Not confirmed. Open the chat to check.");}finally{release.run();timeout.shutdown();}},8,TimeUnit.SECONDS);
  work.execute(()->{
   try{
    if(!recipient.equals(api.userId())||!NativePushController.previews(app,recipient)||!NativeMessageNotificationSurface.unlocked(app))return;
    NativeRichNotificationApi data=new NativeRichNotificationApi(api);
    if(reply){data.reply(notice,plain);NativeMessageNotificationSurface.status(app,notice,recipient,"Reply sent");}
    else {data.like(notice);NativeMessageNotificationSurface.status(app,notice,recipient,"Liked");}
   }catch(Exception e){NativeMessageNotificationSurface.status(app,notice,recipient,"Not confirmed. Open the chat to check.");}
   finally{timeout.shutdownNow();release.run();work.shutdown();}
  });
 }
}
