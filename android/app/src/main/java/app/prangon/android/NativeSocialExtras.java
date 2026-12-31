package app.prangon.android;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Native Notes and Close Friends API module. Server RLS remains authoritative. */
final class NativeSocialExtras {
    private final SupabaseApi api;
    static final String[] AUDIENCES={"followers","everyone","close_friends"};
    static final String[] REACTIONS={"❤️","😂","🔥","👏","😮","🥹"};
    NativeSocialExtras(SupabaseApi api){this.api=api;}
    private String me(){return SupabaseApi.uuid(api.userId());}
    static String iso(long ms){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date(ms));}
    private static String ids(Collection<String> items){StringBuilder b=new StringBuilder();for(String id:items){if(b.length()>0)b.append(',');b.append(SupabaseApi.uuid(id));}return b.toString();}
    JSONArray following()throws Exception{
        return api.list("friendships","select","friend_id,profiles!friendships_friend_id_fkey(id,username,display_name,avatar_url)","user_id","eq."+me(),"limit","1000");
    }
    JSONArray closeFriends()throws Exception{
        return api.list("close_friends","select","friend_id,profiles!close_friends_friend_id_fkey(id,username,display_name,avatar_url)","owner_id","eq."+me(),"limit","1000");
    }
    void setCloseFriend(String person,boolean include)throws Exception{
        String id=SupabaseApi.uuid(person);if(id.equals(me()))throw new IllegalArgumentException("Choose another person");
        if(include){
            JSONArray eligible=api.list("friendships","select","friend_id","user_id","eq."+me(),"friend_id","eq."+id,"limit","1");
            if(eligible.length()==0)throw new IllegalArgumentException("You can only add people you follow.");
            api.insert("close_friends",SupabaseApi.json("owner_id",me(),"friend_id",id));
        }else api.delete("close_friends","owner_id","eq."+me(),"friend_id","eq."+id);
    }
    JSONArray activeNotes()throws Exception{
        Set<String> scope=new LinkedHashSet<>();scope.add(me());JSONArray following=following();
        for(int i=0;i<following.length();i++)scope.add(SupabaseApi.uuid(following.getJSONObject(i).getString("friend_id")));
        JSONArray raw=api.list("user_notes","select","id,user_id,content,emoji,music,audience,created_at,expires_at",
            "or","(user_id.in.("+ids(scope)+"),audience.eq.close_friends)","expires_at","gt."+iso(System.currentTimeMillis()),"order","created_at.desc","limit","100");
        Set<String> muted=new HashSet<>();JSONArray mutes=api.list("note_mutes","select","muted_user_id","user_id","eq."+me());
        for(int i=0;i<mutes.length();i++)muted.add(mutes.getJSONObject(i).getString("muted_user_id"));
        JSONArray visible=new JSONArray();for(int i=0;i<raw.length();i++){JSONObject note=raw.getJSONObject(i);if(!muted.contains(note.getString("user_id")))visible.put(note);}
        return visible;
    }
    JSONObject ownNote()throws Exception{
        JSONArray rows=api.list("user_notes","select","id,user_id,content,emoji,music,audience,created_at,expires_at","user_id","eq."+me(),"expires_at","gt."+iso(System.currentTimeMillis()),"limit","1");
        return rows.length()==0?null:rows.getJSONObject(0);
    }
    JSONObject saveNote(String content,String audience,String emoji,String music)throws Exception{
        api.ensureCanPost();String text=content==null?"":content.trim();if(text.isEmpty()||text.codePointCount(0,text.length())>60)throw new IllegalArgumentException("Write a note of 1–60 characters.");
        if(!Arrays.asList(AUDIENCES).contains(audience))throw new IllegalArgumentException("Choose a valid audience.");
        if(music!=null&&(music.length()>100||music.startsWith(NativeMusicMetadata.NOTE_PREFIX)&&NativeMusicMetadata.noteId(music)==null))throw new IllegalArgumentException("Invalid note music.");
        long now=System.currentTimeMillis();JSONObject row=SupabaseApi.json("user_id",me(),"content",text,"audience",audience,
          "emoji",emoji==null||emoji.isEmpty()?null:emoji,"music",music==null||music.isEmpty()?null:music,"created_at",iso(now),"expires_at",iso(now+86400000L));
        Object response=api.auth("POST","/rest/v1/user_notes?on_conflict=user_id",row.toString().getBytes("UTF-8"),"application/json","resolution=merge-duplicates,return=representation");
        if(response instanceof JSONArray&&((JSONArray)response).length()>0)return ((JSONArray)response).getJSONObject(0);
        throw new SupabaseApi.ApiError(500,"Couldn't confirm the saved note.");
    }
    void deleteOwnNote()throws Exception{api.delete("user_notes","user_id","eq."+me());}
    JSONArray reactions(String note)throws Exception{return api.list("note_reactions","select","id,note_id,user_id,emoji","note_id","eq."+SupabaseApi.uuid(note));}
    void react(String note,String emoji)throws Exception{
        String id=SupabaseApi.uuid(note);
        if(emoji==null){api.delete("note_reactions","note_id","eq."+id,"user_id","eq."+me());return;}
        if(!Arrays.asList(REACTIONS).contains(emoji))throw new IllegalArgumentException("Choose a supported reaction.");
        JSONObject row=SupabaseApi.json("note_id",id,"user_id",me(),"emoji",emoji);
        api.auth("POST","/rest/v1/note_reactions?on_conflict=note_id%2Cuser_id",row.toString().getBytes("UTF-8"),"application/json","resolution=merge-duplicates,return=representation");
    }
}
