package app.prangon.android;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/** Participant-scoped Supabase text protocol, using the existing user JWT/RLS.
 * Does not access credentials, raw push subscriptions, storage attachments, or
 * service-role APIs. Never logs private message data. */
final class NativeChatApi {
    static final int PAGE_SIZE=50, LIST_LIMIT=200;
    static final String MESSAGE_SELECT="id,conversation_id,sender_id,content,media_type,created_at,is_read,is_deleted,message_type,call_type,call_status";
    static final class Person {
        final String id,name,username,avatar;final boolean verified;
        Person(JSONObject row){id=SupabaseApi.uuid(row.optString("id"));username=str(row,"username");String display=str(row,"display_name");name=display.isEmpty()?(username.isEmpty()?"Prangon member":username):display;avatar=str(row,"avatar_url");verified=row.optBoolean("is_verified");}
    }
    static final class Conversation {
        final Person person;final String id,updated;final Message last;final boolean unread;
        Conversation(Person p,String id,String updated,Message last,boolean unread){person=p;this.id=id;this.updated=updated;this.last=last;this.unread=unread;}
    }
    static final class Message {
        final String id,conversation,sender,created,text;final boolean read,legacy,deleted,undecryptable,attachment,call;
        Message(JSONObject row,ChatCrypto crypto){
            id=SupabaseApi.uuid(row.optString("id"));conversation=SupabaseApi.uuid(row.optString("conversation_id"));sender=SupabaseApi.uuid(row.optString("sender_id"));created=str(row,"created_at");read=row.optBoolean("is_read");deleted=row.optBoolean("is_deleted");
            attachment=!str(row,"media_type").isEmpty();call="call".equals(str(row,"message_type"));String wire=str(row,"content");
            String visible="";boolean old=false,bad=false;
            if(deleted)visible="Message removed";
            else if(call)visible="Call record · "+(str(row,"call_type").isEmpty()?"call":str(row,"call_type"))+" "+str(row,"call_status");
            else if(!wire.isEmpty()){
                if(ChatCrypto.encrypted(wire)){try{visible=crypto.decrypt(conversation,wire);}catch(Exception e){visible="Encrypted message unavailable";bad=true;}}
                else if(wire.startsWith("enc:")){visible="Unsupported encrypted message";bad=true;}
                else{visible=wire;old=true;}
            }else if(attachment)visible="Attachment · "+str(row,"media_type")+" (not supported here)";
            else visible="Message unavailable";
            text=visible;legacy=old;undecryptable=bad;
        }
    }
    static final class Pending {
        final String id,conversation,sender,cipher,plain;
        Pending(String id,String conversation,String sender,String cipher,String plain){this.id=id;this.conversation=conversation;this.sender=sender;this.cipher=cipher;this.plain=plain;}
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
    private Conversation conversation(String conv,String friend)throws Exception{
        Person p=people(Collections.singleton(friend)).get(friend);if(p==null)throw new SupabaseApi.ApiError(404,"Member unavailable");return new Conversation(p,conv,"",null,false);
    }
    boolean isDirect(String conv,String friend)throws Exception{
        JSONArray rows=list("conversation_participants","select","user_id","conversation_id","eq."+SupabaseApi.uuid(conv),"limit","3");
        Set<String> set=new HashSet<>();for(int i=0;i<rows.length();i++)set.add(SupabaseApi.uuid(rows.getJSONObject(i).getString("user_id")));
        return rows.length()==2&&set.contains(actor)&&set.contains(SupabaseApi.uuid(friend));
    }
    ThreadPage thread(String conversation,Message before)throws Exception{
        List<String> args=new ArrayList<>(Arrays.asList("select",MESSAGE_SELECT,"conversation_id","eq."+SupabaseApi.uuid(conversation),"order","created_at.desc,id.desc","limit",String.valueOf(PAGE_SIZE)));
        if(before!=null){
            if(!conversation.equals(before.conversation)||!before.created.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]+)?(Z|[+-][0-9]{2}(:?[0-9]{2})?)"))throw new IllegalArgumentException("Invalid message cursor");
            args.add("or");args.add("(created_at.lt."+before.created+",and(created_at.eq."+before.created+",id.lt."+SupabaseApi.uuid(before.id)+"))");
        }
        JSONArray rows=list("messages",args.toArray(new String[0]));List<Message> messages=new ArrayList<>();
        for(int i=rows.length()-1;i>=0;i--){JSONObject row=rows.getJSONObject(i);if(!conversation.equals(row.optString("conversation_id")))throw new SecurityException("Unexpected conversation response");messages.add(new Message(row,crypto));}
        return new ThreadPage(messages,rows.length()==PAGE_SIZE);
    }
    void markRead(String conv,List<Message> visible)throws Exception{
        Set<String> ids=new LinkedHashSet<>();for(Message m:visible)if(m.conversation.equals(conv)&&!actor.equals(m.sender)&&!m.read&&!m.deleted)ids.add(m.id);
        for(List<String> part:chunks(ids,40)){session();api.patch("messages",SupabaseApi.json("is_read",true),"conversation_id","eq."+SupabaseApi.uuid(conv),"sender_id","neq."+actor,"id",in(part),"is_read","eq.false");}
    }
    Pending prepare(String conv,String plain)throws Exception{
        session();conv=SupabaseApi.uuid(conv);plain=plain==null?"":plain.trim();if(plain.isEmpty())throw new IllegalArgumentException("Write a message");if(plain.length()>5000)throw new IllegalArgumentException("Message exceeds 5,000 characters");
        String wire=crypto.encrypt(conv,plain);if(!ChatCrypto.encrypted(wire))throw new GeneralSecurityException("Encryption failed. Message not sent.");
        return new Pending(UUID.randomUUID().toString(),conv,actor,wire,plain);
    }
    Message send(Pending pending,String friend)throws Exception{
        session();if(!actor.equals(pending.sender)||!ChatCrypto.encrypted(pending.cipher)||!isDirect(pending.conversation,friend)||blocked().contains(friend))throw new SupabaseApi.ApiError(403,"Conversation unavailable");
        // Server-side restrictions are authoritative. Read the own flag to give a clear local failure.
        JSONArray own=list("profiles","select","id,is_suspended,suspended_until,messaging_disabled","id","eq."+actor,"limit","1");
        if(own.length()!=1||own.getJSONObject(0).optBoolean("messaging_disabled")||(own.getJSONObject(0).optBoolean("is_suspended")&&SupabaseApi.activeSuspension(own.getJSONObject(0))))throw new SupabaseApi.ApiError(403,"Messaging is restricted for this account");
        JSONObject row;
        try{
            row=api.insert("messages",SupabaseApi.json("id",pending.id,"conversation_id",pending.conversation,"sender_id",actor,"content",pending.cipher,"message_type","text"));
        }catch(Exception first){
            // A timeout may follow a committed INSERT. Resolve by the same id,
            // then retry with that id only; never allocate a duplicate send.
            try{
                JSONArray confirmed=list("messages","select",MESSAGE_SELECT,"id","eq."+pending.id,"conversation_id","eq."+pending.conversation,"sender_id","eq."+actor,"limit","1");
                if(confirmed.length()!=1)throw first;row=confirmed.getJSONObject(0);
            }catch(Exception verification){throw first;}
        }
        session();
        if(!pending.id.equals(row.optString("id"))||!actor.equals(row.optString("sender_id"))||!pending.conversation.equals(row.optString("conversation_id"))||!pending.cipher.equals(str(row,"content")))throw new SupabaseApi.ApiError(500,"Message confirmation failed; retry the same message");
        // Message is already saved. Refresh ordering best-effort without misreporting an unsuccessful ancillary update.
        try{api.patch("conversations",SupabaseApi.json("updated_at",utcNow()),"id","eq."+pending.conversation);}catch(Exception ignored){}
        return new Message(row,crypto);
    }
    private static String utcNow(){java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());}
}
