package app.prangon.android;
import android.app.*;
import android.content.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPendingIntent;
import static org.junit.Assert.*;
/** Framework action contract, no Firebase network or production account. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RichNotificationUiTest {
 static final String U="11111111-1111-4111-8111-111111111111",S="22222222-2222-4222-8222-222222222222",C="33333333-3333-4333-8333-333333333333",N="44444444-4444-4444-8444-444444444444",M="55555555-5555-4555-8555-555555555555";
 @Test public void privatePreviewAndScopedOneShotActions(){
  Context app=RuntimeEnvironment.getApplication();NativeNotificationTickets.clear(app);
  NativeNotificationTickets.Ticket ticket=NativeNotificationTickets.issue(app,N,U);assertNotNull(ticket);assertTrue(ticket.like&&ticket.reply);
  NativeNotificationTickets.Ticket duplicate=NativeNotificationTickets.issue(app,N,U);assertEquals(ticket.nonce,duplicate.nonce);
  assertFalse(NativeNotificationTickets.consume(app,N,S,ticket.nonce,NativeNotificationTickets.LIKE));
  assertFalse(NativeNotificationTickets.consume(app,N,U,"66666666-6666-4666-8666-666666666666",NativeNotificationTickets.REPLY));
  NativeRichNotificationApi.Preview source=new NativeRichNotificationApi.Preview(N,M,C,S,U,"Fixture sender","Exact private fixture 💬",false,false);
  long expires=System.currentTimeMillis()+60000;
  Notification publicGeneric=NativeMessageNotificationSurface.generic(app,N,U,"message",expires);
  assertEquals("You have a new message.",publicGeneric.extras.getCharSequence(Notification.EXTRA_TEXT));
  Notification n=NativeMessageNotificationSurface.rich(app,source,ticket,expires);
  assertEquals(source.text,n.extras.getCharSequence(Notification.EXTRA_TEXT));assertEquals(source.title,n.extras.getCharSequence(Notification.EXTRA_TITLE));
  assertEquals(Notification.VISIBILITY_PRIVATE,n.visibility);assertNotNull(n.publicVersion);assertEquals("You have a new message.",n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT));assertNull(n.publicVersion.actions);
  assertEquals(2,n.actions.length);assertEquals("Like",n.actions[0].title);assertEquals("Reply",n.actions[1].title);
  ShadowPendingIntent like=Shadows.shadowOf(n.actions[0].actionIntent),reply=Shadows.shadowOf(n.actions[1].actionIntent),open=Shadows.shadowOf(n.contentIntent);
  assertTrue(like.isImmutable());assertFalse(reply.isImmutable());assertTrue(open.isImmutable());assertTrue(like.isBroadcastIntent());assertTrue(reply.isBroadcastIntent());assertTrue(open.isActivityIntent());
  assertEquals(NativeNotificationActionReceiver.class.getName(),reply.getSavedIntent().getComponent().getClassName());
  assertEquals(NativeMessageNotificationSurface.REPLY_ACTION,reply.getSavedIntent().getAction());assertEquals(N,reply.getSavedIntent().getStringExtra("notice"));
  assertTrue((reply.getFlags()&PendingIntent.FLAG_ONE_SHOT)!=0);assertTrue((like.getFlags()&PendingIntent.FLAG_ONE_SHOT)!=0);
  assertEquals(1,n.actions[1].getRemoteInputs().length);assertEquals(NativeMessageNotificationSurface.REMOTE_INPUT,n.actions[1].getRemoteInputs()[0].getResultKey());
  assertTrue(NativeNotificationTickets.consume(app,N,U,ticket.nonce,NativeNotificationTickets.LIKE));assertFalse(NativeNotificationTickets.consume(app,N,U,ticket.nonce,NativeNotificationTickets.LIKE));
  assertTrue(NativeNotificationTickets.consume(app,N,U,ticket.nonce,NativeNotificationTickets.REPLY));assertFalse(NativeNotificationTickets.consume(app,N,U,ticket.nonce,NativeNotificationTickets.REPLY));
  NativeNotificationTickets.Ticket spent=NativeNotificationTickets.issue(app,N,U);assertEquals(ticket.nonce,spent.nonce);assertFalse(spent.like||spent.reply);
  NativeNotificationTickets.clear(app);assertFalse(NativeNotificationTickets.consume(app,N,U,ticket.nonce,NativeNotificationTickets.REPLY));
  NativeMessageNotificationSurface.channels(app);NotificationManager nm=(NotificationManager)app.getSystemService(Context.NOTIFICATION_SERVICE);assertEquals(NotificationManager.IMPORTANCE_HIGH,nm.getNotificationChannel("prangon_messages").getImportance());
 }
}
