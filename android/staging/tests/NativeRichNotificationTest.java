package app.prangon.android;
import org.json.*;
import java.util.*;
public final class NativeRichNotificationTest {
 static final String U="11111111-1111-4111-8111-111111111111",S="22222222-2222-4222-8222-222222222222",C="33333333-3333-4333-8333-333333333333",N="44444444-4444-4444-8444-444444444444",M="55555555-5555-4555-8555-555555555555",R="66666666-6666-4666-8666-666666666666";
 static class Store implements SupabaseApi.Store{String x;public String load(){return x;}public void save(String s){x=s;}public void clear(){x=null;}}
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args)throws Exception{
  ChatCrypto crypto=new ChatCrypto();String wire=crypto.encrypt(C,"বাংলা message exact 💬");String[] mode={"normal"};int[] count={0,0};
  Store store=new Store();store.x=SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_at",System.currentTimeMillis()/1000+10000,"user",SupabaseApi.json("id",U)).toString();
  SupabaseApi api=new SupabaseApi(store,(method,url,headers,body)->{
    check(headers.get("Authorization").equals("Bearer fixture-token"),"recipient JWT");
    JSONObject payload=new JSONObject(new String(body,"UTF-8"));check(payload.getString("p_notification_id").equals(N),"exact notice ID only");
    if(url.endsWith("/get_native_chat_notification_context")){
      if(mode[0].equals("missing"))return new SupabaseApi.Reply(200,"null");
      return new SupabaseApi.Reply(200,SupabaseApi.json("notification_id",N,"message_id",M,"conversation_id",C,"sender_id",S,"recipient_id",mode[0].equals("wrong")?S:U,"sender_name","Fixture sender","content",mode[0].equals("tamper")?"enc:v1:AAAA":wire,"is_group",mode[0].equals("group"),"group_name","Fixture group","read",false).toString());
    }
    if(url.endsWith("/like_native_chat_notification")){check(payload.length()==1,"Like only authorized notice ID");count[0]++;return new SupabaseApi.Reply(200,"true");}
    if(url.endsWith("/reply_native_chat_notification")){check(payload.length()==2&&!payload.toString().contains("Private reply"),"reply ciphertext only");check(crypto.decrypt(C,payload.getString("p_cipher")).equals("Private reply"),"exact encrypted reply");count[1]++;return new SupabaseApi.Reply(200,"\""+R+"\"");}
    throw new AssertionError("Unexpected API call");
  });
  NativeRichNotificationApi rich=new NativeRichNotificationApi(api,true,true);
  NativeRichNotificationApi.Preview p=rich.preview(N);
  check(p.text.equals("বাংলা message exact 💬")&&p.title.equals("Fixture sender")&&!p.group,"exact locally decrypted preview");
  check(rich.like(N)&&rich.reply(N,"Private reply").equals(R),"idempotent RPC contract");
  check(count[0]==1&&count[1]==1,"own actions executed once");
  mode[0]="wrong";check(rich.preview(N)==null,"wrong recipient rejected");
  try{rich.like(N);throw new AssertionError("wrong recipient action");}catch(SupabaseApi.ApiError expected){}
  mode[0]="tamper";check(rich.preview(N)==null,"tampered ciphertext generic fallback");
  mode[0]="missing";check(rich.preview(N)==null,"missing mapping generic fallback");
  mode[0]="group";p=rich.preview(N);check(p.group&&p.title.startsWith("Fixture group"),"authorized group preview");
  try{new NativeRichNotificationApi(api).preview(N);throw new AssertionError("unconfigured feature active");}catch(SupabaseApi.ApiError expected){}
  api.clear();try{rich.reply(N,"Private reply");throw new AssertionError("signed-out action");}catch(SupabaseApi.ApiError expected){}
  System.out.println("PASS authorized exact local decrypt (Unicode), recipient binding, wrong/tampered/missing generic fallback, direct/group synthetic capability, Like/Reply RPC, no plaintext wire, config/session gates. No network.");
 }
}
