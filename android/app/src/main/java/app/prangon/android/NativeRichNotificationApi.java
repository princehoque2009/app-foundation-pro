package app.prangon.android;
import org.json.*;
import java.nio.charset.StandardCharsets;
/** Authorized exact message context. Contents are never included in FCM
 * payloads; decrypt only with the recipient's live app session. */
final class NativeRichNotificationApi {
 static final class Preview {
  final String notificationId,messageId,conversationId,senderId,recipientId,title,text;
  final boolean group,read;
  Preview(String n,String m,String c,String sender,String recipient,String title,String text,boolean group,boolean read){
   notificationId=n;messageId=m;conversationId=c;senderId=sender;recipientId=recipient;this.title=title;this.text=text;this.group=group;this.read=read;
  }
 }
 private final SupabaseApi api;private final boolean configured,groupsConfigured;
 NativeRichNotificationApi(SupabaseApi api){this(api,NativeFeatures.RICH_CHAT_NOTIFICATIONS_READY);}
 NativeRichNotificationApi(SupabaseApi api,boolean configured){this(api,configured,NativeFeatures.PRIVATE_CHAT_MIGRATION_READY);}
 NativeRichNotificationApi(SupabaseApi api,boolean configured,boolean groupsConfigured){this.api=api;this.configured=configured;this.groupsConfigured=groupsConfigured;}
 private String actor()throws Exception{if(!configured||!api.signedIn()||api.recoverySession())throw new SupabaseApi.ApiError(403,"Message notification unavailable");return SupabaseApi.uuid(api.userId());}
 private Object rpc(String name,JSONObject data)throws Exception{return api.auth("POST","/rest/v1/rpc/"+name,data.toString().getBytes(StandardCharsets.UTF_8),"application/json",null);}
 Preview preview(String notice)throws Exception{
  String user=actor();notice=SupabaseApi.uuid(notice);
  Object o=rpc("get_native_chat_notification_context",SupabaseApi.json("p_notification_id",notice));
  if(!(o instanceof JSONObject))return null;
  JSONObject row=(JSONObject)o;
  String n=SupabaseApi.uuid(row.optString("notification_id")),m=SupabaseApi.uuid(row.optString("message_id")),c=SupabaseApi.uuid(row.optString("conversation_id")),sender=SupabaseApi.uuid(row.optString("sender_id")),recipient=SupabaseApi.uuid(row.optString("recipient_id"));
  if(!notice.equals(n)||!user.equals(recipient)||!user.equals(api.userId())||sender.equals(user))return null;
  boolean group=row.optBoolean("is_group");if(group&&!groupsConfigured)return null;
  String wire=row.isNull("content")?"":row.optString("content",""),text="",kind=row.isNull("media_type")?"":row.optString("media_type","");
  if(ChatCrypto.encrypted(wire)){ChatCrypto crypto=new ChatCrypto();try{text=crypto.decrypt(c,wire);}catch(Exception e){return null;}finally{crypto.clear();}}
  else if(wire.startsWith("enc:"))return null; // never expose ciphertext
  else if(!wire.isEmpty())text=wire; // authorized legacy message
  else if(!kind.isEmpty())text="Attachment · "+kind;else return null;
  if(text.length()>5000)text=text.substring(0,5000);
  String title=row.optString("sender_name","Prangon member");if(title.isEmpty()||"null".equals(title))title="Prangon member";
  if(group){String groupName=row.optString("group_name","Group chat");if(!groupName.isEmpty()&&!"null".equals(groupName))title=groupName+" · "+title;}
  if(title.length()>160)title=title.substring(0,160);
  return new Preview(n,m,c,sender,recipient,title,text,group,row.optBoolean("read"));
 }
 boolean like(String notice)throws Exception{
  String user=actor();Preview p=preview(notice);if(p==null||!user.equals(p.recipientId))throw new SupabaseApi.ApiError(403,"Message unavailable");
  Object result=rpc("like_native_chat_notification",SupabaseApi.json("p_notification_id",p.notificationId));
  if(!user.equals(api.userId())||!Boolean.TRUE.equals(result))throw new SupabaseApi.ApiError(500,"Reaction not confirmed");return true;
 }
 String reply(String notice,String text)throws Exception{
  String user=actor();Preview p=preview(notice);if(p==null||!user.equals(p.recipientId))throw new SupabaseApi.ApiError(403,"Message unavailable");
  text=text==null?"":text.trim();if(text.isEmpty()||text.length()>5000)throw new IllegalArgumentException("Enter a message of 1–5000 characters");
  ChatCrypto crypto=new ChatCrypto();String cipher;try{cipher=crypto.encrypt(p.conversationId,text);}finally{crypto.clear();}
  if(!ChatCrypto.encrypted(cipher))throw new IllegalStateException("Encryption failed");
  Object result=rpc("reply_native_chat_notification",SupabaseApi.json("p_notification_id",p.notificationId,"p_cipher",cipher));
  if(!user.equals(api.userId())||!(result instanceof String))throw new SupabaseApi.ApiError(500,"Reply not confirmed");
  return SupabaseApi.uuid((String)result);
 }
}
