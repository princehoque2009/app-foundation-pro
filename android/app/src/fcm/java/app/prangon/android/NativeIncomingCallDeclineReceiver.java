package app.prangon.android;

import android.app.*;
import android.content.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Explicit immutable one-shot action: only a still-ringing invite belonging
 * to the currently signed-in recipient can be declined. No media starts. */
public final class NativeIncomingCallDeclineReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent i){
  if(i==null||!NativeIncomingCallNotification.DECLINE.equals(i.getAction()))return;
  Context app=context.getApplicationContext();String notice=i.getStringExtra("notice"),recipient=i.getStringExtra("recipient"),call=i.getStringExtra("call");long expiry=i.getLongExtra("expires",0);
  try{SupabaseApi.uuid(notice);SupabaseApi.uuid(recipient);SupabaseApi.uuid(call);}catch(Exception e){return;}
  if(expiry<=System.currentTimeMillis()||!NativePushController.opted(app,recipient)||!NativePushController.permission(app)||!NativeMessageNotificationSurface.unlocked(app))return;
  SupabaseApi api=NativeSession.get(app);if(!api.signedIn()||api.recoverySession()||!recipient.equals(api.userId()))return;
  PendingResult pending=goAsync();AtomicBoolean finished=new AtomicBoolean();
  ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();ExecutorService worker=Executors.newSingleThreadExecutor();
  Runnable release=()->{if(finished.compareAndSet(false,true))pending.finish();};
  timer.schedule(()->{release.run();timer.shutdown();},8,TimeUnit.SECONDS);
  worker.execute(()->{try{
   NativeIncomingCallNotification.Ring r=NativeIncomingCallNotification.resolve(api,notice,recipient,expiry);
   if(r!=null&&call.equals(r.call)&&recipient.equals(api.userId())&&NativePushController.opted(app,recipient)&&NativePushController.permission(app)&&NativeMessageNotificationSurface.unlocked(app)&&r.expiry>System.currentTimeMillis()){
    // Existing server RPC checks receiver and ringing state under row lock;
    // a concurrently accepted or stale invitation cannot be declined.
    new NativeCallApi(api).finish(r.call,true,0);
   }
   NotificationManager nm=NativeMessageNotificationSurface.manager(app);if(nm!=null&&recipient.equals(api.userId()))nm.cancel(NativeIncomingCallNotification.tag(call),1);
  }catch(Exception ignored){}finally{timer.shutdownNow();release.run();worker.shutdown();}});
 }
}
