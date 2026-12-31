package app.prangon.android;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import org.json.*;
import java.util.*;

/** Resolve a trusted, recipient-owned notice and actual live invite before ringing.
 * No identity, SDP, caller ID, or call URL is accepted from FCM payload. */
final class NativeIncomingCallNotification {
 static final String CHANNEL="prangon_incoming_calls_v1";
 static final String DECLINE="app.prangon.android.action.DECLINE_INCOMING_CALL";
 static final class Ring {
  final String notice,recipient,caller,call,name; final boolean video; final long expiry;
  Ring(String n,String r,String s,String c,String display,boolean v,long e){notice=n;recipient=r;caller=s;call=c;name=display;video=v;expiry=e;}
 }
 static Ring resolve(SupabaseApi api,String notice,String recipient,long providerExpiry)throws Exception{
  notice=SupabaseApi.uuid(notice);recipient=SupabaseApi.uuid(recipient);
  if(!api.signedIn()||api.recoverySession()||!recipient.equals(api.userId())||providerExpiry<=System.currentTimeMillis())return null;
  JSONArray rows=api.list("notifications","select","id,user_id,from_user_id,type,action_url,is_read,from_user:profiles!notifications_from_user_id_fkey(display_name,username)","id","eq."+notice,"user_id","eq."+recipient,"type","eq.incoming_call","limit","1");
  if(rows.length()!=1||!recipient.equals(api.userId()))return null;
  JSONObject n=rows.getJSONObject(0);
  if(!notice.equals(n.optString("id"))||!recipient.equals(n.optString("user_id"))||!"incoming_call".equals(n.optString("type"))||n.optBoolean("is_read"))return null;
  String sender=SupabaseApi.uuid(n.optString("from_user_id"));
  Uri route=Uri.parse(n.optString("action_url"));
  if(route.getScheme()!=null||route.getAuthority()!=null||route.getFragment()!=null||!"/messages".equals(route.getPath())||route.getQueryParameters("friend").size()!=1||route.getQueryParameters("call").size()!=1||route.getQueryParameterNames().size()!=2||!sender.equals(route.getQueryParameter("friend")))return null;
  String id=SupabaseApi.uuid(route.getQueryParameter("call"));
  NativeCallApi.Invite call=new NativeCallApi(api).get(id);
  if(call==null||!call.incoming(recipient)||!sender.equals(call.caller)||!recipient.equals(api.userId()))return null;
  long expiry=Math.min(NativeCallApi.expiryMillis(call.expires),providerExpiry);
  if(expiry<=System.currentTimeMillis()||expiry>System.currentTimeMillis()+65000L)return null;
  JSONObject p=n.optJSONObject("from_user");String name=p==null?"Prangon member":p.optString("display_name","").trim();if(name.isEmpty()&&p!=null)name=p.optString("username","").trim();if(name.isEmpty())name="Prangon member";
  name=name.replaceAll("[\\p{Cc}\\p{Cf}]","").trim();if(name.isEmpty())name="Prangon member";if(name.length()>80)name=name.substring(0,80);
  return new Ring(notice,recipient,sender,id,name,"video".equals(call.type),expiry);
 }
 static String tag(String call){return "call:"+SupabaseApi.uuid(call);}
 static void channels(Context c){
  if(Build.VERSION.SDK_INT>=26){NotificationManager nm=NativeMessageNotificationSurface.manager(c);if(nm!=null){NotificationChannel ch=new NotificationChannel(CHANNEL,"Incoming calls",NotificationManager.IMPORTANCE_HIGH);ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);ch.enableVibration(true);nm.createNotificationChannel(ch);}}
 }
 static PendingIntent decline(Context c,Ring r){
  Intent i=new Intent(c,NativeIncomingCallDeclineReceiver.class).setAction(DECLINE).setData(Uri.parse("prangon-notification://decline/"+r.notice)).putExtra("notice",r.notice).putExtra("recipient",r.recipient).putExtra("call",r.call).putExtra("expires",r.expiry);
  return PendingIntent.getBroadcast(c,r.notice.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE);
 }
 static Notification build(Context c,Ring r){
  channels(c);
  PendingIntent open=NativeMessageNotificationSurface.open(c,r.notice,r.recipient),reject=decline(c,r);
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CHANNEL):new Notification.Builder(c);
  Notification.Builder pub=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CHANNEL):new Notification.Builder(c);
  pub.setSmallIcon(NativeMessageNotificationSurface.icon(c)).setContentTitle("Prangon").setContentText("Incoming call").setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_CALL).setContentIntent(open).setAutoCancel(true);
  b.setSmallIcon(NativeMessageNotificationSurface.icon(c)).setColor(0xffed3e53).setContentTitle(r.name).setContentText(r.video?"Incoming video call":"Incoming voice call").setContentIntent(open).setCategory(Notification.CATEGORY_CALL).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(pub.build()).setOnlyAlertOnce(true).setAutoCancel(true);
  if(Build.VERSION.SDK_INT>=26)b.setTimeoutAfter(Math.max(1,r.expiry-System.currentTimeMillis()));
  else b.setPriority(Notification.PRIORITY_MAX).setDefaults(Notification.DEFAULT_ALL);
  // Answer only opens authenticated invite UI; never accepts SDP or starts media.
  // No full-screen intent or background microphone/camera access.
  if(Build.VERSION.SDK_INT>=31)Api31.incoming(b,r.name,reject,open,r.video);
  else {b.addAction(new Notification.Action.Builder(NativeMessageNotificationSurface.icon(c),"Decline",reject).build());b.addAction(new Notification.Action.Builder(NativeMessageNotificationSurface.icon(c),"Open call",open).build());}
  return b.build();
 }
 private static final class Api31 {
  static void incoming(Notification.Builder b,String name,PendingIntent decline,PendingIntent open,boolean video){
   Person person=new Person.Builder().setName(name).setImportant(true).build();
   b.setStyle(Notification.CallStyle.forIncomingCall(person,decline,open).setIsVideo(video));
  }
 }
}
