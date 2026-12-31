package app.prangon.android;
import android.app.*;import android.content.*;import android.os.Build;
import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.Config;import org.robolectric.shadows.ShadowPendingIntent;
import java.net.URI;import java.text.SimpleDateFormat;import java.util.*;
import static org.junit.Assert.*;
/** Synthetic notification/invite fixtures: no provider, production user, or real call. */
@RunWith(RobolectricTestRunner.class) @Config(sdk={26,35})
public class IncomingCallNotificationTest {
 static final String U="11111111-1111-4111-8111-111111111111",S="22222222-2222-4222-8222-222222222222",C="33333333-3333-4333-8333-333333333333",N="44444444-4444-4444-8444-444444444444",G="55555555-5555-4555-8555-555555555555",X="66666666-6666-4666-8666-666666666666";
 static JSONObject j(Object... x)throws Exception{return SupabaseApi.json(x);}
 static String stamp(long value){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date(value));}
 static class Store implements SupabaseApi.Store {String saved;public String load(){return saved;}public void save(String s){saved=s;}public void clear(){saved=null;}}
 static class Fake implements SupabaseApi.Transport {
  JSONObject notice,call;int noticeReads,callReads,writes;
  Fake()throws Exception{notice=j("id",N,"user_id",U,"from_user_id",S,"type","incoming_call","action_url","/messages?friend="+S+"&call="+C,"is_read",false,"from_user",j("display_name","Fixture caller"));call=j("id",C,"caller_id",S,"receiver_id",U,"conversation_id",G,"call_type","video","status","ringing","expires_at",stamp(System.currentTimeMillis()+45000),"offer",NativeCallApi.sdp("offer","v=0\r\ns=fixture\r\n"));}
  @Override public SupabaseApi.Reply execute(String method,String url,Map<String,String> h,byte[] body)throws Exception{
   assertEquals("Bearer mock-user",h.get("Authorization"));URI uri=URI.create(url);String path=uri.getPath();
   if("GET".equals(method)&&path.endsWith("/notifications")){noticeReads++;assertTrue(uri.getQuery().contains("user_id=eq."+U));assertTrue(uri.getQuery().contains("id=eq."+N));return new SupabaseApi.Reply(200,notice==null?"[]":new JSONArray().put(notice).toString());}
   if("GET".equals(method)&&path.endsWith("/call_invites")){callReads++;assertTrue(uri.getQuery().contains("id=eq."+C));return new SupabaseApi.Reply(200,call==null?"[]":new JSONArray().put(call).toString());}
   if("POST".equals(method)&&path.endsWith("/transition_call_invite")){writes++;JSONObject p=new JSONObject(new String(body,"UTF-8"));assertEquals(C,p.getString("p_id"));assertEquals("rejected",p.getString("p_status"));assertFalse(p.has("p_answer"));call.put("status","rejected");return new SupabaseApi.Reply(200,call.toString());}
   throw new AssertionError("Unexpected request");
  }
 }
 static SupabaseApi api(Fake f,String user)throws Exception{Store s=new Store();s.saved=j("access_token","mock-user","refresh_token","x","expires_at",System.currentTimeMillis()/1000+10000,"user",j("id",user)).toString();return new SupabaseApi(s,f);}
 static NativeIncomingCallNotification.Ring resolve(Fake f)throws Exception{return NativeIncomingCallNotification.resolve(api(f,U),N,U,System.currentTimeMillis()+50000);}
 @Test public void onlyTrustedRingingInviteAndImmutableUi()throws Exception{
  Fake f=new Fake();NativeIncomingCallNotification.Ring ring=resolve(f);assertNotNull(ring);assertEquals(S,ring.caller);assertEquals(U,ring.recipient);assertEquals(C,ring.call);assertEquals("call:"+C,NativeIncomingCallNotification.tag(ring.call));assertEquals("Fixture caller",ring.name);assertTrue(ring.video);assertTrue(ring.expiry<=System.currentTimeMillis()+45000);assertEquals(0,f.writes);
  Context c=RuntimeEnvironment.getApplication();Notification n=NativeIncomingCallNotification.build(c,ring);assertEquals(Notification.CATEGORY_CALL,n.category);assertEquals(Notification.VISIBILITY_PRIVATE,n.visibility);assertNotNull(n.publicVersion);assertEquals("Incoming call",n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT));assertNull(n.publicVersion.actions);assertNull(n.fullScreenIntent);
  ShadowPendingIntent open=Shadows.shadowOf(n.contentIntent);assertTrue(open.isImmutable());assertTrue(open.isActivityIntent());assertEquals(NativeActivity.class.getName(),open.getSavedIntent().getComponent().getClassName());assertEquals(N,open.getSavedIntent().getStringExtra("prangon_notification_id"));assertEquals(U,open.getSavedIntent().getStringExtra("prangon_notification_recipient"));
  assertNotNull(n.actions);assertEquals(2,n.actions.length);boolean decline=false,answer=false;
  for(Notification.Action a:n.actions){ShadowPendingIntent p=Shadows.shadowOf(a.actionIntent);assertTrue(p.isImmutable());if(p.isBroadcastIntent()){decline=true;assertEquals(NativeIncomingCallDeclineReceiver.class.getName(),p.getSavedIntent().getComponent().getClassName());assertTrue((p.getFlags()&PendingIntent.FLAG_ONE_SHOT)!=0);assertEquals(C,p.getSavedIntent().getStringExtra("call"));}else{answer=true;assertTrue(p.isActivityIntent());assertEquals(NativeActivity.class.getName(),p.getSavedIntent().getComponent().getClassName());}}assertTrue(decline&&answer);
  NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);assertEquals(NotificationManager.IMPORTANCE_HIGH,nm.getNotificationChannel(NativeIncomingCallNotification.CHANNEL).getImportance());
  new NativeCallApi(api(f,U)).finish(ring.call,true,0);assertEquals(1,f.writes);assertNull(resolve(f));
 }
 @Test public void rejectsStaleForeignReadAndForgedRoute()throws Exception{
  Fake f=new Fake();assertNull(NativeIncomingCallNotification.resolve(api(f,X),N,U,System.currentTimeMillis()+50000));assertEquals(0,f.noticeReads);
  f.notice.put("is_read",true);assertNull(resolve(f));assertEquals(0,f.callReads);
  f=new Fake();f.notice.put("from_user_id",X);assertNull(resolve(f));assertEquals(0,f.callReads);
  f=new Fake();f.notice.put("action_url","https://example.com/messages?friend="+S+"&call="+C);assertNull(resolve(f));
  f=new Fake();f.notice.put("action_url","/messages?friend="+S+"&call="+C+"&call="+X);assertNull(resolve(f));
  f=new Fake();f.call.put("caller_id",X);assertNull(resolve(f));
  f=new Fake();f.call.put("status","accepted");assertNull(resolve(f));
  f=new Fake();f.call.put("expires_at",stamp(System.currentTimeMillis()-1000));assertNull(resolve(f));
  f=new Fake();assertNull(NativeIncomingCallNotification.resolve(api(f,U),N,U,System.currentTimeMillis()-1));assertEquals(0,f.noticeReads);assertEquals(0,f.writes);
 }
}
