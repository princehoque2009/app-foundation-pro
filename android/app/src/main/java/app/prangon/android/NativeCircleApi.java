package app.prangon.android;

import org.json.*;
import java.util.*;

/** Interest communities only; all requests use the signed-in user's bearer. */
final class NativeCircleApi {
    static final String[] CATEGORIES={"General","Technology","Education","Gaming","Business","Science","Lifestyle","Sports","Music","Art","Health","Travel"};
    static final String GROUP="id,name,description,category,privacy,logo_url,banner_url,created_by,members_count,posts_count,created_at";
    static final String POST="id,group_id,user_id,caption,media_url,media_type,created_at,likes_count,comments_count,is_pinned";
    static final String PROFILE="id,username,display_name,avatar_url,is_verified";
    final SupabaseApi api;
    private final boolean privateMediaReady;
    NativeCircleApi(SupabaseApi a){this(a,NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY);}
    NativeCircleApi(SupabaseApi a,boolean privateMediaReady){api=a;this.privateMediaReady=privateMediaReady;}
    static String id(String s){return SupabaseApi.uuid(s);}
    String me(){return id(api.userId());}
    static String eq(String s){return "eq."+id(s);}
    static String str(JSONObject j,String k){return j==null||j.isNull(k)?"":j.optString(k,"");}
    static boolean owner(JSONObject g,String user){return user.equals(str(g,"created_by"));}
    static boolean isPrivate(JSONObject g){return !"public".equals(str(g,"privacy"));}
    static boolean member(JSONObject g,String user,Map<String,String> roles){return owner(g,user)||roles.containsKey(str(g,"id"));}
    static String in(Collection<String> ids){StringBuilder b=new StringBuilder("in.(");for(String s:ids){if(b.length()>4)b.append(',');b.append(id(s));}return b.append(')').toString();}
    static String clean(String s,int max,String field,boolean required){s=s==null?"":s.trim();if((required&&s.isEmpty())||s.length()>max)throw new IllegalArgumentException(field+" must contain "+(required?"1–":"up to ")+max+" characters.");return s;}
    static JSONArray page(SupabaseApi api,String table,int offset,int size,String... query)throws Exception{
        ArrayList<String> q=new ArrayList<>(Arrays.asList(query));q.add("limit");q.add(String.valueOf(size));q.add("offset");q.add(String.valueOf(offset));
        return api.list(table,q.toArray(new String[0]));
    }
    static JSONArray all(SupabaseApi api,String table,String... pairs)throws Exception{
        JSONArray all=new JSONArray();
        for(int n=0;n<10;n++){JSONArray rows=page(api,table,n*100,100,pairs);for(int i=0;i<rows.length();i++)all.put(rows.getJSONObject(i));if(rows.length()<100)break;}
        return all;
    }
    Map<String,String> roles()throws Exception{
        Map<String,String> out=new HashMap<>();JSONArray rows=all(api,"community_group_members","select","group_id,role","user_id",eq(me()),"order","group_id.asc");
        for(int i=0;i<rows.length();i++){JSONObject j=rows.getJSONObject(i);out.put(id(j.getString("group_id")),str(j,"role"));}
        return out;
    }
    List<JSONObject> directory(Map<String,String> roles)throws Exception{
        JSONArray rows=all(api,"community_groups","select",GROUP,"order","created_at.desc,id.desc");ArrayList<JSONObject> out=new ArrayList<>();
        String user=me();for(int i=0;i<rows.length();i++){JSONObject g=rows.getJSONObject(i);if(!isPrivate(g)||member(g,user,roles))out.add(g);}return out;
    }
    JSONObject group(String circle)throws Exception{
        JSONArray rows=api.list("community_groups","select",GROUP,"id",eq(circle),"limit","1");
        if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"Circle unavailable, private, or deleted.");
        JSONObject g=rows.getJSONObject(0);if(isPrivate(g)&&!member(g,me(),roles()))throw new SupabaseApi.ApiError(403,"Invitation required.");
        return g;
    }
    JSONObject requireOwner(String c)throws Exception{JSONObject g=group(c);if(!owner(g,me()))throw new SupabaseApi.ApiError(403,"Only the circle owner can manage this circle.");return g;}
    JSONObject ownMembership(String c)throws Exception{JSONArray a=api.list("community_group_members","select","id,group_id,user_id,role","group_id",eq(c),"user_id",eq(me()),"limit","1");return a.length()==0?null:a.getJSONObject(0);}
    void join(String c)throws Exception{
        api.validateActiveAccount();JSONObject g=group(c);if(isPrivate(g))throw new SupabaseApi.ApiError(403,"Private circles require an invitation.");if(owner(g,me())||ownMembership(c)!=null)return;
        api.insert("community_group_members",SupabaseApi.json("group_id",id(c),"user_id",me(),"role","member"));
    }
    void leave(String c)throws Exception{
        JSONObject g=group(c);if(owner(g,me()))throw new SupabaseApi.ApiError(403,"Circle owners cannot leave their own circle.");
        confirmed("DELETE","community_group_members",null,"group_id",eq(c),"user_id",eq(me()));
    }
    static final class Photo {
        final byte[] data;final String mime;Photo(byte[] data,String mime){this.data=data;this.mime=mime;}
        void validate(){if(data==null||data.length==0||data.length>15*1024*1024||!Arrays.asList("image/jpeg","image/png","image/webp").contains(mime))throw new IllegalArgumentException("Choose JPG, PNG or WebP up to 15 MB.");}
    }
    static final class Uploaded {final String bucket,path;Uploaded(String b,String p){bucket=b;path=p;}}
    String upload(List<Uploaded> uploaded,String bucket,Photo photo,String user)throws Exception{
        if(photo==null)return null;photo.validate();String path=user+"/circles/"+UUID.randomUUID()+"."+photo.mime.substring(6).replace("jpeg","jpg");
        // Track before request so ambiguous timeouts also trigger cleanup of this unique path.
        uploaded.add(new Uploaded(bucket,path));
        api.auth("POST","/storage/v1/object/"+bucket+"/"+path,photo.data,photo.mime,null);
        return SupabaseApi.BASE+"/storage/v1/object/public/"+bucket+"/"+path;
    }
    void cleanup(List<Uploaded> uploaded)throws Exception{
        boolean failed=false;for(Uploaded u:uploaded)try{api.auth("DELETE","/storage/v1/object/"+u.bucket,SupabaseApi.json("prefixes",new JSONArray().put(u.path)).toString().getBytes("UTF-8"),"application/json",null);}catch(Exception ignored){failed=true;}
        if(failed)throw new SupabaseApi.ApiError(500,"Upload cleanup could not be confirmed. Contact support before retrying.");
    }
    static final class Created {final JSONObject circle;final String warning;Created(JSONObject c,String w){circle=c;warning=w;}}
    Created create(String name,String desc,String category,String privacy,Photo logo,Photo cover)throws Exception{
        name=clean(name,50,"Name",true);desc=clean(desc,200,"Description",false);
        if(!Arrays.asList(CATEGORIES).contains(category)||!Arrays.asList("private","public").contains(privacy))throw new IllegalArgumentException("Invalid category or privacy.");
        if("private".equals(privacy)&&(logo!=null||cover!=null))throw new IllegalArgumentException("Private circle cover and logo uploads are disabled; use a name and description.");
        if(logo!=null)logo.validate();if(cover!=null)cover.validate();api.ensureCanPost();
        String user=me(),circle=UUID.randomUUID().toString();ArrayList<Uploaded> uploads=new ArrayList<>();JSONObject saved;
        try{
            String l=upload(uploads,"avatars",logo,user),b=upload(uploads,"banners",cover,user);
            saved=SupabaseApi.json("id",circle,"name",name,"description",desc,"category",category,"privacy",privacy,"created_by",user,"logo_url",l,"banner_url",b);
        }catch(Exception e){cleanup(uploads);throw e;}
        try{saved=api.insert("community_groups",saved);}
        catch(Exception ex){
            // A timeout/representation failure may have committed. Verify by known id before deleting assets.
            JSONArray check;
            try{check=api.list("community_groups","select",GROUP,"id",eq(circle),"created_by",eq(user),"limit","1");}
            catch(Exception ambiguous){throw new SupabaseApi.ApiError(500,"Creation status could not be confirmed. Refresh Your circles before retrying; media has been retained.");}
            if(check.length()==0){cleanup(uploads);throw ex;}saved=check.getJSONObject(0);
        }
        try{if(ownMembership(circle)==null)api.insert("community_group_members",SupabaseApi.json("group_id",circle,"user_id",user,"role","admin"));}
        catch(Exception ex){try{if(ownMembership(circle)!=null)return new Created(saved,null);}catch(Exception ignored){}return new Created(saved,"Circle created; owner membership could not be confirmed. Open Manage to retry setup. Your circle and its images were kept.");}
        return new Created(saved,null);
    }
    void repairOwnerMembership(String c)throws Exception{requireOwner(c);if(ownMembership(c)==null)api.insert("community_group_members",SupabaseApi.json("group_id",id(c),"user_id",me(),"role","admin"));}
    void updateDetails(String c,String name,String desc,String category)throws Exception{
        requireOwner(c);if(!Arrays.asList(CATEGORIES).contains(category))throw new IllegalArgumentException("Invalid category.");
        confirmed("PATCH","community_groups",SupabaseApi.json("name",clean(name,50,"Name",true),"description",clean(desc,200,"Description",false),"category",category),"id",eq(c),"created_by",eq(me()));
    }
    JSONObject confirmed(String verb,String table,JSONObject data,String... filters)throws Exception{
        Object result=api.auth(verb,"/rest/v1/"+table+SupabaseApi.query(filters),data==null?null:data.toString().getBytes("UTF-8"),"application/json","return=representation");
        if(!(result instanceof JSONArray)||((JSONArray)result).length()!=1)throw new SupabaseApi.ApiError(403,"Change was not confirmed. Refresh and check your access.");
        return ((JSONArray)result).getJSONObject(0);
    }
    JSONArray invitations()throws Exception{
        JSONArray rows=all(api,"circle_invitations","select","id,circle_id,invited_by,status,created_at","invited_user_id",eq(me()),"status","eq.pending","order","created_at.desc,id.desc");
        if(rows.length()==0)return rows;
        // Optional narrowly scoped summary RPC after migration. No full group metadata
        // is queried for invitees and missing RPC leaves generic invitation labels.
        Object result;
        try{result=api.auth("POST","/rest/v1/rpc/get_my_circle_invitation_summaries","{}".getBytes("UTF-8"),"application/json",null);}
        catch(SupabaseApi.ApiError e){if(e.status==404||e.status==400)return rows;throw e;}
        if(result instanceof JSONArray){JSONArray a=(JSONArray)result;Map<String,JSONObject> summaries=new HashMap<>();
            for(int i=0;i<a.length();i++){JSONObject summary=a.getJSONObject(i);summaries.put(str(summary,"invitation_id"),summary);}
            for(int i=0;i<rows.length();i++){JSONObject inv=rows.getJSONObject(i),summary=summaries.get(str(inv,"id"));
                if(summary!=null&&str(inv,"circle_id").equals(str(summary,"circle_id")))inv.put("circle_name",str(summary,"circle_name"));
            }
        }
        return rows;
    }
    static String utcNow(){java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US);fmt.setTimeZone(TimeZone.getTimeZone("UTC"));return fmt.format(new Date());}
    void respond(String iid,boolean accept)throws Exception{
        JSONArray rows=api.list("circle_invitations","select","id,circle_id,invited_user_id,status","id",eq(iid),"invited_user_id",eq(me()),"status","eq.pending","limit","1");
        if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"No pending invitation.");
        String c=id(rows.getJSONObject(0).getString("circle_id"));
        if(accept){api.validateActiveAccount();if(ownMembership(c)==null)try{api.insert("community_group_members",SupabaseApi.json("group_id",c,"user_id",me(),"role","member"));}catch(Exception ex){if(ownMembership(c)==null)throw ex;}}
        confirmed("PATCH","circle_invitations",SupabaseApi.json("status",accept?"accepted":"declined","responded_at",utcNow()),"id",eq(iid),"invited_user_id",eq(me()),"status","eq.pending");
    }
    Map<String,JSONObject> profiles(Collection<String> ids)throws Exception{
        ArrayList<String> batch=new ArrayList<>(new LinkedHashSet<>(ids));Map<String,JSONObject> found=new HashMap<>();
        for(int i=0;i<batch.size();i+=50){JSONArray rows=api.list("profiles","select",PROFILE,"id",in(batch.subList(i,Math.min(i+50,batch.size()))),"limit","50");for(int n=0;n<rows.length();n++){JSONObject p=rows.getJSONObject(n);found.put(id(p.getString("id")),p);}}return found;
    }
    JSONArray members(String circle)throws Exception{
        group(circle);JSONArray rows=all(api,"community_group_members","select","id,group_id,user_id,role,joined_at","group_id",eq(circle),"order","joined_at.asc,id.asc");
        attachProfiles(rows);return rows;
    }
    void attachProfiles(JSONArray rows)throws Exception{
        Set<String> ids=new LinkedHashSet<>();for(int i=0;i<rows.length();i++)ids.add(id(rows.getJSONObject(i).getString("user_id")));
        Map<String,JSONObject> profiles=profiles(ids);for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);JSONObject p=profiles.get(r.getString("user_id"));if(p!=null)r.put("profiles",p);}
    }
    JSONObject target(String c,String mid)throws Exception{
        JSONObject g=requireOwner(c);JSONArray a=api.list("community_group_members","select","id,user_id,role","id",eq(mid),"group_id",eq(c),"limit","1");if(a.length()!=1)throw new SupabaseApi.ApiError(404,"Member unavailable.");JSONObject m=a.getJSONObject(0);if(owner(g,str(m,"user_id")))throw new SupabaseApi.ApiError(403,"Owner membership cannot be changed.");return m;
    }
    void setRole(String c,String mid,String role)throws Exception{
        if(!Arrays.asList("member","moderator","admin").contains(role))throw new IllegalArgumentException("Invalid role.");target(c,mid);confirmed("PATCH","community_group_members",SupabaseApi.json("role",role),"id",eq(mid),"group_id",eq(c));
    }
    void removeMember(String c,String mid)throws Exception{target(c,mid);confirmed("DELETE","community_group_members",null,"id",eq(mid),"group_id",eq(c));}
    JSONArray eligibleFriends(String c)throws Exception{
        requireOwner(c);Set<String> excluded=new HashSet<>(),ids=new LinkedHashSet<>();
        JSONArray members=members(c),inv=all(api,"circle_invitations","select","invited_user_id","circle_id",eq(c),"status","eq.pending","order","created_at.asc,id.asc");
        for(int i=0;i<members.length();i++)excluded.add(members.getJSONObject(i).getString("user_id"));for(int i=0;i<inv.length();i++)excluded.add(inv.getJSONObject(i).getString("invited_user_id"));
        JSONArray following=all(api,"friendships","select","friend_id","user_id",eq(me()),"order","friend_id.asc");for(int i=0;i<following.length();i++){String f=id(following.getJSONObject(i).getString("friend_id"));if(!excluded.contains(f)&&!f.equals(me()))ids.add(f);}
        JSONArray out=new JSONArray();for(JSONObject p:profiles(ids).values())out.put(p);return out;
    }
    void invite(String c,String user)throws Exception{requireOwner(c);boolean eligible=false;JSONArray choices=eligibleFriends(c);for(int i=0;i<choices.length();i++)if(user.equals(str(choices.getJSONObject(i),"id")))eligible=true;if(!eligible)throw new SupabaseApi.ApiError(403,"This person is not currently eligible for an invitation.");api.insert("circle_invitations",SupabaseApi.json("circle_id",id(c),"invited_user_id",id(user),"invited_by",me()));}
    Set<String> bookmarks()throws Exception{JSONArray a=all(api,"circle_post_bookmarks","select","post_id","user_id",eq(me()),"order","created_at.desc,post_id.asc");Set<String> s=new LinkedHashSet<>();for(int i=0;i<a.length();i++)s.add(id(a.getJSONObject(i).getString("post_id")));return s;}
    JSONArray posts(String circle)throws Exception{group(circle);JSONArray a=all(api,"community_group_posts","select",POST,"group_id",eq(circle),"order","created_at.desc,id.desc");attachProfiles(a);return a;}
    JSONArray feed(Collection<String> ids,boolean saved)throws Exception{
        Map<String,String> roles=roles();List<JSONObject> groups=directory(roles);Set<String> allowed=new HashSet<>();for(JSONObject g:groups)if(saved||member(g,me(),roles))allowed.add(str(g,"id"));
        JSONArray posts=new JSONArray();ArrayList<String> batch=new ArrayList<>(ids);
        for(int i=0;i<batch.size();i+=40){JSONArray rows=api.list("community_group_posts","select",POST,saved?"id":"group_id",in(batch.subList(i,Math.min(i+40,batch.size()))),"order","created_at.desc","limit","100");for(int n=0;n<rows.length();n++){JSONObject p=rows.getJSONObject(n);if(allowed.contains(str(p,"group_id")))posts.put(p);}}
        attachProfiles(posts);return posts;
    }
    JSONObject post(String c,String p)throws Exception{group(c);JSONArray a=api.list("community_group_posts","select",POST,"group_id",eq(c),"id",eq(p),"limit","1");if(a.length()!=1)throw new SupabaseApi.ApiError(404,"Post unavailable.");return a.getJSONObject(0);}
    void bookmark(String c,String p,boolean save)throws Exception{post(c,p);if(save)api.insert("circle_post_bookmarks",SupabaseApi.json("user_id",me(),"post_id",id(p)));else confirmed("DELETE","circle_post_bookmarks",null,"user_id",eq(me()),"post_id",eq(p));}
    void pin(String c,String p,boolean value)throws Exception{requireOwner(c);post(c,p);Object reply=api.auth("POST","/rest/v1/rpc/set_circle_post_pin",SupabaseApi.json("p_post_id",id(p),"p_pinned",value).toString().getBytes("UTF-8"),"application/json",null);if(!Boolean.TRUE.equals(reply))throw new SupabaseApi.ApiError(500,"Pin update could not be confirmed.");}
    void removePost(String c,String p)throws Exception{JSONObject row=post(c,p),g=group(c);if(!owner(g,me())&&!me().equals(str(row,"user_id")))throw new SupabaseApi.ApiError(403,"You cannot moderate this post.");confirmed("DELETE","community_group_posts",null,"id",eq(p),"group_id",eq(c));
        if(me().equals(str(row,"user_id"))&&privateReference(str(row,"media_url"))){
            String path=checkedPrivatePath(str(row,"media_url"),c,me(),p);
            try{cleanup(Collections.singletonList(new Uploaded(MEDIA_BUCKET,path)));}catch(Exception e){throw new SupabaseApi.ApiError(500,"Post removed, but private attachment cleanup could not be confirmed. Refresh before retrying.");}
        }
    }
    private static final String MEDIA_BUCKET="circle-media",MEDIA_PREFIX="circle-media:";
    static boolean privateReference(String value){return value!=null&&value.startsWith(MEDIA_PREFIX);}
    static String checkedPrivatePath(String value,String circle,String author,String post){
        String prefix=MEDIA_PREFIX+id(circle)+"/"+id(author)+"/"+id(post)+"/";
        if(value==null||!value.startsWith(prefix)||!value.substring(prefix.length()).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp|gif|mp4|webm)"))
            throw new IllegalArgumentException("Invalid private Circle media reference");
        return value.substring(MEDIA_PREFIX.length());
    }
    String signedMedia(JSONObject row)throws Exception{
        if(!privateMediaReady)throw new SupabaseApi.ApiError(403,"Private circle media requires the staged storage update.");
        String group=id(row.getString("group_id")),author=id(row.getString("user_id")),post=id(row.getString("id"));
        String path=checkedPrivatePath(str(row,"media_url"),group,author,post);
        JSONObject current=post(group,post);
        if(!str(row,"media_url").equals(str(current,"media_url")))throw new SupabaseApi.ApiError(404,"Attachment changed or unavailable.");
        Object reply=api.auth("POST","/storage/v1/object/sign/"+MEDIA_BUCKET+"/"+path,SupabaseApi.json("expiresIn",30).toString().getBytes("UTF-8"),"application/json",null);
        if(!(reply instanceof JSONObject))throw new SupabaseApi.ApiError(500,"Private media unavailable");
        String signed=((JSONObject)reply).optString("signedURL");
        // Storage sign response is usually /object/sign/...; accept only exact
        // same-origin signed-object path and a short-lived signed token.
        if(signed.startsWith("/object/sign/"))signed=SupabaseApi.BASE+"/storage/v1"+signed;
        else if(signed.startsWith("/storage/v1/object/sign/"))signed=SupabaseApi.BASE+signed;
        java.net.URL u=new java.net.URL(signed),base=new java.net.URL(SupabaseApi.BASE);
        if(!"https".equals(u.getProtocol())||!u.getHost().equals(base.getHost())||u.getPort()!=base.getPort()
            ||!u.getPath().equals("/storage/v1/object/sign/"+MEDIA_BUCKET+"/"+path)||u.getQuery()==null
            ||!u.getQuery().startsWith("token=")||u.getRef()!=null||u.getUserInfo()!=null)
            throw new SupabaseApi.ApiError(500,"Private media response invalid");
        return u.toString();
    }
    void publish(String c,String caption,Photo photo)throws Exception{
        JSONObject g=group(c);if(ownMembership(c)==null)throw new SupabaseApi.ApiError(403,"Join the circle or repair owner membership before posting.");
        caption=clean(caption,5000,"Post",photo==null);
        api.ensureCanPost();if(photo!=null)photo.validate();
        String user=me(),pid=UUID.randomUUID().toString();ArrayList<Uploaded> uploaded=new ArrayList<>();String media=null;
        boolean privateCircle=isPrivate(g);if(privateCircle&&photo!=null&&!privateMediaReady)throw new SupabaseApi.ApiError(403,"Private circle photos require the staged storage update.");
        try{
            if(photo!=null&&privateCircle){
                String path=id(c)+"/"+user+"/"+pid+"/"+UUID.randomUUID()+"."+photo.mime.substring(6).replace("jpeg","jpg");
                uploaded.add(new Uploaded(MEDIA_BUCKET,path));
                api.auth("POST","/storage/v1/object/"+MEDIA_BUCKET+"/"+path,photo.data,photo.mime,null);
                media=MEDIA_PREFIX+path;
            }else if(photo!=null){
                String path=user+"/circles/"+id(c)+"/"+pid+"/"+UUID.randomUUID()+"."+photo.mime.substring(6).replace("jpeg","jpg");
                uploaded.add(new Uploaded("post-media",path));
                api.auth("POST","/storage/v1/object/post-media/"+path,photo.data,photo.mime,null);
                media=SupabaseApi.BASE+"/storage/v1/object/public/post-media/"+path;
            }
            if(photo!=null&&isPrivate(group(c))!=privateCircle)throw new SupabaseApi.ApiError(403,"Circle visibility changed. Retry after refreshing.");
        }catch(Exception e){cleanup(uploaded);throw e;}
        try{api.insert("community_group_posts",SupabaseApi.json("id",pid,"group_id",id(c),"user_id",user,"caption",caption,"media_url",media,"media_type",photo==null?null:"image"));}
        catch(Exception ex){
            JSONArray check;try{check=api.list("community_group_posts","select","id","group_id",eq(c),"id",eq(pid),"user_id",eq(user),"limit","1");}
            catch(Exception ambiguous){throw new SupabaseApi.ApiError(500,"Post status is unclear. Refresh before retrying; media has been retained.");}
            if(check.length()==1)return;cleanup(uploaded);throw ex;
        }
    }
    boolean liked(String c,String p)throws Exception{post(c,p);return api.list("circle_post_likes","select","id","post_id",eq(p),"user_id",eq(me()),"limit","1").length()>0;}
    void like(String c,String p,boolean value)throws Exception{post(c,p);api.validateActiveAccount();if(value)api.insert("circle_post_likes",SupabaseApi.json("post_id",id(p),"user_id",me()));else confirmed("DELETE","circle_post_likes",null,"post_id",eq(p),"user_id",eq(me()));}
    JSONArray comments(String c,String p)throws Exception{post(c,p);JSONArray a=all(api,"circle_post_comments","select","id,user_id,content,created_at","post_id",eq(p),"order","created_at.asc,id.asc");attachProfiles(a);return a;}
    void comment(String c,String p,String s)throws Exception{post(c,p);api.ensureCanPost();api.insert("circle_post_comments",SupabaseApi.json("post_id",id(p),"user_id",me(),"content",clean(s,2000,"Comment",true)));}
}
