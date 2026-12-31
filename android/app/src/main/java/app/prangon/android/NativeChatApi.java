package app.prangon.android;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.net.*;
import java.io.*;

/** Participant-scoped Supabase text protocol, using the existing user JWT/RLS.
 * Does not access credentials, raw push subscriptions, storage attachments, or
 * service-role APIs. Never logs private message data. */
final class NativeChatApi {
    static final int PAGE_SIZE=50, LIST_LIMIT=200;
    static final String MESSAGE_SELECT="id,conversation_id,sender_id,content,media_url,media_type,created_at,is_read,is_deleted,message_type,call_type,call_status,reply_to_id";
    static final String GROUP_SELECT="id,group_id,sender_id,content,media_url,media_type,created_at,is_deleted,message_type,reply_to_id";
    static final int MAX_ATTACHMENT=20*1024*1024;
    static final class Person {
        final String id,name,username,avatar;final boolean verified;
        Person(JSONObject row){id=SupabaseApi.uuid(row.optString("id"));username=str(row,"username");String display=str(row,"display_name");name=display.isEmpty()?(username.isEmpty()?"Prangon member":username):display;avatar=str(row,"avatar_url");verified=row.optBoolean("is_verified");}
    }
    static final class Conversation {
        final Person person;final String id,updated;final Message last;final boolean unread,group;final String title;
        Conversation(Person p,String id,String updated,Message last,boolean unread){person=p;this.id=id;this.updated=updated;this.last=last;this.unread=unread;group=false;title=p.name;}
        Conversation(String id,String title,String updated){this.id=id;this.title=title;this.updated=updated;person=null;last=null;unread=false;group=true;}
    }
    static final class Member {final Person person;final String role;Member(Person p,String r){person=p;role=r;}}
    static final class MsgReaction{final String sender,emoji;MsgReaction(String sender,String emoji){this.sender=sender;this.emoji=emoji;}}
    static final class Message {
        final String id,conversation,sender,created,text,mediaUrl,mediaType,replyId;final boolean read,legacy,deleted,undecryptable,attachment,call,group;
        Message(JSONObject row,ChatCrypto crypto){
            id=SupabaseApi.uuid(row.optString("id"));group=row.has("group_id");conversation=SupabaseApi.uuid(row.optString(group?"group_id":"conversation_id"));sender=SupabaseApi.uuid(row.optString("sender_id"));created=str(row,"created_at");read=row.optBoolean("is_read");deleted=row.optBoolean("is_deleted");
            mediaUrl=str(row,"media_url");mediaType=str(row,"media_type");replyId=str(row,"reply_to_id");attachment=!mediaType.isEmpty()&&!mediaUrl.isEmpty();call=str(row,"message_type").startsWith("call");String wire=str(row,"content");
            String visible="";boolean old=false,bad=false;
            if(deleted)visible="Message removed";
            else if(call)visible="Call record · "+(str(row,"call_type").isEmpty()?"call":str(row,"call_type"))+" "+str(row,"call_status");
            else if(!wire.isEmpty()){
                if(ChatCrypto.encrypted(wire)){try{visible=crypto.decrypt(conversation,wire);}catch(Exception e){visible="Encrypted message unavailable";bad=true;}}
                else if(wire.startsWith("enc:")){visible="Unsupported encrypted message";bad=true;}
                else{visible=wire;old=true;}
            }else if(attachment)visible="Attachment · "+mediaType;
            else visible="Message unavailable";
            text=visible;legacy=old;undecryptable=bad;
        }
    }
    static final class Pending {
        final String id,conversation,sender,cipher,plain,replyId;final boolean group;final Attachment attachment;
        Pending(String id,String conversation,String sender,String cipher,String plain,String replyId,boolean group,Attachment attachment){this.id=id;this.conversation=conversation;this.sender=sender;this.cipher=cipher;this.plain=plain;this.replyId=replyId;this.group=group;this.attachment=attachment;}
        String path(){return (group?"group":"direct")+"/"+conversation+"/"+sender+"/"+id+"/"+attachment.filename;}
    }
    static final class Attachment{
        final byte[] bytes;final String filename,mime,type;
        Attachment(byte[] bytes,String name,String mime){
            if(bytes==null||bytes.length==0||bytes.length>MAX_ATTACHMENT)throw new IllegalArgumentException("Choose a file up to 20 MB");
            this.bytes=bytes;String safe=name==null?"attachment":name.replaceAll("[^A-Za-z0-9._-]","_").replaceFirst("^[^A-Za-z0-9]+","");
            if(safe.isEmpty())safe="attachment";if(safe.length()>120)safe=safe.substring(0,120);
            this.filename=safe;this.mime=mime==null?"application/octet-stream":mime;
            if(this.mime.matches("image/(jpeg|png|webp|gif)"))type="image";
            else if(this.mime.matches("video/(mp4|webm|quicktime)"))type="video";
            else if(this.mime.matches("audio/(mp4|mpeg|aac|ogg|webm|wav|x-m4a|3gpp)"))type="audio";
            else type="file";
        }

    }
    static final class ThreadPage {final List<Message> rows;final boolean older;ThreadPage(List<Message> rows,boolean older){this.rows=rows;this.older=older;}}
    private final SupabaseApi api;private final String actor;private final ChatCrypto crypto=new ChatCrypto();
    NativeChatApi(SupabaseApi api){this.api=api;actor=SupabaseApi.uuid(api.userId());}
    String actor(){return actor;}
    void clear(){crypto.clear();}
    private void session()throws Exception{if(!api.signedIn()||!actor.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Please sign in again");}
    void validateAccount()throws Exception{session();api.validateActiveAccount();session();}
    private static String str(JSONObject row,String key){return row.isNull(key)?"":row.optString(key,"");}
    private static String in(Collection<String> ids){StringBuilder b=new StringBuilder("in.(");for(String id:ids){if(b.length()>4)b.append(',');b.append(SupabaseApi.uuid(id));}return b.append(')').toString();}
    private static List<List<String>> chunks(Collection<String> ids,int size){
        List<List<String>> chunks=new ArrayList<>();List<String> part=new ArrayList<>();
        for(String id:ids){part.add(SupabaseApi.uuid(id));if(part.size()==size){chunks.add(part);part=new ArrayList<>();}}if(!part.isEmpty())chunks.add(part);return chunks;
    }
    private JSONArray list(String table,String... args)throws Exception{session();JSONArray rows=api.list(table,args);session();return rows;}
    private Set<String> blocked()throws Exception{
        Set<String> ids=new HashSet<>();JSONArray rows=list("blocked_users","select","blocked_user_id","user_id","eq."+actor,"limit","1000");
        for(int i=0;i<rows.length();i++)ids.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("blocked_user_id")));return ids;
    }
    private Map<String,Person> people(Collection<String> ids)throws Exception{
        Map<String,Person> result=new HashMap<>();for(List<String> part:chunks(ids,40)){
            JSONArray rows=list("profiles","select","id,username,display_name,avatar_url,is_verified","id",in(part),"limit","40");
            for(int i=0;i<rows.length();i++){Person p=new Person(rows.getJSONObject(i));result.put(p.id,p);}
        }return result;
    }
    List<Person> contacts()throws Exception{
        Set<String> blocked=blocked();Set<String> ids=new LinkedHashSet<>();
        for(int offset=0;offset<LIST_LIMIT;offset+=100){
            JSONArray rows=list("friendships","select","friend_id","user_id","eq."+actor,"order","created_at.desc","offset",String.valueOf(offset),"limit","100");
            for(int i=0;i<rows.length();i++){String id=SupabaseApi.uuid(rows.getJSONObject(i).getString("friend_id"));if(!actor.equals(id)&&!blocked.contains(id))ids.add(id);}
            if(rows.length()<100)break;
        }
        Map<String,Person> profiles=people(ids);List<Person> result=new ArrayList<>();
        for(String id:ids){Person p=profiles.get(id);if(p!=null)result.add(p);}Collections.sort(result,(a,b)->a.name.compareToIgnoreCase(b.name));return result;
    }
    List<Conversation> conversations()throws Exception{
        session();Set<String> blocked=blocked(),own=new LinkedHashSet<>();
        for(int offset=0;offset<LIST_LIMIT;offset+=100){
            JSONArray rows=list("conversation_participants","select","conversation_id","user_id","eq."+actor,"order","joined_at.desc","offset",String.valueOf(offset),"limit","100");
            for(int i=0;i<rows.length();i++)own.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("conversation_id")));if(rows.length()<100)break;
        }
        if(own.isEmpty())return Collections.emptyList();
        Map<String,Set<String>> partMap=new HashMap<>();
        for(List<String> part:chunks(own,40)){
            JSONArray rows=list("conversation_participants","select","conversation_id,user_id","conversation_id",in(part),"limit","1000");
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String id=SupabaseApi.uuid(row.getString("conversation_id")),uid=SupabaseApi.uuid(row.getString("user_id"));if(!own.contains(id))continue;Set<String> set=partMap.get(id);if(set==null){set=new HashSet<>();partMap.put(id,set);}set.add(uid);}
        }
        Map<String,String> direct=new HashMap<>();
        for(Map.Entry<String,Set<String>> item:partMap.entrySet())if(item.getValue().size()==2&&item.getValue().contains(actor)){for(String id:item.getValue())if(!actor.equals(id)&&!blocked.contains(id))direct.put(item.getKey(),id);}
        if(direct.isEmpty())return Collections.emptyList();
        Map<String,Person> people=people(new LinkedHashSet<>(direct.values()));
        Map<String,String> updates=new HashMap<>();Map<String,Message> last=new HashMap<>();Set<String> unread=new HashSet<>();
        for(List<String> batch:chunks(direct.keySet(),30)){
            JSONArray times=list("conversations","select","id,updated_at","id",in(batch),"limit","30");
            for(int i=0;i<times.length();i++){JSONObject row=times.getJSONObject(i);updates.put(row.optString("id"),str(row,"updated_at"));}
            // A bounded recent-page preview: do not report an exact unread count from a partial window.
            JSONArray recent=list("messages","select",MESSAGE_SELECT,"conversation_id",in(batch),"order","created_at.desc,id.desc","limit","250");
            for(int i=0;i<recent.length();i++){
                JSONObject row=recent.getJSONObject(i);String conv=row.optString("conversation_id");if(!direct.containsKey(conv)||row.optBoolean("is_deleted"))continue;
                if(!last.containsKey(conv))last.put(conv,new Message(row,crypto));
                if(!actor.equals(row.optString("sender_id"))&&!row.optBoolean("is_read"))unread.add(conv);
            }
        }
        List<Conversation> out=new ArrayList<>();for(Map.Entry<String,String> c:direct.entrySet()){
            Person p=people.get(c.getValue());if(p==null||!updates.containsKey(c.getKey()))continue;
            Message m=last.get(c.getKey());String updated=updates.get(c.getKey());if(m!=null&&m.created.compareTo(updated)>0)updated=m.created;
            out.add(new Conversation(p,c.getKey(),updated,m,unread.contains(c.getKey())));
        }
        Collections.sort(out,(a,b)->b.updated.compareTo(a.updated));session();return out;
    }
    /** Only open a two-participant direct thread with the actual intended friend.
     * Existing RLS-authorized threads are usable even if the follow was removed;
     * new threads require the user's own follow edge. */
    Conversation openFriend(String friend)throws Exception{
        session();friend=SupabaseApi.uuid(friend);if(actor.equals(friend)||blocked().contains(friend))throw new SupabaseApi.ApiError(403,"This conversation is not available");
        JSONArray mine=list("conversation_participants","select","conversation_id","user_id","eq."+actor,"limit","1000");
        Set<String> ids=new LinkedHashSet<>();for(int i=0;i<mine.length();i++)ids.add(SupabaseApi.uuid(mine.getJSONObject(i).getString("conversation_id")));
        for(List<String> part:chunks(ids,40)){
            JSONArray matches=list("conversation_participants","select","conversation_id","conversation_id",in(part),"user_id","eq."+friend,"limit","40");
            for(int i=0;i<matches.length();i++){String conv=matches.getJSONObject(i).getString("conversation_id");if(isDirect(conv,friend))return conversation(conv,friend);}
        }
        JSONArray follow=list("friendships","select","friend_id","user_id","eq."+actor,"friend_id","eq."+friend,"limit","1");
        if(follow.length()!=1)throw new SupabaseApi.ApiError(403,"Follow this person before starting a new conversation");
        Object value=api.auth("POST","/rest/v1/rpc/get_or_create_direct_conversation",SupabaseApi.json("p_other_user",friend).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
        session();if(!(value instanceof String))throw new SupabaseApi.ApiError(500,"Conversation could not be opened");
        String conv=SupabaseApi.uuid((String)value);
        if(!isDirect(conv,friend))throw new SupabaseApi.ApiError(403,"This is not a direct conversation");
        return conversation(conv,friend);
    }
    Conversation openConversation(String id)throws Exception{
        session();id=SupabaseApi.uuid(id);JSONArray rows=list("conversation_participants","select","user_id","conversation_id","eq."+id,"limit","3");
        if(rows.length()!=2)throw new SupabaseApi.ApiError(403,"Conversation unavailable");String friend=null;boolean own=false;
        for(int i=0;i<rows.length();i++){String person=SupabaseApi.uuid(rows.getJSONObject(i).getString("user_id"));if(actor.equals(person))own=true;else friend=person;}
        if(!own||friend==null||blocked().contains(friend)||!isDirect(id,friend))throw new SupabaseApi.ApiError(403,"Conversation unavailable");return conversation(id,friend);
    }
    private Conversation conversation(String conv,String friend)throws Exception{
        Person p=people(Collections.singleton(friend)).get(friend);if(p==null)throw new SupabaseApi.ApiError(404,"Member unavailable");return new Conversation(p,conv,"",null,false);
    }
    boolean isDirect(String conv,String friend)throws Exception{
        JSONArray rows=list("conversation_participants","select","user_id","conversation_id","eq."+SupabaseApi.uuid(conv),"limit","3");
        Set<String> set=new HashSet<>();for(int i=0;i<rows.length();i++)set.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("user_id")));
        return rows.length()==2&&set.contains(actor)&&set.contains(SupabaseApi.uuid(friend));
    }
    List<Conversation> groups()throws Exception{
        JSONArray rows=list("chat_group_members","select","group_id","user_id","eq."+actor,"limit","200");
        Set<String> ids=new LinkedHashSet<>();for(int i=0;i<rows.length();i++)ids.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("group_id")));
        List<Conversation> result=new ArrayList<>();for(List<String> part:chunks(ids,40)){
            JSONArray gs=list("chat_groups","select","id,name,updated_at","id",in(part),"limit","40");
            for(int i=0;i<gs.length();i++){JSONObject g=gs.getJSONObject(i);String id=SupabaseApi.uuid(g.getString("id"));if(ids.contains(id))result.add(new Conversation(id,str(g,"name"),str(g,"updated_at")));}
        }Collections.sort(result,(a,b)->b.updated.compareTo(a.updated));return result;
    }
    Conversation openGroup(String id)throws Exception{
        id=SupabaseApi.uuid(id);if(!isGroupMember(id))throw new SupabaseApi.ApiError(403,"Group unavailable");
        JSONArray rows=list("chat_groups","select","id,name,updated_at","id","eq."+id,"limit","1");if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"Group unavailable");JSONObject row=rows.getJSONObject(0);return new Conversation(id,str(row,"name"),str(row,"updated_at"));
    }
    boolean isGroupMember(String id)throws Exception{
        return list("chat_group_members","select","user_id","group_id","eq."+SupabaseApi.uuid(id),"user_id","eq."+actor,"limit","1").length()==1;
    }
    List<Member> members(String id)throws Exception{
        if(!isGroupMember(id))throw new SupabaseApi.ApiError(403,"Group unavailable");JSONArray rows=list("chat_group_members","select","user_id,role","group_id","eq."+SupabaseApi.uuid(id),"limit","1000");
        Set<String> ids=new LinkedHashSet<>();for(int i=0;i<rows.length();i++)ids.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("user_id")));Map<String,Person> people=people(ids);List<Member> out=new ArrayList<>();
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);Person person=people.get(row.getString("user_id"));if(person!=null)out.add(new Member(person,str(row,"role")));}return out;
    }
    Conversation createGroup(String id,String name,String description,List<String> members)throws Exception{
        session();id=SupabaseApi.uuid(id);JSONArray selected=new JSONArray();for(String uid:members)selected.put(SupabaseApi.uuid(uid));
        Object response=api.auth("POST","/rest/v1/rpc/create_chat_group",SupabaseApi.json("p_id",id,"p_name",name,"p_description",description,"p_members",selected).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
        session();if(!(response instanceof String)||!id.equals(response))throw new SupabaseApi.ApiError(500,"Group not confirmed");return openGroup(id);
    }
    ThreadPage thread(String conversation,Message before)throws Exception{return thread(conversation,false,before);}
    ThreadPage thread(String conversation,boolean group,Message before)throws Exception{
        String column=group?"group_id":"conversation_id",table=group?"chat_group_messages":"messages";
        if(group&&!isGroupMember(conversation))throw new SupabaseApi.ApiError(403,"Group is unavailable");
        List<String> args=new ArrayList<>(Arrays.asList("select",group?GROUP_SELECT:MESSAGE_SELECT,column,"eq."+SupabaseApi.uuid(conversation),"order","created_at.desc,id.desc","limit",String.valueOf(PAGE_SIZE)));
        if(before!=null){
            if(!conversation.equals(before.conversation)||before.group!=group||!before.created.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]+)?(Z|[+-][0-9]{2}(:?[0-9]{2})?)"))throw new IllegalArgumentException("Invalid message cursor");
            args.add("or");args.add("(created_at.lt."+before.created+",and(created_at.eq."+before.created+",id.lt."+SupabaseApi.uuid(before.id)+"))");
        }
        JSONArray rows=list(table,args.toArray(new String[0]));List<Message> messages=new ArrayList<>();
        for(int i=rows.length()-1;i>=0;i--){JSONObject row=rows.getJSONObject(i);if(!conversation.equals(row.optString(column)))throw new SecurityException("Unexpected conversation response");messages.add(new Message(row,crypto));}
        return new ThreadPage(messages,rows.length()==PAGE_SIZE);
    }
    void markRead(String conv,List<Message> visible)throws Exception{
        Set<String> ids=new LinkedHashSet<>();for(Message m:visible)if(!m.group&&m.conversation.equals(conv)&&!actor.equals(m.sender)&&!m.read&&!m.deleted)ids.add(m.id);
        for(List<String> part:chunks(ids,40)){session();api.patch("messages",SupabaseApi.json("is_read",true),"conversation_id","eq."+SupabaseApi.uuid(conv),"sender_id","neq."+actor,"id",in(part),"is_read","eq.false");}
    }
    Map<String,List<MsgReaction>> reactions(List<Message> visible,boolean group)throws Exception{
        Map<String,List<MsgReaction>> result=new HashMap<>();Set<String> ids=new LinkedHashSet<>();for(Message m:visible)if(!m.deleted&&m.group==group)ids.add(m.id);
        for(List<String> part:chunks(ids,40)){JSONArray rows=list(group?"chat_group_message_reactions":"message_reactions","select","message_id,user_id,reaction","message_id",in(part),"limit","1000");for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);String id=r.getString("message_id");if(!ids.contains(id))continue;List<MsgReaction> items=result.get(id);if(items==null){items=new ArrayList<>();result.put(id,items);}items.add(new MsgReaction(r.getString("user_id"),r.getString("reaction")));}}
        return result;
    }
    void react(Message m,String emoji)throws Exception{
        session();if(m.deleted||!Arrays.asList("❤️","😂","😮","😢","👍","🔥").contains(emoji))throw new IllegalArgumentException("Reaction unavailable");
        api.auth("POST","/rest/v1/rpc/toggle_chat_reaction",SupabaseApi.json("p_message",m.id,"p_group",m.group,"p_reaction",emoji).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);session();
    }
    Pending prepare(String conv,String plain)throws Exception{return prepare(conv,false,plain,null,null);}
    Pending prepare(String conv,boolean group,String plain,String replyId,Attachment attachment)throws Exception{
        session();conv=SupabaseApi.uuid(conv);plain=plain==null?"":plain.trim();if(plain.isEmpty()&&attachment==null)throw new IllegalArgumentException("Write a message");if(plain.length()>5000)throw new IllegalArgumentException("Message exceeds 5,000 characters");
        String wire=plain.isEmpty()?null:crypto.encrypt(conv,plain);if(wire!=null&&!ChatCrypto.encrypted(wire))throw new GeneralSecurityException("Encryption failed. Message not sent.");
        return new Pending(UUID.randomUUID().toString(),conv,actor,wire,plain,replyId==null?null:SupabaseApi.uuid(replyId),group,attachment);
    }
    private String signed(String path)throws Exception{
        session();if(!path.matches("(direct|group)/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[A-Za-z0-9][A-Za-z0-9._-]{0,119}"))throw new SecurityException("Invalid attachment path");
        Object result=api.auth("POST","/storage/v1/object/sign/chat-media/"+path,SupabaseApi.json("expiresIn",90).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
        session();if(!(result instanceof JSONObject))throw new SupabaseApi.ApiError(500,"Attachment could not be opened");
        String value=((JSONObject)result).optString("signedURL",((JSONObject)result).optString("signedUrl"));
        if(value.startsWith("/object/sign/"))value=SupabaseApi.BASE+"/storage/v1"+value;else if(value.startsWith("/storage/v1/"))value=SupabaseApi.BASE+value;
        URL url=new URL(value),base=new URL(SupabaseApi.BASE);if(!"https".equals(url.getProtocol())||!base.getHost().equals(url.getHost())||!url.getPath().startsWith("/storage/v1/object/sign/chat-media/"))throw new SecurityException("Invalid attachment URL");
        return value;
    }
    String mediaUrl(Message m)throws Exception{
        session();if(m.deleted||!m.attachment)throw new SupabaseApi.ApiError(404,"Attachment unavailable");
        if(m.group&&!isGroupMember(m.conversation))throw new SupabaseApi.ApiError(403,"Group unavailable");
        if(m.mediaUrl.startsWith("chat-media://")){
            String path=m.mediaUrl.substring("chat-media://".length()),prefix=(m.group?"group":"direct")+"/"+m.conversation+"/"+m.sender+"/"+m.id+"/";
            if(!path.startsWith(prefix))throw new SecurityException("Invalid message attachment");return signed(path);
        }
        // Legacy public links are never given the session JWT or redirected to arbitrary external hosts.
        URL value=new URL(m.mediaUrl),base=new URL(SupabaseApi.BASE);String host=value.getHost();
        if(!"https".equals(value.getProtocol())||!(host.equals(base.getHost())||host.equals("res.cloudinary.com")))throw new SupabaseApi.ApiError(403,"Legacy attachment host not supported");
        return m.mediaUrl;
    }
    byte[] download(Message m)throws Exception{
        String url=mediaUrl(m);HttpsDownloadGuard guard=new HttpsDownloadGuard();byte[] bytes=guard.fetch(url);session();return bytes;
    }
    private static final class HttpsDownloadGuard{
        byte[] fetch(String url)throws Exception{javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15_000);c.setReadTimeout(25_000);try{if(c.getResponseCode()!=200)throw new IOException("Attachment unavailable");if(c.getContentLength()>MAX_ATTACHMENT)throw new IOException("Attachment too large");try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>MAX_ATTACHMENT)throw new IOException("Attachment too large");out.write(buf,0,n);}return out.toByteArray();}}finally{c.disconnect();}}
    }
    void discard(Pending p){if(p==null||p.attachment==null)return;try{session();api.auth("DELETE","/storage/v1/object/chat-media",SupabaseApi.json("prefixes",new JSONArray().put(p.path())).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);}catch(Exception ignored){}Arrays.fill(p.attachment.bytes,(byte)0);}
    Message send(Pending pending,String friend)throws Exception{
        session();if(!actor.equals(pending.sender)||(pending.cipher!=null&&!ChatCrypto.encrypted(pending.cipher))||(pending.group?!isGroupMember(pending.conversation):!isDirect(pending.conversation,friend)||blocked().contains(friend)))throw new SupabaseApi.ApiError(403,"Conversation unavailable");
        JSONArray own=list("profiles","select","id,is_suspended,suspended_until,messaging_disabled","id","eq."+actor,"limit","1");
        if(own.length()!=1||own.getJSONObject(0).optBoolean("messaging_disabled")||(own.getJSONObject(0).optBoolean("is_suspended")&&SupabaseApi.activeSuspension(own.getJSONObject(0))))throw new SupabaseApi.ApiError(403,"Messaging is restricted for this account");
        String ref=pending.attachment==null?null:"chat-media://"+pending.path();
        String table=pending.group?"chat_group_messages":"messages",column=pending.group?"group_id":"conversation_id",select=pending.group?GROUP_SELECT:MESSAGE_SELECT;
        // Resolve a prior committed message before retrying upload (published files are immutable).
        JSONArray previous=list(table,"select",select,"id","eq."+pending.id,column,"eq."+pending.conversation,"sender_id","eq."+actor,"limit","1");
        JSONObject row=previous.length()==1?previous.getJSONObject(0):null;
        if(row==null){
            if(pending.attachment!=null){
                try{api.auth("POST","/storage/v1/object/chat-media/"+pending.path(),pending.attachment.bytes,pending.attachment.mime,null);}
                catch(Exception original){try{signed(pending.path());}catch(Exception unknown){throw original;}}
            }
            try{row=api.insert(table,SupabaseApi.json("id",pending.id,column,pending.conversation,"sender_id",actor,"content",pending.cipher,"message_type","text","reply_to_id",pending.replyId,"media_url",ref,"media_type",pending.attachment==null?null:pending.attachment.type));}
            catch(Exception first){try{JSONArray confirmed=list(table,"select",select,"id","eq."+pending.id,column,"eq."+pending.conversation,"sender_id","eq."+actor,"limit","1");if(confirmed.length()!=1)throw first;row=confirmed.getJSONObject(0);}catch(Exception verification){throw first;}}
        }
        session();
        if(!pending.id.equals(row.optString("id"))||!actor.equals(row.optString("sender_id"))||!pending.conversation.equals(row.optString(column))||!Objects.equals(pending.cipher,row.isNull("content")?null:row.optString("content"))||!Objects.equals(ref,row.isNull("media_url")?null:row.optString("media_url")))throw new SupabaseApi.ApiError(500,"Message confirmation failed; retry same message");
        if(!pending.group)try{api.patch("conversations",SupabaseApi.json("updated_at",utcNow()),"id","eq."+pending.conversation);}catch(Exception ignored){}
        if(pending.attachment!=null)Arrays.fill(pending.attachment.bytes,(byte)0);
        return new Message(row,crypto);
    }
    private static String utcNow(){java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());}
}
