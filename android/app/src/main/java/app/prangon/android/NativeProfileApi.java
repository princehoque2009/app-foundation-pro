package app.prangon.android;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Profile, social directory and account settings through the viewer's RLS session.
 * No service key, raw report rows, or public URL conversion of private media. */
final class NativeProfileApi {
    private final SupabaseApi api;
    static final String PEOPLE="id,username,display_name,avatar_url,is_verified,profile_theme";
    static final String PROFILE=PEOPLE+",bio,country,cover_photo_url,followers_count,following_count,account_type,created_at,social_links";
    static final String POST="id,user_id,caption,media_url,media_type,created_at,likes_count,comments_count,visibility,is_reel,profiles:user_id("+PEOPLE+"),post_media(id,media_url,media_type,display_order)";
    static final String[] SOCIAL_IDS={"youtube","instagram","facebook","twitter","threads","tiktok","github","linkedin","twitch","website"};
    static final String[] SOCIAL_LABELS={"YouTube","Instagram","Facebook","X","Threads","TikTok","GitHub","LinkedIn","Twitch","Website"};
    static final String[] CATEGORIES={"spam","harassment","hate_speech","violence","nudity","false_info","other"};
    static final String[] CATEGORY_LABELS={"Spam","Harassment or bullying","Hate speech","Violence or threats","Nudity or sexual content","False information","Other"};
    NativeProfileApi(SupabaseApi api){this.api=api;}
    private String me(){return SupabaseApi.uuid(api.userId());}
    private static byte[] bytes(JSONObject j){return j.toString().getBytes(StandardCharsets.UTF_8);}
    static String string(JSONObject j,String key){return j==null||j.isNull(key)?"":j.optString(key,"");}
    static String name(JSONObject p){String n=string(p,"display_name");return n.isEmpty()?string(p,"username"):n;}
    JSONObject profile(String id)throws Exception{
        JSONArray rows=api.list("profiles","select",PROFILE,"id","eq."+SupabaseApi.uuid(id),"limit","1");
        if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"Profile unavailable");
        return rows.getJSONObject(0);
    }
    JSONArray posts(String id)throws Exception{
        // RLS decides whether restricted rows can be returned; this list never
        // resolves or downloads private media. The host opens the individual post.
        return api.list("posts","select",POST,"user_id","eq."+SupabaseApi.uuid(id),"is_archived","eq.false","circle_id","is.null","visibility","in.(public,close_friends)","order","created_at.desc","limit","60");
    }
    JSONArray search(String query)throws Exception{
        String q=query==null?"":query.trim().replaceFirst("^@","").replaceAll("[^\\p{L}\\p{M}\\p{N}_ .-]","");
        if(q.length()>80)q=q.substring(0,80);
        if(q.isEmpty())return api.list("profiles","select",PEOPLE,"id","neq."+me(),"order","followers_count.desc","limit","30");
        return api.list("profiles","select",PEOPLE,"id","neq."+me(),"or","(username.ilike.*"+q+"*,display_name.ilike.*"+q+"*)","limit","40");
    }
    boolean following(String id)throws Exception{
        return api.list("friendships","select","friend_id","user_id","eq."+me(),"friend_id","eq."+SupabaseApi.uuid(id),"limit","1").length()>0;
    }
    String followState(String id)throws Exception{
        String person=SupabaseApi.uuid(id);
        if(following(person))return "Following";
        JSONArray pending=api.list("friend_requests","select","id","from_user_id","eq."+me(),"to_user_id","eq."+person,"status","eq.pending","limit","1");
        return pending.length()>0?"Requested":"Follow";
    }
    void follow(String id,boolean enable)throws Exception{
        String viewer=me(),person=SupabaseApi.uuid(id);
        if(viewer.equals(person))throw new IllegalArgumentException("Choose another person.");
        String current=followState(person);
        if(enable&&!"Follow".equals(current)||!enable&&"Follow".equals(current))return;
        if(enable){
            // Some legacy accounts may retain private account_type; never
            // bypass their pending-request semantics even if new accounts are public.
            boolean privateAccount="private".equals(string(profile(person),"account_type"));
            api.delete("friend_requests","from_user_id","eq."+viewer,"to_user_id","eq."+person);
            api.auth("POST","/rest/v1/friend_requests",bytes(SupabaseApi.json("from_user_id",viewer,"to_user_id",person,"status",privateAccount?"pending":"accepted")),"application/json","return=minimal");
            if(!followState(person).equals(privateAccount?"Requested":"Following"))throw new SupabaseApi.ApiError(409,"Could not verify follow status. Refresh and try again.");
        }else{
            api.delete("friendships","user_id","eq."+viewer,"friend_id","eq."+person);
            api.delete("friend_requests","from_user_id","eq."+viewer,"to_user_id","eq."+person);
            if(!"Follow".equals(followState(person)))throw new SupabaseApi.ApiError(409,"Could not verify unfollow status. Refresh and try again.");
        }
    }
    JSONArray relationships(String id,boolean followers)throws Exception{
        String foreign=followers?"user_id":"friend_id",filter=followers?"friend_id":"user_id";
        return api.list("friendships","select",foreign+",profiles!friendships_"+foreign+"_fkey("+PEOPLE+")",filter,"eq."+SupabaseApi.uuid(id),"order","created_at.desc","limit","1000");
    }
    JSONArray pendingRequests(boolean incoming)throws Exception{
        String foreign=incoming?"from_user_id":"to_user_id",filter=incoming?"to_user_id":"from_user_id";
        return api.list("friend_requests","select","id,"+foreign+",created_at,profiles!friend_requests_"+foreign+"_fkey("+PEOPLE+")",filter,"eq."+me(),"status","eq.pending","order","created_at.desc","limit","100");
    }
    void resolveRequest(String id,boolean accept)throws Exception{
        Object result=api.auth("PATCH","/rest/v1/friend_requests"+SupabaseApi.query("id","eq."+SupabaseApi.uuid(id),"to_user_id","eq."+me(),"status","eq.pending"),bytes(SupabaseApi.json("status",accept?"accepted":"rejected")),"application/json","return=representation");
        if(!(result instanceof JSONArray)||((JSONArray)result).length()!=1)throw new SupabaseApi.ApiError(409,"Could not confirm request response.");
    }
    void cancelRequest(String id)throws Exception{
        api.delete("friend_requests","id","eq."+SupabaseApi.uuid(id),"from_user_id","eq."+me(),"status","eq.pending");
    }
    void setCloseFriend(String id,boolean selected)throws Exception{
        new NativeSocialExtras(api).setCloseFriend(id,selected);
        boolean current=api.list("close_friends","select","friend_id","owner_id","eq."+me(),"friend_id","eq."+SupabaseApi.uuid(id),"limit","1").length()>0;
        if(current!=selected)throw new SupabaseApi.ApiError(409,"Could not verify Close Friends membership.");
    }
    JSONArray closeFriends()throws Exception{return new NativeSocialExtras(api).closeFriends();}
    JSONObject updateProfile(JSONObject values)throws Exception{
        JSONObject allowed=new JSONObject();
        for(String key:new String[]{"display_name","username","bio","country","profile_theme","avatar_url","cover_photo_url","social_links"})
            if(values.has(key))allowed.put(key,values.get(key));
        String viewer=me();
        if(allowed.has("display_name")){String n=string(allowed,"display_name").trim();if(n.isEmpty()||n.length()>60)throw new IllegalArgumentException("Enter a display name of 1–60 characters.");allowed.put("display_name",n);}
        if(allowed.has("username")){String n=string(allowed,"username").trim().toLowerCase(Locale.ROOT).replaceFirst("^@","");if(!n.matches("[a-z0-9_]{3,30}"))throw new IllegalArgumentException("Username must be 3–30 letters, digits or underscores.");allowed.put("username",n);}
        if(string(allowed,"bio").length()>500)throw new IllegalArgumentException("Bio is limited to 500 characters.");
        if(string(allowed,"country").length()>80)throw new IllegalArgumentException("Country is limited to 80 characters.");
        if(allowed.has("social_links")){
            JSONObject input=allowed.optJSONObject("social_links"),safe=new JSONObject();
            if(input==null)throw new IllegalArgumentException("Invalid links.");
            for(String key:SOCIAL_IDS){String raw=string(input,key).trim();if(raw.length()>250)throw new IllegalArgumentException("A link is too long.");if(!raw.isEmpty())safe.put(key,raw);}
            allowed.put("social_links",safe);
        }
        if(allowed.has("profile_theme")){
            JSONObject current=profile(viewer);
            String theme=string(allowed,"profile_theme");
            if(!Arrays.asList("default","nitro","ocean","rosewood","forest","aurora","yellow","mono").contains(theme))throw new IllegalArgumentException("Choose a supported theme.");
            if(("yellow".equals(theme)||"mono".equals(theme))&&!current.optBoolean("is_verified"))throw new IllegalArgumentException("This theme requires verification.");
        }
        Object result=api.auth("PATCH","/rest/v1/profiles"+SupabaseApi.query("id","eq."+viewer,"select",PROFILE),bytes(allowed),"application/json","return=representation");
        if(!(result instanceof JSONArray)||((JSONArray)result).length()!=1)throw new SupabaseApi.ApiError(409,"Could not confirm profile changes.");
        JSONObject row=((JSONArray)result).getJSONObject(0);
        for(Iterator<String> it=allowed.keys();it.hasNext();){String key=it.next();if("social_links".equals(key)){JSONObject actual=row.optJSONObject(key),expected=allowed.optJSONObject(key);for(String platform:SOCIAL_IDS)if(!string(actual,platform).equals(string(expected,platform)))throw new SupabaseApi.ApiError(409,"Could not verify links were saved.");}
            else if(!string(row,key).equals(string(allowed,key)))throw new SupabaseApi.ApiError(409,"Could not verify "+key.replace('_',' ')+" was saved.");}
        return row;
    }
    JSONObject uploadProfilePhoto(byte[] jpeg,boolean cover)throws Exception{
        if(jpeg==null||jpeg.length<4||jpeg.length>8*1024*1024||(jpeg[0]&255)!=255||(jpeg[1]&255)!=216)throw new IllegalArgumentException("Choose a valid JPEG photo.");
        String owner=me(),bucket=cover?"cover-photos":"avatars";
        String path=cover?owner+"/"+UUID.randomUUID()+".jpg":"avatar-"+owner+"-"+UUID.randomUUID()+".jpg";
        api.auth("POST","/storage/v1/object/"+bucket+"/"+path,jpeg,"image/jpeg",null);
        if(!owner.equals(api.userId()))throw new SecurityException("Account changed during upload.");
        String url=SupabaseApi.BASE+"/storage/v1/object/public/"+bucket+"/"+path;
        try{return updateProfile(SupabaseApi.json(cover?"cover_photo_url":"avatar_url",url));}
        catch(Exception original){
            // Never remove an uploaded file if the profile patch may have
            // succeeded but the network response was lost.
            if(cover&&owner.equals(api.userId()))try{JSONObject current=profile(owner);if(!url.equals(string(current,cover?"cover_photo_url":"avatar_url")))api.auth("DELETE","/storage/v1/object/"+bucket,bytes(SupabaseApi.json("prefixes",new JSONArray().put(path))),"application/json",null);}catch(Exception ignored){}
            throw original;
        }
    }
    JSONArray saved()throws Exception{
        return api.list("saved_posts","select","id,post_id,created_at,posts:post_id("+POST+")","user_id","eq."+me(),"order","created_at.desc","limit","200");
    }
    void removeSaved(String post)throws Exception{api.delete("saved_posts","user_id","eq."+me(),"post_id","eq."+SupabaseApi.uuid(post));}
    static String postType(JSONObject post){
        if(post==null)return "Unavailable";
        if(post.optBoolean("is_reel"))return "Reels";
        String media=string(post,"media_type");JSONArray items=post.optJSONArray("post_media");
        if(items!=null)for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if("video".equals(string(item,"media_type")))return "Videos";if(media.isEmpty())media=string(item,"media_type");}
        return "video".equals(media)?"Videos":"image".equals(media)?"Photos":"Text";
    }
    static String preview(JSONObject post){String c=string(post,"caption");return c.isEmpty()?postType(post):c;}
    JSONObject settings()throws Exception{
        JSONArray rows=api.list("user_settings","select","user_id,notifications_enabled,email_notifications","user_id","eq."+me(),"limit","1");
        return rows.length()==0?new JSONObject():rows.getJSONObject(0);
    }
    void setting(String key,boolean value)throws Exception{
        if(!Arrays.asList("notifications_enabled","email_notifications").contains(key))throw new IllegalArgumentException("Unsupported setting.");
        String viewer=me();
        api.auth("POST","/rest/v1/user_settings?on_conflict=user_id",bytes(SupabaseApi.json("user_id",viewer,key,value)),"application/json","resolution=merge-duplicates,return=minimal");
        if(settings().optBoolean(key,!value)!=value)throw new SupabaseApi.ApiError(409,"Could not verify preference.");
    }
    JSONArray receipts()throws Exception{
        Object result=api.auth("POST","/rest/v1/rpc/get_my_report_receipts",bytes(new JSONObject()),"application/json",null);
        if(!(result instanceof JSONArray))throw new SupabaseApi.ApiError(500,"Report history unavailable.");
        JSONArray safe=new JSONArray();for(int i=0;i<((JSONArray)result).length();i++){JSONObject row=((JSONArray)result).getJSONObject(i),receipt=new JSONObject();
            for(String k:new String[]{"id","report_type","status","created_at","updated_at"})if(row.has(k))receipt.put(k,row.get(k));
            safe.put(receipt);
        }return safe;
    }
    void report(String category,String details,String post,String person)throws Exception{
        if(!Arrays.asList(CATEGORIES).contains(category))throw new IllegalArgumentException("Choose a category.");
        String text=details==null?"":details.trim();if(text.length()>5000)throw new IllegalArgumentException("Report details are limited to 5,000 characters.");
        JSONObject row=SupabaseApi.json("reporter_id",me(),"report_type",category,"description",text.isEmpty()?null:text);
        if(post!=null)row.put("reported_post_id",SupabaseApi.uuid(post));
        if(person!=null)row.put("reported_user_id",SupabaseApi.uuid(person));
        api.auth("POST","/rest/v1/reports",bytes(row),"application/json","return=minimal");
    }
    static String socialUrl(String platform,String raw){
        String v=raw==null?"":raw.trim();if(v.isEmpty())return "";
        if(v.matches("(?i)^https?://.*")){v=v.replaceFirst("(?i)^http://","https://");}
        else if(v.matches("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(/.*)?$")){v="https://"+v;}
        else {
            String handle=v.replaceFirst("^@","");
            switch(platform){
                case "youtube":v="https://youtube.com/@"+handle;break;
                case "instagram":v="https://instagram.com/"+handle;break;
                case "facebook":v="https://facebook.com/"+handle;break;
                case "twitter":v="https://x.com/"+handle;break;
                case "threads":v="https://threads.net/@"+handle;break;
                case "tiktok":v="https://tiktok.com/@"+handle;break;
                case "github":v="https://github.com/"+handle;break;
                case "linkedin":v="https://linkedin.com/"+(handle.contains("/")?handle:"in/"+handle);break;
                case "twitch":v="https://twitch.tv/"+handle;break;
                case "website":v="https://"+v;break;
                default:return "";
            }
        }
        try{java.net.URI uri=new java.net.URI(v);return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getRawUserInfo()==null?v:"";}catch(Exception e){return "";}
    }
    static String category(String raw){for(int i=0;i<CATEGORIES.length;i++)if(CATEGORIES[i].equals(raw))return CATEGORY_LABELS[i];return "Report";}
}
