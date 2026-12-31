package app.prangon.android;
import org.json.*;
import java.util.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/** Complete synthetic REST transport test: no live reads or writes. */
public final class NativeProfileApiTest {
    static final String U="11111111-1111-4111-8111-111111111111",P="22222222-2222-4222-8222-222222222222",Q="33333333-3333-4333-8333-333333333333";
    static final class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String x){s=x;}public void clear(){s=null;}}
    static final class Request{final String method,url,body;final Map<String,String> header;Request(String m,String u,Map<String,String> h,byte[] b)throws Exception{method=m;url=URLDecoder.decode(u,"UTF-8");header=h;body=b==null?"":new String(b,StandardCharsets.UTF_8);}}
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static SupabaseApi.Reply reply(Object v){return new SupabaseApi.Reply(200,v.toString());}
    public static void main(String[] args)throws Exception{
        Store store=new Store();List<Request> requests=new ArrayList<>();Set<String> follows=new HashSet<>(),pending=new HashSet<>(),close=new HashSet<>();
        JSONObject profile=SupabaseApi.json("id",U,"username","fixture","display_name","Fixture","bio","Hi","country","BD","profile_theme","default","is_verified",false,"cover_photo_url",null,"avatar_url",null);
        JSONObject settings=SupabaseApi.json("user_id",U,"notifications_enabled",true,"email_notifications",true);
        JSONObject publicPerson=SupabaseApi.json("id",P,"username","public_member","display_name","Public person","account_type","public");
        JSONObject privatePerson=SupabaseApi.json("id",Q,"username","private_member","display_name","Private person","account_type","private");
        SupabaseApi.Transport t=(method,url,h,b)->{
            Request r=new Request(method,url,h,b);requests.add(r);
            if(r.url.contains("/auth/v1/token"))return reply(SupabaseApi.json("access_token","fixture-access","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",U,"email","fixture@example.invalid")));
            check(h.get("Authorization").equals("Bearer fixture-access"),"viewer session header");
            if(r.url.contains("/profiles?")) {
                if(method.equals("PATCH")){check(r.url.contains("id=eq."+U),"profile own update");JSONObject patch=new JSONObject(r.body);for(Iterator<String> i=patch.keys();i.hasNext();){String k=i.next();profile.put(k,patch.get(k));}return reply(new JSONArray().put(profile));}
                if(r.url.contains("id=eq."+U))return reply(new JSONArray().put(profile));
                if(r.url.contains("id=eq."+P))return reply(new JSONArray().put(publicPerson));
                if(r.url.contains("id=eq."+Q))return reply(new JSONArray().put(privatePerson));
                return reply(new JSONArray().put(publicPerson).put(privatePerson));
            }
            if(r.url.contains("/storage/v1/object/")){if(method.equals("POST"))check(h.get("Content-Type").equals("image/jpeg"),"image type");return reply(new JSONObject());}
            if(r.url.contains("/friendships?")){check(r.url.contains("user_id=eq."+U)||r.url.contains("friend_id=eq."+U),"relationship scope");
                String target=r.url.contains("friend_id=eq."+Q)?Q:P;if(method.equals("DELETE")){follows.remove(target);return reply(new JSONObject());}
                return reply(follows.contains(target)?new JSONArray().put(SupabaseApi.json("friend_id",target)):new JSONArray());}
            if(r.url.contains("/friend_requests")){
                if(method.equals("POST")){JSONObject v=new JSONObject(r.body);check(v.getString("from_user_id").equals(U),"own sender");String target=v.getString("to_user_id");if(v.getString("status").equals("accepted"))follows.add(target);else pending.add(target);return reply(new JSONObject());}
                String target=r.url.contains("to_user_id=eq."+Q)?Q:P;
                if(method.equals("DELETE")){pending.remove(target);return reply(new JSONObject());}
                return reply(pending.contains(target)?new JSONArray().put(SupabaseApi.json("id",Q)):new JSONArray());}
            if(r.url.contains("/close_friends")){
                if(method.equals("POST")){JSONObject v=new JSONObject(r.body);check(v.getString("owner_id").equals(U),"owner-scoped add");close.add(v.getString("friend_id"));return reply(new JSONArray().put(v));}
                check(r.url.contains("owner_id=eq."+U),"owner-scoped close friend filter");
                if(method.equals("DELETE")){close.remove(P);return reply(new JSONObject());}
                return reply(close.contains(P)?new JSONArray().put(SupabaseApi.json("friend_id",P)):new JSONArray());}
            if(r.url.contains("/saved_posts?")){check(r.url.contains("user_id=eq."+U),"saved scope");return reply(new JSONArray());}
            if(r.url.contains("/user_settings")){
                if(method.equals("POST")){JSONObject values=new JSONObject(r.body);check(values.getString("user_id").equals(U),"settings own upsert");for(Iterator<String> i=values.keys();i.hasNext();){String key=i.next();settings.put(key,values.get(key));}return reply(new JSONObject());}
                check(r.url.contains("user_id=eq."+U),"settings own select");return reply(new JSONArray().put(settings));}
            if(r.url.endsWith("/rpc/get_my_report_receipts"))return reply(new JSONArray().put(SupabaseApi.json("id",Q,"report_type","spam","status","pending","created_at","2026-12-31","admin_notes","NEVER","description","NEVER","reported_user_id","NEVER")));
            if(r.url.endsWith("/reports")){check(method.equals("POST"),"never directly read reports");check(h.get("Prefer").equals("return=minimal"),"minimal report insert");JSONObject row=new JSONObject(r.body);check(row.getString("reporter_id").equals(U)&&!row.has("admin_notes")&&!row.has("status"),"report scope and safe fields");return reply(new JSONObject());}
            return reply(new JSONArray());
        };
        SupabaseApi api=new SupabaseApi(store,t);api.login("fixture@example.invalid","fixture-password");NativeProfileApi profileApi=new NativeProfileApi(api);
        check(profileApi.profile(U).getString("username").equals("fixture"),"profile read");
        profileApi.updateProfile(SupabaseApi.json("display_name","Updated","username","updated_name","profile_theme","nitro","is_verified",true));
        check(profile.getString("profile_theme").equals("nitro")&&!profile.optBoolean("is_verified"),"theme and protected role");
        try{profileApi.updateProfile(SupabaseApi.json("profile_theme","yellow"));throw new AssertionError("unverified Gold rejected");}catch(IllegalArgumentException expected){}
        profileApi.updateProfile(SupabaseApi.json("social_links",SupabaseApi.json("github","github.com/demo","unknown","ignored")));
        check(profile.optJSONObject("social_links").getString("github").equals("github.com/demo")&&!profile.optJSONObject("social_links").has("unknown"),"social link fields");
        check(NativeProfileApi.socialUrl("github","github.com/demo").equals("https://github.com/demo"),"safe explicit link");
        check(NativeProfileApi.socialUrl("website","javascript:alert(1)").isEmpty(),"reject unsafe website destination");
        byte[] jpg={(byte)255,(byte)216,1,2,3,(byte)255,(byte)217};profileApi.uploadProfilePhoto(jpg,false);profileApi.uploadProfilePhoto(jpg,true);
        check(profile.getString("avatar_url").contains("/public/avatars/avatar-"+U+"-"),"unique avatar path");
        check(profile.getString("cover_photo_url").contains("/public/cover-photos/"+U+"/"),"owner cover path");
        profileApi.search("someone),id.eq."+Q);Request search=requests.get(requests.size()-1);check(!search.url.contains("someone),id.eq"),"search cannot inject filters");
        profileApi.follow(P,true);check(profileApi.followState(P).equals("Following"),"public accepted creates follow");
        profileApi.follow(Q,true);check(profileApi.followState(Q).equals("Requested")&&!follows.contains(Q),"private pending only");
        profileApi.setCloseFriend(P,true);check(close.contains(P),"close friend");
        profileApi.setCloseFriend(P,false);check(!close.contains(P),"remove close friend");
        profileApi.follow(P,false);profileApi.follow(Q,false);check(!follows.contains(P)&&!pending.contains(Q),"unfollow and cancel");
        profileApi.saved();profileApi.removeSaved(P);
        profileApi.setting("notifications_enabled",false);check(!profileApi.settings().getBoolean("notifications_enabled"),"setting updated");
        check(!profileApi.receipts().toString().contains("NEVER"),"safe projected receipts");
        profileApi.report("spam","Fixture details",P,null);try{profileApi.report("inappropriate","",null,null);throw new AssertionError("invalid category");}catch(IllegalArgumentException expected){}
        check(NativeProfileApi.postType(SupabaseApi.json("media_type","image","is_reel",false,"post_media",new JSONArray())).equals("Photos"),"saved media classification");
        check(NativeProfileApi.postType(SupabaseApi.json("media_type","video","is_reel",true)).equals("Reels"),"reels classification");
        api.clear();check(!api.signedIn(),"clear session");System.out.println("PASS native profile API: profile safe fields, verified themes, owner-scoped avatar/cover writes, escaped search, directional follow/private request, Close Friends, saved posts, preferences, receipt privacy/report inserts. No network.");
    }
}
