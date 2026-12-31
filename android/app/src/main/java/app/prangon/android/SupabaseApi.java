package app.prangon.android;

import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

/** Direct Supabase Auth/PostgREST/Storage API client. No service role key. */
final class SupabaseApi {
    interface Store { String load(); void save(String json) throws Exception; void clear(); }
    interface Transport { Reply execute(String method,String url,Map<String,String> headers,byte[] body)throws Exception; }
    static final class Reply { final int status;final String body;Reply(int s,String b){status=s;body=b;} }
    static final class ApiError extends Exception {final int status;ApiError(int s,String m){super(m);status=s;} }
    static final String BASE=BackendConfig.URL, KEY=BackendConfig.PUBLISHABLE_KEY;
    private final Store store;private final Transport transport;private volatile JSONObject session;private long authEpoch;
    SupabaseApi(Store s){this(s,new HttpsTransport());}
    SupabaseApi(Store s,Transport t){store=s;transport=t;try{String saved=s.load();session=saved==null?null:new JSONObject(saved);}catch(Exception ignored){store.clear();}}
    boolean signedIn(){JSONObject snap=session;return snap!=null&&!snap.optString("access_token").isEmpty()&&!userId(snap).isEmpty();}
    private static String userId(JSONObject snap){JSONObject user=snap==null?null:snap.optJSONObject("user");return user==null?"":user.optString("id");}
    String userId(){return userId(session);}
    String email(){JSONObject snap=session;JSONObject user=snap==null?null:snap.optJSONObject("user");return user==null?"":user.optString("email");}
    static String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(Exception ignored){throw new IllegalArgumentException();}}
    static String query(String... pairs){StringBuilder b=new StringBuilder("?");for(int i=0;i<pairs.length;i+=2){if(i>0)b.append('&');b.append(enc(pairs[i])).append('=').append(enc(pairs[i+1]));}return b.toString();}
    static JSONObject json(Object... kv)throws JSONException{JSONObject j=new JSONObject();for(int i=0;i<kv.length;i+=2)j.put((String)kv[i],kv[i+1]==null?JSONObject.NULL:kv[i+1]);return j;}
    static String uuid(String s){if(s==null||!s.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))throw new IllegalArgumentException("Invalid identifier");return s;}
    private static byte[] bytes(JSONObject j)throws Exception{return j.toString().getBytes("UTF-8");}
    private Object parse(Reply r)throws Exception{
        if(r.status<200||r.status>=300){
            String m="Prangon request failed ("+r.status+")";
            try{JSONObject j=new JSONObject(r.body);m=j.optString("message",j.optString("error_description",j.optString("error",m)));}catch(Exception ignored){}
            if(m.length()>240)m=m.substring(0,240);
            throw new ApiError(r.status,m);
        }
        if(r.body==null||r.body.trim().isEmpty())return new JSONObject();
        return new JSONTokener(r.body).nextValue();
    }
    private Reply raw(String method,String path,byte[] body,String contentType,String bearer,String prefer)throws Exception{
        if(!path.startsWith("/")||path.startsWith("//"))throw new IllegalArgumentException();
        Map<String,String> h=new LinkedHashMap<>();h.put("apikey",KEY);h.put("Authorization","Bearer "+(bearer==null?KEY:bearer));
        h.put("Accept","application/json");if(body!=null)h.put("Content-Type",contentType);if(prefer!=null)h.put("Prefer",prefer);
        return transport.execute(method,BASE+path,h,body);
    }
    private synchronized void installSession(JSONObject j)throws Exception{
        if(j.optString("access_token").isEmpty()||j.optString("refresh_token").isEmpty()||j.optJSONObject("user")==null)throw new ApiError(401,"Invalid sign-in response");
        if(!j.has("expires_at"))j.put("expires_at",System.currentTimeMillis()/1000+j.optLong("expires_in",3600));
        store.save(j.toString());if(!userId(j).equals(userId(session)))authEpoch++;session=j;
    }
    synchronized void login(String email,String password)throws Exception{
        Object value=parse(raw("POST","/auth/v1/token?grant_type=password",bytes(json("email",AuthRules.email(email),"password",password)),"application/json",null,null));
        installSession((JSONObject)value);
    }
    /** True only if Supabase actually returned an authenticated session. */
    synchronized boolean signup(String email,String password,String username,String displayName,String dob)throws Exception{
        AuthRules.password(password);
        JSONObject metadata=json("username",AuthRules.username(username),"display_name",AuthRules.displayName(displayName),"date_of_birth",AuthRules.birthDate(dob));
        Object value=parse(raw("POST","/auth/v1/signup"+query("redirect_to","https://prangon.lovable.app/"),bytes(json("email",AuthRules.email(email),"password",password,"data",metadata)),"application/json",null,null));
        if(!(value instanceof JSONObject))throw new ApiError(500,"Unexpected sign-up response");
        JSONObject result=(JSONObject)value;
        if(!result.optString("access_token").isEmpty()&&!result.optString("refresh_token").isEmpty()){installSession(result);return true;}
        return false; // Email confirmation may be required, or existing account obfuscated.
    }
    void resendSignup(String email)throws Exception{
        parse(raw("POST","/auth/v1/resend"+query("redirect_to","https://prangon.lovable.app/"),bytes(json("email",AuthRules.email(email),"type","signup")),"application/json",null,null));
    }
    /** Existing public website Settings can update password after a recovery email link. */
    void requestRecovery(String email,String challenge)throws Exception{
        JSONObject payload=json("email",AuthRules.email(email));
        String redirect="https://prangon.lovable.app/settings";
        if(challenge!=null){if(!NativeAuthConfig.APP_CALLBACK_ENABLED||!challenge.matches("[A-Za-z0-9_-]{43}"))throw new IllegalArgumentException("Native callback is not configured");payload.put("code_challenge",challenge);payload.put("code_challenge_method","s256");redirect=NativeAuthConfig.CALLBACK;}
        parse(raw("POST","/auth/v1/recover"+query("redirect_to",redirect),bytes(payload),"application/json",null,null));
    }
    boolean recoverySession(){JSONObject snap=session;return snap!=null&&snap.optBoolean("_prangon_recovery",false);}
    synchronized void exchangePkce(String code,String verifier,boolean recovery)throws Exception{
        if(!NativeAuthConfig.APP_CALLBACK_ENABLED||code==null||code.length()>600||verifier==null||!verifier.matches("[A-Za-z0-9_-]{43,128}"))throw new IllegalArgumentException("Invalid or expired sign-in request");
        Object value=parse(raw("POST","/auth/v1/token?grant_type=pkce",bytes(json("auth_code",code,"code_verifier",verifier)),"application/json",null,null));JSONObject result=(JSONObject)value;if(recovery)result.put("_prangon_recovery",true);installSession(result);
    }
    synchronized void verifyRecoveryCode(String email,String code)throws Exception{
        if(code==null||!code.matches("[0-9]{6,10}"))throw new IllegalArgumentException("Enter the verification code from the recovery email.");
        Object value=parse(raw("POST","/auth/v1/verify",bytes(json("email",AuthRules.email(email),"token",code,"type","recovery")),"application/json",null,null));JSONObject result=(JSONObject)value;result.put("_prangon_recovery",true);installSession(result);
    }
    void changePassword(String next)throws Exception{AuthRules.password(next);auth("PUT","/auth/v1/user",bytes(json("password",next)),"application/json",null);}
    synchronized void logout(){try{if(signedIn())raw("POST","/auth/v1/logout?scope=local",null,"application/json",session.optString("access_token"),null);}catch(Exception ignored){}finally{session=null;authEpoch++;store.clear();}}
    synchronized void clear(){session=null;authEpoch++;store.clear();}
    private synchronized String accessToken()throws Exception{
        if(!signedIn())throw new ApiError(401,"Please sign in");
        if(session.optLong("expires_at")<=System.currentTimeMillis()/1000+60)refresh();
        return session.getString("access_token");
    }
    private synchronized void refresh()throws Exception{
        if(!signedIn())throw new ApiError(401,"Please sign in");
        try{boolean recovery=recoverySession();Object value=parse(raw("POST","/auth/v1/token?grant_type=refresh_token",bytes(json("refresh_token",session.getString("refresh_token"))),"application/json",null,null));JSONObject result=(JSONObject)value;if(recovery)result.put("_prangon_recovery",true);installSession(result);}
        catch(ApiError ex){if(ex.status==400||ex.status==401){clear();throw new ApiError(401,"Session expired. Sign in again.");}throw ex;}
    }
    /** Hybrid browser uses short-lived access token only; native owns all refresh tokens. */
    synchronized JSONObject browserSession(boolean forceRefresh)throws Exception{
        if(!signedIn()||recoverySession())return null;
        if(forceRefresh)refresh();else accessToken();
        JSONObject snap=session,user=snap.optJSONObject("user");
        if(user==null||user.optBoolean("is_anonymous",false)){clear();return null;}
        uuid(user.optString("id"));
        return json("access_token",snap.getString("access_token"),"user",new JSONObject(user.toString()),
            "expires_at",snap.optLong("expires_at"),"expires_in",Math.max(0,snap.optLong("expires_at")-System.currentTimeMillis()/1000),"token_type","bearer");
    }
    synchronized JSONObject browserUser()throws Exception{
        if(!signedIn()||recoverySession())return null;
        Object value=auth("GET","/auth/v1/user",null,"application/json",null);
        if(!(value instanceof JSONObject))throw new ApiError(401,"Account unavailable");
        JSONObject user=(JSONObject)value;if(!userId().equals(user.optString("id"))||user.optBoolean("is_anonymous",false)){clear();throw new ApiError(401,"Account unavailable");}
        session.put("user",user);store.save(session.toString());return new JSONObject(user.toString());
    }
    synchronized JSONObject browserUpdateUser(JSONObject requested)throws Exception{
        if(!signedIn()||recoverySession())throw new ApiError(401,"Please sign in");
        JSONObject payload=new JSONObject();
        if(requested.has("email"))payload.put("email",AuthRules.email(requested.getString("email")));
        if(requested.has("password")){String password=requested.getString("password");if(password.length()<6||password.length()>128)throw new IllegalArgumentException("Password must be 6–128 characters");payload.put("password",password);}
        if(payload.length()==0)throw new IllegalArgumentException("No supported account changes");
        Object value=auth("PUT","/auth/v1/user",bytes(payload),"application/json",null);
        if(!(value instanceof JSONObject)||!userId().equals(((JSONObject)value).optString("id")))throw new ApiError(401,"Account unavailable");
        JSONObject user=(JSONObject)value;session.put("user",user);store.save(session.toString());return new JSONObject(user.toString());
    }
    private synchronized long epoch(){return authEpoch;}
    private synchronized void requireEpoch(long expected)throws ApiError{if(expected!=authEpoch||!signedIn())throw new ApiError(401,"Sign-in changed. Please try again.");}
    Object auth(String method,String path,byte[] body,String contentType,String prefer)throws Exception{
        return authAtEpoch(epoch(),method,path,body,contentType,prefer);
    }
    Object authForActor(String actor,long expected,String method,String path,byte[] body,String contentType,String prefer)throws Exception{
        synchronized(this){requireEpoch(expected);if(!actor.equals(userId())||recoverySession())throw new ApiError(401,"Sign-in changed. Please try again.");}
        return authAtEpoch(expected,method,path,body,contentType,prefer);
    }
    private Object authAtEpoch(long expected,String method,String path,byte[] body,String contentType,String prefer)throws Exception{
        final String token;
        synchronized(this){requireEpoch(expected);token=accessToken();requireEpoch(expected);}
        Reply r=raw(method,path,body,contentType,token,prefer);
        if(r.status==401){
            String next;
            synchronized(this){requireEpoch(expected);if(token.equals(session.optString("access_token")))refresh();requireEpoch(expected);next=accessToken();}
            r=raw(method,path,body,contentType,next,prefer);
        }
        requireEpoch(expected);
        return parse(r);
    }
    JSONArray list(String table,String... pairs)throws Exception{Object o=auth("GET","/rest/v1/"+table+query(pairs),null,"application/json",null);if(!(o instanceof JSONArray))throw new ApiError(500,"Unexpected database response");return (JSONArray)o;}
    JSONObject insert(String table,JSONObject row)throws Exception{Object o=auth("POST","/rest/v1/"+table,bytes(row),"application/json","return=representation");if(o instanceof JSONArray&&((JSONArray)o).length()>0)return ((JSONArray)o).getJSONObject(0);throw new ApiError(500,"Could not confirm saved record");}
    void patch(String table,JSONObject values,String... filters)throws Exception{auth("PATCH","/rest/v1/"+table+query(filters),bytes(values),"application/json","return=minimal");}
    void delete(String table,String... filters)throws Exception{auth("DELETE","/rest/v1/"+table+query(filters),null,"application/json","return=minimal");}
    static final String POST_SELECT="id,user_id,caption,media_url,media_type,created_at,likes_count,comments_count,visibility,profiles:user_id(username,display_name,avatar_url,is_verified),post_media(id,media_url,media_type,display_order)";
    synchronized long browserAuthEpoch(){return authEpoch;}
    JSONObject validateActiveAccount()throws Exception{
        long expected=epoch();String actor=uuid(userId());
        JSONArray rows=list("profiles","select","id,is_suspended,suspended_until,posting_disabled","id","eq."+actor,"limit","1");
        requireEpoch(expected);
        if(rows.length()!=1)throw new ApiError(403,"This account is not available. Contact Prangon support.");
        JSONObject profile=rows.getJSONObject(0);
        if(!actor.equals(profile.optString("id"))||!profile.has("is_suspended")||!profile.has("suspended_until")||(!profile.isNull("is_suspended")&&!(profile.opt("is_suspended") instanceof Boolean)))throw new ApiError(403,"This account is not available. Contact Prangon support.");
        if(profile.optBoolean("is_suspended") && activeSuspension(profile)){
            clear();throw new ApiError(403,"This account is suspended. Contact Prangon support for an appeal.");
        }
        return profile;
    }
    static boolean activeSuspension(JSONObject profile){
        if(profile.isNull("suspended_until"))return true;
        String raw=profile.optString("suspended_until","").trim();
        if(raw.isEmpty())return true; // indefinite
        try{
            // Normalize RFC3339/PostgREST timestamps to the API23-compatible
            // SimpleDateFormat zone format; preserve offsets, ignore fractions.
            String normalized=raw.replaceFirst(" ", "T").replaceFirst("\\.[0-9]+(?=Z|[+-]|$)","");
            if(normalized.endsWith("Z"))normalized=normalized.substring(0,normalized.length()-1)+"+0000";
            normalized=normalized.replaceFirst("([+-][0-9]{2}):([0-9]{2})$","$1$2");
            if(normalized.matches(".*[+-][0-9]{2}$"))normalized+="00";
            java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);fmt.setLenient(false);
            Date until=fmt.parse(normalized);
            return until==null||until.getTime()>System.currentTimeMillis();
        }catch(Exception invalid){return true;} // fail closed if the timestamp is malformed
    }
    void ensureCanPost()throws Exception{
        if(validateActiveAccount().optBoolean("posting_disabled"))
            throw new ApiError(403,"Posting is disabled for this account.");
    }
    JSONArray feed(String cursor)throws Exception{ArrayList<String> q=new ArrayList<>(Arrays.asList("select",POST_SELECT,"is_reel","eq.false","is_archived","eq.false","circle_id","is.null","visibility","in.(public,close_friends)","order","created_at.desc","limit","20"));if(cursor!=null){q.add("created_at");q.add("lt."+cursor);}return list("posts",q.toArray(new String[0]));}
    JSONArray profilePosts(String id)throws Exception{return list("posts","select",POST_SELECT,"user_id","eq."+uuid(id),"visibility","in.(public,close_friends)","is_archived","eq.false","circle_id","is.null","order","created_at.desc","limit","30");}
    JSONObject profile(String id)throws Exception{JSONArray rows=list("profiles","select","id,username,display_name,bio,avatar_url,is_verified,followers_count,following_count","id","eq."+uuid(id),"limit","1");if(rows.length()==0)throw new ApiError(404,"Profile not available");return rows.getJSONObject(0);}
    JSONArray notifications()throws Exception{return list("notifications","select","id,type,title,message,action_url,is_read,created_at,from_user:profiles!notifications_from_user_id_fkey(username,display_name,avatar_url)","user_id","eq."+uuid(userId()),"order","created_at.desc","limit","60");}
    JSONObject notification(String id)throws Exception{
        JSONArray rows=list("notifications","select","id,type,title,message,action_url,is_read,created_at,from_user:profiles!notifications_from_user_id_fkey(username,display_name,avatar_url)","id","eq."+uuid(id),"user_id","eq."+uuid(userId()),"limit","1");
        if(rows.length()!=1)throw new ApiError(404,"Notification unavailable");return rows.getJSONObject(0);
    }
    void markRead(String id)throws Exception{patch("notifications",json("is_read",true),"id","eq."+uuid(id),"user_id","eq."+uuid(userId()));}
    void markAllRead()throws Exception{patch("notifications",json("is_read",true),"user_id","eq."+uuid(userId()),"is_read","eq.false");}
    boolean toggleLike(String post)throws Exception{
        JSONArray reactions=list("post_reactions","select","id,reaction","post_id","eq."+uuid(post),"user_id","eq."+uuid(userId()),"limit","1");
        if(reactions.length()>0){delete("post_reactions","post_id","eq."+post,"user_id","eq."+userId());return false;}
        insert("post_reactions",json("post_id",post,"user_id",uuid(userId()),"reaction","like"));return true;
    }
    JSONArray comments(String post)throws Exception{return list("comments","select","id,content,created_at,profiles:user_id(username,display_name)","post_id","eq."+uuid(post),"order","created_at.asc","limit","50");}
    void comment(String post,String text)throws Exception{ensureCanPost();insert("comments",json("post_id",uuid(post),"user_id",uuid(userId()),"content",text));}
    JSONObject postDetail(String id)throws Exception{JSONArray rows=list("posts","select",POST_SELECT,"id","eq."+uuid(id),"visibility","in.(public,close_friends)","is_archived","eq.false","limit","1");if(rows.length()==0)throw new ApiError(404,"Post unavailable in native preview");return rows.getJSONObject(0);}
    JSONObject createPost(String caption,byte[] photo,String mime,String circle)throws Exception{
        if(circle!=null)throw new ApiError(403,"Use the dedicated authorized Circles composer.");
        ensureCanPost();
        if((caption==null||caption.trim().isEmpty())&&photo==null)throw new IllegalArgumentException("Write something or add a photo");
        if(caption!=null&&caption.length()>5000)throw new IllegalArgumentException("Caption exceeds 5,000 characters");
        String user=uuid(userId()),post=UUID.randomUUID().toString(),storagePath=null,mediaUrl=null;
        if(photo!=null){
            if(photo.length>20*1024*1024||!Arrays.asList("image/jpeg","image/png","image/webp","image/gif").contains(mime))throw new IllegalArgumentException("Choose a supported image under 20 MB");
            String ext=mime.substring(6).replace("jpeg","jpg");
            storagePath=user+"/"+UUID.randomUUID()+"."+ext;
            auth("POST","/storage/v1/object/post-media/"+storagePath,photo,mime,null);
            mediaUrl=BASE+"/storage/v1/object/public/post-media/"+storagePath;
        }
        boolean inserted=false;
        try{
            JSONObject row;
            if(circle!=null)row=insert("community_group_posts",json("id",post,"group_id",uuid(circle),"user_id",user,"caption",caption,"media_url",mediaUrl,"media_type",photo==null?null:"image"));
            else row=insert("posts",json("id",post,"user_id",user,"caption",caption,"visibility","public","media_url",mediaUrl,"media_type",photo==null?null:"image","is_reel",false));
            inserted=true;
            if(circle==null&&photo!=null)insert("post_media",json("post_id",post,"media_url",mediaUrl,"media_type","image","display_order",0));
            return row;
        }catch(Exception ex){
            if(inserted){try{delete(circle==null?"posts":"community_group_posts","id","eq."+post,"user_id","eq."+user);}catch(Exception rollback){throw new ApiError(500,"Post may be incomplete. Check your profile before retrying.");}}
            if(storagePath!=null)try{auth("DELETE","/storage/v1/object/post-media",bytes(json("prefixes",new JSONArray().put(storagePath))),"application/json",null);}catch(Exception ignored){}
            throw ex;
        }
    }
    static final class HttpsTransport implements Transport {
        public Reply execute(String method,String url,Map<String,String> headers,byte[] body)throws Exception{
            URL u=new URL(url);if(!"https".equals(u.getProtocol())||!new URL(BASE).getHost().equals(u.getHost()))throw new SecurityException("Unexpected API host");
            javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)u.openConnection();
            c.setRequestMethod(method);c.setConnectTimeout(12000);c.setReadTimeout(25000);c.setInstanceFollowRedirects(false);
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            try{if(body!=null){c.setDoOutput(true);c.setFixedLengthStreamingMode(body.length);try(OutputStream out=c.getOutputStream()){out.write(body);}}
                int status=c.getResponseCode();InputStream in=status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();
                if(in!=null)try(InputStream stream=in){byte[] b=new byte[8192];int n;while((n=stream.read(b))!=-1){if(out.size()+n>12*1024*1024)throw new IOException("Response too large");out.write(b,0,n);}}
                return new Reply(status,out.toString("UTF-8"));
            }finally{c.disconnect();}
        }
    }
}
