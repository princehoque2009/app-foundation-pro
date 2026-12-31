package app.prangon.android;
import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowService;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35})
public class CallForegroundServiceTest {
    private ActivityController<Activity> activityController;
    private Activity activity;
    private ShadowApplication app;
    private ShadowNotificationManager notices;
    private ServiceController<NativeCallForegroundService> controller;
    private static class Owner implements NativeCallForegroundService.Owner {
        int ready,stopped,hangups;
        String last;
        @Override public void onCallServiceReady(String token){ready++;last=token;}
        @Override public void onCallServiceStopped(String token){stopped++;last=token;}
        @Override public void onCallServiceHangup(String token){hangups++;last=token;}
    }
    @Before public void setup(){
        activityController=Robolectric.buildActivity(Activity.class).setup();
        activity=activityController.get();
        app=Shadows.shadowOf(RuntimeEnvironment.getApplication());
        app.grantPermissions(Manifest.permission.RECORD_AUDIO,Manifest.permission.CAMERA);
        if(Build.VERSION.SDK_INT>=33)app.grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        notices=Shadows.shadowOf(activity.getSystemService(NotificationManager.class));
        notices.setNotificationsEnabled(true);
        app.clearStartedServices();
    }
    @After public void cleanup(){if(controller!=null)controller.destroy();if(activityController!=null)activityController.pause().stop().destroy();}
    private NativeCallForegroundService configured(Owner owner,boolean video){
        String lease=NativeCallForegroundService.arm(activity,owner,video,true,true);
        assertNotNull("visible authorized user action should arm foreground controls",lease);
        Intent start=app.getNextStartedService();
        assertNotNull("explicit service start",start);
        assertEquals(NativeCallForegroundService.class.getName(),start.getComponent().getClassName());
        controller=Robolectric.buildService(NativeCallForegroundService.class).create();
        NativeCallForegroundService service=controller.get();
        assertEquals(NativeCallForegroundService.START_NOT_STICKY,service.onStartCommand(start,0,1));
        assertEquals(1,owner.ready);assertEquals(lease,owner.last);
        assertTrue(NativeCallForegroundService.ready(lease,owner));
        ShadowService shadow=Shadows.shadowOf(service);
        assertTrue(shadow.isLastForegroundNotificationAttached());
        Notification n=shadow.getLastForegroundNotification();assertNotNull(n);
        assertTrue((n.flags&Notification.FLAG_ONGOING_EVENT)!=0);
        assertEquals(Notification.CATEGORY_CALL,n.category);
        assertNotNull(n.contentIntent);
        if(Build.VERSION.SDK_INT>=30){
            int expected=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE|(video?ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA:0);
            assertEquals(expected,service.getForegroundServiceType());
        }
        return service;
    }
    private Intent hangup(NativeCallForegroundService service){
        Notification n=Shadows.shadowOf(service).getLastForegroundNotification();
        assertNotNull(n.actions);assertTrue(n.actions.length>0);
        for(Notification.Action action:n.actions){
            Intent intent=Shadows.shadowOf(action.actionIntent).getSavedIntent();
            if(intent.getAction()!=null&&intent.getAction().equals("app.prangon.android.END_ONGOING_CALL"))return intent;
        }
        fail("real Hang up PendingIntent required");return null;
    }
    @Test public void voicePromotesAndRealHangupEndsExactLease(){
        Owner o=new Owner();NativeCallForegroundService service=configured(o,false);String token=o.last;
        Intent hang=hangup(service);
        assertEquals(NativeCallForegroundService.START_NOT_STICKY,service.onStartCommand(hang,0,2));
        assertEquals(1,o.hangups);assertFalse(NativeCallForegroundService.ready(token,o));
        assertTrue(Shadows.shadowOf(service).isForegroundStopped());
    }
    @Test public void videoTypedAndUnexpectedServiceStopNotifiesOwner(){
        Owner o=new Owner();NativeCallForegroundService service=configured(o,true);String token=o.last;
        controller.destroy();controller=null;
        assertEquals(1,o.stopped);assertFalse(NativeCallForegroundService.ready(token,o));
    }
    @Test public void refusedWithoutUserActionPermissionsOrVisibleActivity(){
        Owner o=new Owner();
        assertNull(NativeCallForegroundService.arm(activity,o,false,false,true));
        assertNull(NativeCallForegroundService.arm(activity,o,false,true,false));
        app.denyPermissions(Manifest.permission.RECORD_AUDIO);
        assertNull(NativeCallForegroundService.arm(activity,o,false,true,true));
        app.grantPermissions(Manifest.permission.RECORD_AUDIO);
        app.denyPermissions(Manifest.permission.CAMERA);
        assertNull(NativeCallForegroundService.arm(activity,o,true,true,true));
        app.grantPermissions(Manifest.permission.CAMERA);
        notices.setNotificationsEnabled(false);
        assertNull(NativeCallForegroundService.arm(activity,o,false,true,true));
        assertNull(app.getNextStartedService());assertEquals(0,o.ready);
    }
    @Test public void staleHangupCannotAffectNewCallAndTaskRemovalEndsIt(){
        Owner a=new Owner();NativeCallForegroundService first=configured(a,false);
        Intent stale=hangup(first);
        NativeCallForegroundService.stop(activity,a.last,a);controller.destroy();controller=null;
        Owner b=new Owner();NativeCallForegroundService second=configured(b,false);
        second.onStartCommand(stale,0,2);
        assertEquals(0,b.hangups);assertTrue(NativeCallForegroundService.ready(b.last,b));
        second.onTaskRemoved(new Intent());
        assertEquals(1,b.hangups);assertFalse(NativeCallForegroundService.ready(b.last,b));
    }
}
