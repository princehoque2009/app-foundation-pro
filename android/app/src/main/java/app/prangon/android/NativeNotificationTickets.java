package app.prangon.android;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.*;
/** Device-local one-use action tickets. Never save message text or reply text. */
final class NativeNotificationTickets {
 static final String LIKE="like",REPLY="reply";
 static final class Ticket{final String nonce;final boolean like,reply;Ticket(String n,boolean l,boolean r){nonce=n;like=l;reply=r;}}
 private static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences("native-message-actions-v1",Context.MODE_PRIVATE);}
 static synchronized Ticket issue(Context c,String notice,String recipient){
  SupabaseApi.uuid(notice);SupabaseApi.uuid(recipient);SharedPreferences p=prefs(c);long now=System.currentTimeMillis();
  JSONObject row=null;try{String raw=p.getString(notice,null);if(raw!=null)row=new JSONObject(raw);}catch(Exception ignored){}
  // Repeated provider delivery reuses existing nonce and spent bits.
  if(row!=null&&recipient.equals(row.optString("recipient"))&&row.optLong("expires")>now)return new Ticket(row.optString("nonce"),!row.optBoolean("like"),!row.optBoolean("reply"));
  SharedPreferences.Editor edit=p.edit();List<String> surviving=new ArrayList<>();
  for(Map.Entry<String,?> e:p.getAll().entrySet()){try{JSONObject value=new JSONObject(String.valueOf(e.getValue()));if(value.optLong("expires")<=now)edit.remove(e.getKey());else surviving.add(e.getKey());}catch(Exception ignored){edit.remove(e.getKey());}}
  while(surviving.size()>=100)edit.remove(surviving.remove(0));
  String nonce=UUID.randomUUID().toString();try{row=SupabaseApi.json("recipient",recipient,"nonce",nonce,"expires",now+3600_000L,"like",false,"reply",false);edit.putString(notice,row.toString());if(!edit.commit())return null;}catch(Exception e){return null;}
  return new Ticket(nonce,true,true);
 }
 static synchronized boolean consume(Context c,String notice,String recipient,String nonce,String action){
  if(!LIKE.equals(action)&&!REPLY.equals(action))return false;
  try{SupabaseApi.uuid(notice);SupabaseApi.uuid(recipient);SupabaseApi.uuid(nonce);SharedPreferences p=prefs(c);String raw=p.getString(notice,null);if(raw==null)return false;JSONObject row=new JSONObject(raw);
   if(row.optLong("expires")<=System.currentTimeMillis()||!recipient.equals(row.optString("recipient"))||!nonce.equals(row.optString("nonce"))||row.optBoolean(action))return false;
   row.put(action,true);return p.edit().putString(notice,row.toString()).commit();
  }catch(Exception e){return false;}
 }
 static synchronized void clear(Context c){prefs(c).edit().clear().commit();}
}
