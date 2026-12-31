package app.prangon.android;
import org.json.*;import java.util.*;import java.io.*;import java.net.URLDecoder;import java.nio.file.Files;
public final class NativeContentApiTest {
 static final String U="11111111-1111-4111-8111-111111111111",V="22222222-2222-4222-8222-222222222222",P="33333333-3333-4333-8333-333333333333";
 static final class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static final class Req{String method,url,body;Map<String,String> headers;Req(String m,String u,Map<String,String> h,byte[] b)throws Exception{method=m;url=URLDecoder.decode(u,"UTF-8");headers=h;body=b==null?"":new String(b,"UTF-8");}}
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
 static boolean has(List<Req> calls,String method,String path){return calls.stream().anyMatch(r->r.method.equals(method)&&r.url.contains(path));}
 public static void main(String[] args)throws Exception{
   String marker=NativeContentApi.PRIVATE_BUCKET+"/"+V+"/post/"+P+"/demo.mp4";
   check(NativeContentApi.privateMarker(marker,V,"post",P),"valid exact owner marker");
   check(!NativeContentApi.privateMarker(marker,U,"post",P)&&!NativeContentApi.privateMarker(marker,V,"story",P)&&!NativeContentApi.privateMarker(marker,V,"post",U),"wrong owner/kind/content");
   check(!NativeContentApi.privateMarker(marker.replace("demo.mp4","../private.mp4"),V,"post",P)&&!NativeContentApi.privateMarker(marker.replace("demo.mp4","%2e%2e.mp4"),V,"post",P),"private traversal rejected");
   String publicUrl=SupabaseApi.BASE+"/storage/v1/object/public/post-media/"+V+"/demo.mp4";
   check(NativeContentApi.mediaAllowed(publicUrl,"public",V,"post",P)&&!NativeContentApi.mediaAllowed(publicUrl,"close_friends",V,"post",P),"no public fallback for close friends");
   check(!NativeContentApi.mediaAllowed(marker,"public",V,"post",P),"private marker cannot be public");
   List<Req> requests=new ArrayList<>();int[] mode={0};JSONObject[] inserted={null};boolean[] saved={false},reacted={false};
   SupabaseApi api=new SupabaseApi(new Store(),(m,u,h,b)->{
     Req q=new Req(m,u,h,b);requests.add(q);
     if(q.url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,NativeContentApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_in",3600,"user",NativeContentApi.json("id",U,"email","demo@example.invalid")).toString());
     check("Bearer fixture-token".equals(h.get("Authorization")),"viewer session required");
     if(q.url.contains("/storage/v1/object/sign/")){
       String tail=q.url.substring(q.url.indexOf("/storage/v1/object/sign/")+"/storage/v1".length());
       if(mode[0]==1)return new SupabaseApi.Reply(200,NativeContentApi.json("signedURL","https://evil.example"+tail+"?token=abcdef0123456789").toString());
       if(mode[0]==2)return new SupabaseApi.Reply(403,"{}");
       if(mode[0]==3)return new SupabaseApi.Reply(200,NativeContentApi.json("signedURL",tail.replace("demo.mp4","wrong.mp4")+"?token=abcdef0123456789").toString());
       return new SupabaseApi.Reply(200,NativeContentApi.json("signedURL",tail+"?token=abcdef0123456789").toString());
     }
     if(q.url.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(NativeContentApi.json("id",U,"is_suspended",false,"posting_disabled",mode[0]==9)).toString());
     if(m.equals("POST")&&q.url.contains("/storage/v1/object/"))return new SupabaseApi.Reply(200,"{}");
     if(m.equals("DELETE")&&q.url.contains("/storage/v1/object/"))return new SupabaseApi.Reply(200,"[]");
     if(m.equals("POST")&&(q.url.endsWith("/rest/v1/posts")||q.url.endsWith("/rest/v1/stories"))){JSONObject row=new JSONObject(q.body);inserted[0]=row;return new SupabaseApi.Reply(201,new JSONArray().put(row).toString());}
     if(m.equals("POST")&&q.url.endsWith("/rest/v1/post_media"))return new SupabaseApi.Reply(mode[0]==4?400:201,"{}");
     if(m.equals("DELETE")&&(q.url.contains("/posts?")||q.url.contains("/stories?"))){inserted[0]=null;return new SupabaseApi.Reply(204,"");}
     if(m.equals("GET")&&(q.url.contains("/posts?")||q.url.contains("/stories?")))return new SupabaseApi.Reply(200,inserted[0]==null?"[]":new JSONArray().put(inserted[0]).toString());
     if(q.url.contains("/saved_posts")){if(m.equals("GET"))return new SupabaseApi.Reply(200,saved[0]?new JSONArray().put(NativeContentApi.json("id",P)).toString():"[]");saved[0]=m.equals("POST");return new SupabaseApi.Reply(200,"{}");}
     if(q.url.contains("/story_reactions")){if(m.equals("GET"))return new SupabaseApi.Reply(200,reacted[0]?new JSONArray().put(NativeContentApi.json("reaction","❤️")).toString():"[]");reacted[0]=m.equals("POST");return new SupabaseApi.Reply(200,"{}");}
     return new SupabaseApi.Reply(200,"[]");
   });
   api.login("demo@example.invalid","fixture");
   String resolved=NativeContentApi.resolve(api,U,marker,"close_friends",V,"post",P);
   check(resolved.startsWith(SupabaseApi.BASE+"/storage/v1/object/sign/close-friends-media/"+V+"/post/"+P+"/demo.mp4?token="),"exact fresh signed URL");
   int count=requests.size();NativeContentApi.resolve(api,U,marker,"close_friends",V,"post",P);check(requests.size()==count+1,"fresh per-view authorization");
   for(int fail:new int[]{1,2,3}){mode[0]=fail;try{NativeContentApi.resolve(api,U,marker,"close_friends",V,"post",P);throw new AssertionError("invalid signed URL accepted");}catch(SupabaseApi.ApiError expected){}}
   mode[0]=0;count=requests.size();try{NativeContentApi.resolve(api,V,marker,"close_friends",V,"post",P);throw new AssertionError("cross-user sign");}catch(SupabaseApi.ApiError expected){}
   check(requests.size()==count,"wrong viewer causes no network");
   File photo=File.createTempFile("fixture","jpg"),other=File.createTempFile("fixture","png"),video=File.createTempFile("fixture","mp4");
   try{
     Files.write(photo.toPath(),new byte[]{1,2,3});Files.write(other.toPath(),new byte[]{4,5});Files.write(video.toPath(),new byte[]{9,8,7});
     NativeContentApi.Asset a=new NativeContentApi.Asset(photo,"image/jpeg","jpg",0),b=new NativeContentApi.Asset(other,"image/png","png",0),v=new NativeContentApi.Asset(video,"video/mp4","mp4",12000);
     count=requests.size();JSONObject out=NativeContentApi.publish(api,U,"post","close_friends","two photos",Arrays.asList(a,b));
     List<Req> section=requests.subList(count,requests.size());String id=out.getString("id");
     check("close_friends".equals(out.getString("visibility"))&&NativeContentApi.privateMarker(out.getString("media_url"),U,"post",id),"private post marker");
     check(section.stream().filter(q->q.method.equals("POST")&&q.url.contains("/storage/v1/object/close-friends-media/"+U+"/post/"+id+"/")).count()==2,"two actual private media uploads");
     check(section.stream().noneMatch(q->q.method.equals("POST")&&q.url.contains("/object/post-media/")),"never public upload for private");
     Req media=section.stream().filter(q->q.url.endsWith("/rest/v1/post_media")).findFirst().get();JSONArray mediaRows=new JSONArray(media.body);check(mediaRows.length()==2&&mediaRows.getJSONObject(0).getInt("display_order")==0&&mediaRows.getJSONObject(1).getInt("display_order")==1,"multi-photo order");
     count=requests.size();JSONObject story=NativeContentApi.publish(api,U,"story","close_friends","caption",Collections.singletonList(v));
     check(NativeContentApi.privateMarker(story.getString("media_url"),U,"story",story.getString("id"))&&story.getJSONObject("text_style").getJSONArray("texts").length()==1,"private video story and actual saved caption metadata");
     check(requests.subList(count,requests.size()).stream().noneMatch(q->q.url.contains("/object/stories/")),"no public story media for close friends");
     count=requests.size();JSONObject reel=NativeContentApi.publish(api,U,"reel","public","public reel",Collections.singletonList(v));
     check(reel.getBoolean("is_reel")&&NativeContentApi.publicUrl(reel.getString("media_url"),"post-media",U),"public reel shape");
     try{NativeContentApi.publish(api,U,"story","public","",Collections.singletonList(new NativeContentApi.Asset(video,"video/mp4","mp4",31000)));throw new AssertionError("story duration not rejected");}catch(IllegalArgumentException expected){}
     mode[0]=4;count=requests.size();try{NativeContentApi.publish(api,U,"post","close_friends","reject",Collections.singletonList(a));throw new AssertionError("media row failure");}catch(SupabaseApi.ApiError expected){}
     section=requests.subList(count,requests.size());check(has(section,"DELETE","/rest/v1/posts?")&&has(section,"DELETE","/storage/v1/object/close-friends-media"),"confirmed private rollback");check(!has(section,"DELETE","/storage/v1/object/post-media"),"never delete public bucket for private");
     mode[0]=9;count=requests.size();try{NativeContentApi.publish(api,U,"reel","public","",Collections.singletonList(v));throw new AssertionError("disabled posting accepted");}catch(SupabaseApi.ApiError expected){}
     check(!has(requests.subList(count,requests.size()),"POST","/storage/"),"posting gate before media");
     mode[0]=0;check(NativeContentApi.toggleSaved(api,U,P)&&!NativeContentApi.toggleSaved(api,U,P),"real bookmark toggle");check("❤️".equals(NativeContentApi.reactStory(api,U,P,"❤️"))&&"".equals(NativeContentApi.reactStory(api,U,P,"❤️")),"real story reaction toggle");
     JSONObject row=NativeContentApi.json("id",P,"user_id",V,"visibility","close_friends","media_url",marker,"media_type","video","post_media",new JSONArray().put(NativeContentApi.json("media_url",marker,"media_type","video","display_order",1)).put(NativeContentApi.json("media_url",publicUrl,"media_type","video","display_order",0)));
     check(NativeContentApi.postAssets(row).size()==1,"private carousel drops public fallback");
   }finally{photo.delete();other.delete();video.delete();}
   System.out.println("PASS: exact private marker path; signed URL host/path/token validation, viewer account check, no cache; private multi-photo uploads and order, private story/video + caption, public reel; duration and posting restrictions, rollback, actual bookmark/story reaction. No production calls.");
 }
}
