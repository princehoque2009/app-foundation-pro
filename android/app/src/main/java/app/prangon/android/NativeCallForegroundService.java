package app.prangon.android;

import android.Manifest;
import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** A non-exported, non-sticky foreground lifetime lease for the live call
 * controller. Never creates a peer, starts capture, retrieves auth or recovers
 * a call by itself. Activity destruction/force-stop intentionally ends media.
 * All registry operations run on the app's main thread. */
public final class NativeCallForegroundService extends Service {
    private static final String CHANNEL="prangon_ongoing_calls_v1";
    private static final int NOTICE=0x50524341;
    private static final String START="app.prangon.android.START_ONGOING_CALL";
    private static final String HANGUP="app.prangon.android.END_ONGOING_CALL";
    private static final String TOKEN="call_controls_token";
    interface Owner {
        void onCallServiceReady(String token);
        void onCallServiceStopped(String token);
        void onCallServiceHangup(String token);
    }
    private static final CallControlLease<Owner> lease=new CallControlLease<>();
    private String promoted;

    static boolean micGranted(Context c){return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
    static boolean cameraGranted(Context c){return c.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    private static NotificationManager manager(Context c){return c.getSystemService(NotificationManager.class);}
    private static void createChannel(Context c){
        if(Build.VERSION.SDK_INT>=26){
            NotificationManager nm=manager(c);if(nm==null)return;
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Ongoing Prangon calls",NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Controls for voice and video calls you have started or answered.");
            channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }
    static boolean notificationsAvailable(Context c) {
        if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false;
        NotificationManager nm=manager(c);if(nm==null)return false;
        if(Build.VERSION.SDK_INT>=24&&!nm.areNotificationsEnabled())return false;
        if(Build.VERSION.SDK_INT>=26){NotificationChannel channel=nm.getNotificationChannel(CHANNEL);if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return false;}
        return true;
    }
    /** Only NativeCalls invokes this after explicit visible start/answer.
     * A random, process-local token prevents stale PendingIntent actions or a
     * service restart from operating on a newer call. */
    static String arm(Activity activity, Owner listener, boolean video,boolean visible,boolean userInitiated) {
        if(activity==null||listener==null||activity.isFinishing()||activity.isDestroyed())return null;
        try { createChannel(activity); } catch(RuntimeException e) {return null;}
        if(!CallForegroundPolicy.mayArm(visible,userInitiated,micGranted(activity),video,cameraGranted(activity),notificationsAvailable(activity)))return null;
        String token=lease.arm(listener,video);if(token==null)return null;
        Intent intent=new Intent(activity,NativeCallForegroundService.class).setAction(START).putExtra(TOKEN,token);
        try {
            if(Build.VERSION.SDK_INT>=26)activity.startForegroundService(intent);else activity.startService(intent);
            return token;
        }catch(RuntimeException e){clear(token);return null;}
    }
    static boolean ready(String token,Owner listener) {return lease.ready(token,listener);}
    static void stop(Context context,String token,Owner listener) {
        if(listener==null||lease.current(token)!=listener)return;
        clear(token);
        try{context.stopService(new Intent(context,NativeCallForegroundService.class));}catch(RuntimeException ignored){}
    }
    private static void clear(String token){lease.clear(token);}
    private static Owner current(String token){return lease.current(token);}
    @Override public IBinder onBind(Intent intent){return null;}

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        String token=intent==null?null:intent.getStringExtra(TOKEN);
        Owner current=current(token);
        String action=intent==null?null:intent.getAction();
        if(HANGUP.equals(action)){
            // Stale notification cannot hang up a newer call.
            if(current!=null&&token.equals(promoted)){current.onCallServiceHangup(token);shutdown(token);}
            else if(promoted==null)stopSelf(startId);
            return START_NOT_STICKY;
        }
        if(!START.equals(action)||current==null){
            if(promoted==null)stopSelf(startId);
            return START_NOT_STICKY;
        }
        if(token.equals(promoted)&&lease.ready(token,current))return START_NOT_STICKY;
        // Start only for the already armed visible user action. Android 14+
        // independently checks while-in-use microphone/camera entitlement.
        try {
            boolean armedVideo=lease.video(token);
            if(!micGranted(this)||(armedVideo&&!cameraGranted(this))||!notificationsAvailable(this))throw new SecurityException("Call controls unavailable");
            createChannel(this);
            final Notification notification=notification(token,armedVideo);
            if(Build.VERSION.SDK_INT>=30) {
                int types=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                if(armedVideo)types|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
                startForeground(NOTICE,notification,types);
            }else startForeground(NOTICE,notification);
            promoted=token;if(!lease.markReady(token))throw new SecurityException("Call owner unavailable");current.onCallServiceReady(token);
        }catch(RuntimeException e){
            clear(token);current.onCallServiceStopped(token);
            removeForeground();stopSelf(startId);
        }
        return START_NOT_STICKY;
    }
    private Notification notification(String token,boolean video) {
        final int immutable=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
        Intent show=new Intent(this,NativeActivity.class).setAction("app.prangon.android.RETURN_ONGOING_CALL")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open=PendingIntent.getActivity(this,NOTICE,show,immutable);
        // Data is unique for each lease; stale PendingIntents never update into
        // a new token's action. The service isn't exported.
        Intent hang=new Intent(this,NativeCallForegroundService.class).setAction(HANGUP)
            .setData(android.net.Uri.parse("prangon-call-controls://hangup/"+token)).putExtra(TOKEN,token);
        PendingIntent end=PendingIntent.getService(this,NOTICE,hang,immutable);
        String title=video?"Prangon video call":"Prangon voice call";
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_prangon_notification).setContentTitle(title)
            .setContentText("Open Prangon to view call controls.")
            .setContentIntent(open).setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true).setOnlyAlertOnce(true)
            .setShowWhen(false).setPriority(Notification.PRIORITY_HIGH);
        if(Build.VERSION.SDK_INT>=31){
            Person person=new Person.Builder().setName(title).setImportant(true).build();
            b.setStyle(Notification.CallStyle.forOngoingCall(person,end)).addPerson(person);
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }else b.addAction(android.R.drawable.ic_menu_close_clear_cancel,"Hang up",end);
        return b.build();
    }
    private void removeForeground(){
        if(Build.VERSION.SDK_INT>=24)stopForeground(STOP_FOREGROUND_REMOVE);else stopForeground(true);
    }
    private void shutdown(String token){
        clear(token);promoted=null;removeForeground();stopSelf();
    }
    @Override public void onTaskRemoved(Intent rootIntent) {
        String token=promoted;Owner callback=current(token);
        if(callback!=null)callback.onCallServiceHangup(token);
        shutdown(token);
        super.onTaskRemoved(rootIntent);
    }
    @Override public void onDestroy(){
        String token=promoted;Owner callback=current(token);
        clear(token);promoted=null;removeForeground();
        if(callback!=null)callback.onCallServiceStopped(token);
        super.onDestroy();
    }
}
