package app.prangon.android;
import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.net.*;
import java.util.*;

public class NativeChatTest {
 static final String ME="11111111-1111-4111-8111-111111111111",OTHER="22222222-2222-4222-8222-222222222222",BLOCKED="33333333-3333-4333-8333-333333333333",NEW="44444444-4444-4444-8444-444444444444",GROUP="bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",BLOCK_CONV="cccccccc-cccc-4ccc-8ccc-cccccccccccc",DIRECT="aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",NEW_CONV="dddddddd-dddd-4ddd-8ddd-dddddddddddd",ID1="55555555-5555-4555-8555-555555555555",ID2="66666666-6666-4666-8666-666666666666",DATE="2026-12-31T10:00:00.000Z";
 static JSONObject j(Object... x)throws Exception{return SupabaseApi.json(x);}
 static void verify(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static class Store implements SupabaseApi.Store{String data;public String load(){return data;}public void save(String s){data=s;}public void clear(){data=null;}}
 static class Fake implements SupabaseApi.Transport {
    final List<JSONObject> rows=new ArrayList<>(),parts=new ArrayList<>();final List<String> inserts=new ArrayList<>();int patches=0,rpcs=0;boolean timeoutAfter=false,failBefore=false,restricted=false;
    Fake(String wire)throws Exception{
      for(String id:Arrays.asList(DIRECT,GROUP,BLOCK_CONV))parts.add(j("conversation_id",id,"user_id",ME));
      parts.add(j("conversation_id",DIRECT,"user_id",OTHER));parts.add(j("conversation_id",GROUP,"user_id",OTHER));parts.add(j("conversation_id",GROUP,"user_id",NEW));parts.add(j("conversation_id",BLOCK_CONV,"user_id",BLOCKED));
      rows.add(j("id",ID1,"conversation_id",DIRECT,"sender_id",OTHER,"created_at",DATE,"content",wire,"is_read",false,"is_deleted",false,"message_type","text"));
      rows.add(j("id",ID2,"conversation_id",DIRECT,"sender_id",OTHER,"created_at","2026-12-31T09:59:00Z","content","authorized legacy","is_read",false,"is_deleted",false,"message_type","text"));
    }
    static Map<String,String> params(URI u)throws Exception{Map<String,String> m=new HashMap<>();if(u.getRawQuery()!=null)for(String pair:u.getRawQuery().split("&")){String[] p=pair.split("=",2);m.put(URLDecoder.decode(p[0],"UTF-8"),URLDecoder.decode(p.length==2?p[1]:"","UTF-8"));}return m;}
    static boolean eq(String filter,String value){return filter==null||filter.equals("eq."+value)||filter.startsWith("in.(")&&Arrays.asList(filter.substring(4,filter.length()-1).split(",")).contains(value);}
    static SupabaseApi.Reply result(Object obj){return new SupabaseApi.Reply(200,obj.toString());}
    public SupabaseApi.Reply execute(String method,String url,Map<String,String> headers,byte[] body)throws Exception{
      verify(headers.get("Authorization").equals("Bearer mock-user-token"),"must use own user JWT");
      URI u=URI.create(url);Map<String,String> p=params(u);String path=u.getPath(),table=path.substring(path.lastIndexOf('/')+1);JSONArray out=new JSONArray();
      if(method.equals("GET")){
        if(table.equals("blocked_users"))out.put(j("blocked_user_id",BLOCKED));
        else if(table.equals("friendships")){for(String id:Arrays.asList(OTHER,NEW,BLOCKED))if(eq(p.get("friend_id"),id))out.put(j("friend_id",id));}
        else if(table.equals("conversation_participants")){for(JSONObject row:parts)if(eq(p.get("conversation_id"),row.getString("conversation_id"))&&eq(p.get("user_id"),row.getString("user_id")))out.put(row);}
        else if(table.equals("profiles")){for(String id:Arrays.asList(ME,OTHER,NEW,BLOCKED))if(eq(p.get("id"),id))out.put(j("id",id,"display_name","Fixture "+id.substring(0,1),"username","u"+id.substring(0,1),"is_verified",false,"is_suspended",false,"messaging_disabled",restricted));}
        else if(table.equals("conversations")){for(String id:Arrays.asList(DIRECT,GROUP,BLOCK_CONV,NEW_CONV))if(eq(p.get("id"),id))out.put(j("id",id,"updated_at",DATE));}
        else if(table.equals("messages")){for(JSONObject row:rows)if(eq(p.get("id"),row.getString("id"))&&eq(p.get("conversation_id"),row.getString("conversation_id"))&&eq(p.get("sender_id"),row.getString("sender_id")))out.put(row);}
        else throw new AssertionError("Unexpected GET "+table);
        return result(out);
      }
      if(method.equals("POST")&&table.equals("get_or_create_direct_conversation")){
        JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));verify(req.getString("p_other_user").equals(NEW),"new chat only explicit followed friend");rpcs++;parts.add(j("conversation_id",NEW_CONV,"user_id",ME));parts.add(j("conversation_id",NEW_CONV,"user_id",NEW));return new SupabaseApi.Reply(200,"\""+NEW_CONV+"\"");
      }
      if(method.equals("POST")&&table.equals("messages")){
        JSONObject request=new JSONObject(new String(body,StandardCharsets.UTF_8));
        verify(request.getString("sender_id").equals(ME),"sender must match current user");verify(request.getString("content").startsWith("enc:v1:"),"never send plaintext");
        verify(!request.getString("content").contains("native plaintext"),"cipher not plaintext");
        inserts.add(request.getString("id"));
        if(failBefore){failBefore=false;return new SupabaseApi.Reply(503,"{}");}
        for(JSONObject row:rows)if(row.getString("id").equals(request.getString("id")))return new SupabaseApi.Reply(409,"{}");
        request.put("created_at",DATE);request.put("is_read",false);request.put("is_deleted",false);rows.add(0,request);
        if(timeoutAfter){timeoutAfter=false;throw new java.io.IOException("simulated timeout after server commit");}
        return result(new JSONArray().put(request));
      }
      if(method.equals("PATCH")){patches++;if(table.equals("messages")){verify(p.get("sender_id").equals("neq."+ME),"read marks exclude own message");verify(p.get("conversation_id").equals("eq."+DIRECT),"read marks scoped conversation");verify(p.get("is_read").equals("eq.false"),"only unread marks");}return new SupabaseApi.Reply(204,"");}
      throw new AssertionError("Unexpected API method");
    }
 }
 public static void main(String[] args)throws Exception{
    JSONObject vec=new JSONObject(new String(Files.readAllBytes(Paths.get(args[0])),StandardCharsets.UTF_8));ChatCrypto crypto=new ChatCrypto();
    String plain=vec.getString("plain"),web=vec.getString("wire");verify(crypto.decrypt(DIRECT,web).equals(plain),"WebCrypto -> Java Bengali/emoji");
    String nativeWire=crypto.encrypt(DIRECT,"বাংলা native 💬");verify(!nativeWire.equals(crypto.encrypt(DIRECT,"বাংলা native 💬")),"random IV");verify(crypto.decrypt(DIRECT,nativeWire).equals("বাংলা native 💬"),"native round trip");
    try{crypto.decrypt(GROUP,web);throw new AssertionError("wrong conversation decrypted");}catch(java.security.GeneralSecurityException expected){}
    try{crypto.decrypt(DIRECT,web.substring(0,web.length()-8)+"AAAAAAAA");throw new AssertionError("tampered ciphertext decrypted");}catch(java.security.GeneralSecurityException expected){}
    try{crypto.decrypt(DIRECT,"legacy");throw new AssertionError("plaintext accepted by decrypt");}catch(java.security.GeneralSecurityException expected){}
    Files.write(Paths.get(args[1]),j("cid",DIRECT,"wire",nativeWire,"plain","বাংলা native 💬").toString().getBytes(StandardCharsets.UTF_8));
    Store store=new Store();store.data=j("access_token","mock-user-token","refresh_token","mock-refresh","expires_at",System.currentTimeMillis()/1000+10000L,"user",j("id",ME)).toString();
    Fake transport=new Fake(web);SupabaseApi api=new SupabaseApi(store,transport);NativeChatApi chat=new NativeChatApi(api);
    chat.validateAccount();List<NativeChatApi.Conversation> conversations=chat.conversations();verify(conversations.size()==1&&conversations.get(0).id.equals(DIRECT),"list only actor's direct unblocked conversation");verify(conversations.get(0).last.text.equals(plain)&&conversations.get(0).unread,"decrypted preview and new marker");
    List<NativeChatApi.Person> contacts=chat.contacts();verify(contacts.size()==2,"block excluded from contacts");verify(chat.openFriend(OTHER).id.equals(DIRECT)&&transport.rpcs==0,"existing direct thread no create RPC");verify(chat.openFriend(NEW).id.equals(NEW_CONV)&&transport.rpcs==1,"explicit followed contact RPC");
    try{chat.openFriend(BLOCKED);throw new AssertionError("blocked opened");}catch(SupabaseApi.ApiError expected){}
    NativeChatApi.ThreadPage page=chat.thread(DIRECT,null);verify(page.rows.size()==2&&page.rows.get(0).legacy&&page.rows.get(0).text.equals("authorized legacy")&&!page.rows.get(1).legacy,"legacy explicit classification");chat.markRead(DIRECT,page.rows);
    NativeChatApi.Pending first=chat.prepare(DIRECT,"native plaintext one");transport.timeoutAfter=true;NativeChatApi.Message saved=chat.send(first,OTHER);verify(saved.id.equals(first.id)&&saved.text.equals(first.plain)&&transport.inserts.size()==1,"after-commit timeout confirmed exactly once");
    NativeChatApi.Pending next=chat.prepare(DIRECT,"native plaintext two");transport.failBefore=true;try{chat.send(next,OTHER);throw new AssertionError("false success");}catch(SupabaseApi.ApiError expected){}verify(chat.send(next,OTHER).id.equals(next.id),"retry confirmed");verify(transport.inserts.get(1).equals(transport.inserts.get(2)),"retry uses same UUID");
    transport.restricted=true;try{chat.send(chat.prepare(DIRECT,"native plaintext blocked"),OTHER);throw new AssertionError("restricted send worked");}catch(SupabaseApi.ApiError expected){}verify(transport.inserts.size()==3,"restriction stops insert");
    api.clear();try{chat.thread(DIRECT,null);throw new AssertionError("cleared session read");}catch(SupabaseApi.ApiError expected){}
    crypto.clear();chat.clear();System.out.println("PASS WebCrypto compatibility, Unicode, random IV, wrong-key and tamper rejection; mocked RLS-scoped direct list/contacts/RPC/history/read, encrypted writes, timeout confirmation/idempotent retry/restrictions/session");
 }
}
