package app.prangon.android;

import org.json.*;
import java.net.URLDecoder;
import java.util.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

public final class NativeMediaTest {
    static final String U="11111111-1111-4111-8111-111111111111";
    static final String V="22222222-2222-4222-8222-222222222222";
    static final String S="33333333-3333-4333-8333-333333333333";
    static final String R="44444444-4444-4444-8444-444444444444";
    static final String FUTURE="2099-01-01T00:00:00.123+00:00",PAST="2020-01-01T00:00:00Z";
    static String publicUrl(String bucket,String owner,String file){return SupabaseApi.BASE+"/storage/v1/object/public/"+bucket+"/"+owner+"/"+file;}
    static final class Store implements SupabaseApi.Store{
        String data; public String load(){return data;}public void save(String s){data=s;}public void clear(){data=null;}
    }
    static final class Request {
        final String method,url,body; final Map<String,String> headers;
        Request(String m,String u,Map<String,String> h,byte[] b)throws Exception{method=m;url=URLDecoder.decode(u,"UTF-8");headers=h;body=b==null?"":new String(b,"UTF-8");}
    }
    static JSONObject story(String visibility,String url,String expires,boolean archived)throws Exception{
        return SupabaseApi.json("id",S,"user_id",V,"media_url",url,"media_type","image","visibility",visibility,"created_at","2026-12-31T10:00:00Z","expires_at",expires,"is_archived",archived,"profiles",SupabaseApi.json("username","demo","display_name","Demo"));
    }
    static JSONObject reel(String visibility,String url,boolean isReel,boolean archived,String circle)throws Exception{
        return SupabaseApi.json("id",R,"user_id",V,"media_url",url,"media_type","video","visibility",visibility,"is_reel",isReel,"is_archived",archived,"circle_id",circle,"created_at","2026-12-31T10:00:00Z","likes_count",3,"comments_count",2,"profiles",SupabaseApi.json("username","demo"));
    }
    static void check(boolean condition,String detail){if(!condition)throw new AssertionError(detail);}
    public static void main(String[] args)throws Exception {
        String photo=publicUrl("stories",V,"picture.jpg"),video=publicUrl("post-media",V,"reel.mp4");
        check(NativeMedia.allowedPublicMedia(photo,"stories",V),"valid own path");
        check(NativeMedia.allowedPublicMedia(video,"post-media",V),"valid public reel");
        String[] denied={photo+"?token=secret",photo+"#fragment",photo.replace("/public/","/sign/"),photo.replace("/stories/","/close-friends-media/"),photo.replace(V,U),publicUrl("stories",V,"../x.jpg"),publicUrl("stories",V,"%2e%2e/x.jpg"),"https://evil.example/storage/v1/object/public/stories/"+V+"/x.jpg","http://"+new java.net.URI(SupabaseApi.BASE).getHost()+"/storage/v1/object/public/stories/"+V+"/x.jpg",photo.replace("https://","https://wronguser@")};
        for(String u:denied)check(!NativeMedia.allowedPublicMedia(u,"stories",V),"unsafe URL accepted: "+u);
        JSONArray stories=new JSONArray().put(story("\\x7075626c6963",photo,FUTURE,false)).put(story("public",photo,FUTURE,false))
           .put(story("close_friends",photo,FUTURE,false)).put(story("\\x636c6f73655f667269656e6473",photo,FUTURE,false))
           .put(story("followers",photo,FUTURE,false)).put(story("",photo,FUTURE,false)).put(story("public",photo,PAST,false))
           .put(story("public",photo,FUTURE,true)).put(story("public",publicUrl("stories",U,"wrong.jpg"),FUTURE,false))
           .put(story("public","close-friends-media/"+V+"/story/"+S+"/x.jpg",FUTURE,false));
        check(NativeMedia.filterStories(stories,System.currentTimeMillis()).size()==2,"Story audience/expiry/path guard");
        JSONObject fallback=reel("public","",true,false,null).put("post_media",new JSONArray().put(SupabaseApi.json("media_type","video","media_url",video)));
        JSONArray reels=new JSONArray().put(reel("public",video,true,false,null)).put(fallback)
            .put(reel("close_friends",video,true,false,null)).put(reel("public",video,false,false,null)).put(reel("public",video,true,true,null))
            .put(reel("public",video,true,false,S)).put(reel("public",publicUrl("post-media",U,"wrong.mp4"),true,false,null))
            .put(reel("public","close-friends-media/"+V+"/post/"+R+"/x.mp4",true,false,null));
        check(NativeMedia.filterReels(reels).size()==2,"Reel public-only/owner path guard");
        check(NativeMedia.parseTime(FUTURE)>System.currentTimeMillis()&&NativeMedia.parseTime(PAST)<System.currentTimeMillis(),"Timestamp parsing");
        try{NativeMedia.readBounded(new ByteArrayInputStream(new byte[11]),10);throw new AssertionError("size limit");}catch(IOException expected){}
        check(NativeMedia.readBounded(new ByteArrayInputStream(new byte[10]),10).length==10,"bounded reader");
        List<Request> calls=new ArrayList<>();AtomicInteger scenario=new AtomicInteger(0);
        AtomicBoolean disabled=new AtomicBoolean(false),failUpload=new AtomicBoolean(false);
        final JSONObject[] stored={null};
        SupabaseApi.Transport mock=(m,u,h,b)->{
            Request q=new Request(m,u,h,b);calls.add(q);
            check(q.url.startsWith(SupabaseApi.BASE+"/"),"Backend host");
            if(q.url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","demo-access","refresh_token","demo-refresh","expires_in",3600,"user",SupabaseApi.json("id",U,"email","example.invalid")).toString());
            check("Bearer demo-access".equals(h.get("Authorization")),"viewer auth absent");
            if(m.equals("GET")&&q.url.contains("/rest/v1/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",U,"is_suspended",false,"posting_disabled",disabled.get())).toString());
            if(m.equals("GET")&&q.url.contains("/rest/v1/stories?")){
                if(q.url.contains("id=eq.")){if(scenario.get()==3)return new SupabaseApi.Reply(503,"{}");return new SupabaseApi.Reply(200,stored[0]==null?"[]":new JSONArray().put(stored[0]).toString());}
                return new SupabaseApi.Reply(200,stories.toString());
            }
            if(m.equals("GET")&&q.url.contains("/rest/v1/posts?"))return new SupabaseApi.Reply(200,reels.toString());
            if(m.equals("POST")&&q.url.contains("/storage/v1/object/stories/"))return new SupabaseApi.Reply(failUpload.get()?503:200,"{}");
            if(m.equals("DELETE")&&q.url.endsWith("/storage/v1/object/stories"))return new SupabaseApi.Reply(200,"[]");
            if(m.equals("POST")&&q.url.endsWith("/rest/v1/stories")){
                JSONObject row=new JSONObject(q.body);
                if(scenario.get()==0){stored[0]=row;return new SupabaseApi.Reply(201,new JSONArray().put(row).toString());}
                if(scenario.get()==1){stored[0]=null;return new SupabaseApi.Reply(400,"{\"message\":\"fixture rejection\"}");}
                if(scenario.get()==2){stored[0]=row;return new SupabaseApi.Reply(503,"{}");}
                stored[0]=null;return new SupabaseApi.Reply(503,"{}");
            }
            return new SupabaseApi.Reply(200,"{}");
        };
        SupabaseApi api=new SupabaseApi(new Store(),mock);api.login("demo@example.invalid","fixture");
        check(NativeMedia.fetchStories(api).size()==2,"viewer scoped story request filter");
        Request storyReq=calls.get(calls.size()-1);
        check(storyReq.url.contains("visibility=eq.\\x7075626c6963")&&storyReq.url.contains("is_archived=eq.false")&&storyReq.url.contains("expires_at=gt."),"Story query filters");
        check(NativeMedia.fetchReels(api).size()==2,"Viewer-scoped reels request");
        Request reelReq=calls.get(calls.size()-1);check(reelReq.url.contains("visibility=eq.public")&&reelReq.url.contains("is_reel=eq.true")&&reelReq.url.contains("circle_id=is.null"),"Reel query scope");
        NativeMedia.recordStoryView(api,S,U);
        check(calls.get(calls.size()-2).url.contains("story_views?on_conflict=story_id,viewer_id")&&calls.get(calls.size()-2).body.contains(U),"view insert scoped to viewer");
        check(calls.get(calls.size()-1).url.endsWith("/rpc/increment_story_views"),"verified view RPC");
        int start=calls.size();
        JSONObject created=NativeMedia.createPublicPhotoStory(api,new byte[]{1,2,3},"image/png");
        check("public".equals(created.getString("visibility"))&&U.equals(created.getString("user_id"))&&NativeMedia.allowedPublicMedia(created.getString("media_url"),"stories",U),"public story persisted and owned");
        check(calls.subList(start,calls.size()).stream().anyMatch(q->q.method.equals("POST")&&q.url.contains("/storage/v1/object/stories/"+U+"/")&&"image/png".equals(q.headers.get("Content-Type"))),"real story upload");
        scenario.set(1);start=calls.size();
        try{NativeMedia.createPublicPhotoStory(api,new byte[]{1},"image/jpeg");throw new AssertionError("insert error");}catch(SupabaseApi.ApiError expected){}
        check(calls.subList(start,calls.size()).stream().anyMatch(q->q.method.equals("DELETE")&&q.url.endsWith("/storage/v1/object/stories")&&q.body.contains(U+"/")),"confirmed failed insert rollback");
        scenario.set(2);start=calls.size();
        NativeMedia.createPublicPhotoStory(api,new byte[]{1},"image/jpeg");
        check(calls.subList(start,calls.size()).stream().noneMatch(q->q.method.equals("DELETE")),"successful lost-response story must not delete");
        scenario.set(3);start=calls.size();
        try{NativeMedia.createPublicPhotoStory(api,new byte[]{1},"image/jpeg");throw new AssertionError("uncertain insert must report");}catch(SupabaseApi.ApiError e){check(e.getMessage().contains("Could not confirm"),"clear uncertainty");}
        check(calls.subList(start,calls.size()).stream().noneMatch(q->q.method.equals("DELETE")),"uncertain result must not delete possibly used photo");
        disabled.set(true);start=calls.size();
        try{NativeMedia.createPublicPhotoStory(api,new byte[]{1},"image/jpeg");throw new AssertionError("post disabled");}catch(SupabaseApi.ApiError e){check(e.status==403,"posting restriction gate");}
        check(calls.subList(start,calls.size()).stream().noneMatch(q->q.url.contains("/storage/v1/object/stories/")),"no upload when posting disabled");
        disabled.set(false);failUpload.set(true);start=calls.size();
        try{NativeMedia.createPublicPhotoStory(api,new byte[]{1},"image/jpeg");throw new AssertionError("upload failed");}catch(SupabaseApi.ApiError expected){}
        check(calls.subList(start,calls.size()).stream().noneMatch(q->q.method.equals("POST")&&q.url.endsWith("/rest/v1/stories")),"no row afterfailed upload");
        System.out.println("PASS: public active story and public noncircle reels filters, private/foreign/traversal URL denied, viewer bearer, story view upsert/RPC, real public photo/storage upload and record, posting permission gate, confirmed rollback and lost-response/uncertain-safe handling. No network/production calls.");
    }
}
