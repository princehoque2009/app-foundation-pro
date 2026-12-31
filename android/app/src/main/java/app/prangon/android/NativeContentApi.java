package app.prangon.android;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Viewer-scoped content operations matching the web schema and storage policy. */
final class NativeContentApi {
 static final String PUBLIC="public", CLOSE="close_friends", PRIVATE_BUCKET="close-friends-media";
 static final int MAX_FILES=10, MAX_FILE=50*1024*1024;
 static final int SIGNED_TTL=90;
 static final class Asset {
   final File file; final String mime, extension, kind; final long durationMs;
   Asset(File file,String mime,String ext,long duration){this.file=file;this.mime=mime;this.extension=ext;this.durationMs=duration;this.kind=mime!=null&&mime.startsWith("video/")?"video":"image";}
 }
 static final class Uploaded {
   final String bucket,path,url,kind;Uploaded(String b,String p,String u,String k){bucket=b;path=p;url=u;kind=k;}
 }
 static JSONObject json(Object... kv)throws JSONException{return SupabaseApi.json(kv);}
 static byte[] jsonBytes(JSONObject j){return j.toString().getBytes(StandardCharsets.UTF_8);}
 static void viewer(SupabaseApi api,String viewer)throws Exception{if(!SupabaseApi.uuid(viewer).equals(api.userId())||!api.signedIn())throw new SupabaseApi.ApiError(401,"Account changed. Sign in and try again.");}
 static boolean uuid(String id){try{SupabaseApi.uuid(id);return true;}catch(Exception ex){return false;}}
 static String str(JSONObject j,String key){return j==null||j.isNull(key)?"":j.optString(key,"");}
 static String normalizeVisibility(String value){
   if(PUBLIC.equals(value)||"\\x7075626c6963".equalsIgnoreCase(value))return PUBLIC;
   if(CLOSE.equals(value)||"\\x636c6f73655f667269656e6473".equalsIgnoreCase(value))return CLOSE;
   return "";
 }
 static boolean photoMime(String mime){return Arrays.asList("image/jpeg","image/png","image/webp","image/gif","image/heic","image/heif").contains(mime);}
 static boolean videoMime(String mime){return Arrays.asList("video/mp4","video/webm","video/quicktime","video/3gpp").contains(mime);}
 static String extension(String mime){switch(mime){case "image/jpeg":return "jpg";case "image/png":return "png";case "image/webp":return "webp";case "image/gif":return "gif";case "image/heic":return "heic";case "image/heif":return "heif";case "video/mp4":return "mp4";case "video/webm":return "webm";case "video/quicktime":return "mov";case "video/3gpp":return "3gp";default:throw new IllegalArgumentException("Unsupported media format");}}
 static boolean publicUrl(String url,String bucket,String owner){
   if(!uuid(owner)||!("stories".equals(bucket)||"post-media".equals(bucket)))return false;
   try{URI uri=new URI(url),base=new URI(SupabaseApi.BASE);if(!safeHost(uri,base)||uri.getRawQuery()!=null||uri.getRawFragment()!=null)return false;
    String prefix="/storage/v1/object/public/"+bucket+"/"+owner+"/";String path=uri.getRawPath();
    return path!=null&&path.startsWith(prefix)&&safePath(path.substring(prefix.length()));
   }catch(Exception ex){return false;}
 }
 static boolean safeHost(URI uri,URI base){return "https".equals(uri.getScheme())&&base.getHost().equals(uri.getHost())&&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443);}
 static boolean safePath(String path){if(path==null||path.isEmpty()||!path.matches("[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)*"))return false;for(String p:path.split("/"))if(".".equals(p)||"..".equals(p))return false;return true;}
 static boolean privateMarker(String marker,String owner,String kind,String id){
   if(!uuid(owner)||!uuid(id)||!("post".equals(kind)||"story".equals(kind)))return false;
   String prefix=PRIVATE_BUCKET+"/"+owner+"/"+kind+"/"+id+"/";
   return marker!=null&&marker.startsWith(prefix)&&safePath(marker.substring(prefix.length()))&&marker.substring(prefix.length()).indexOf('/')<0;
 }
 static boolean mediaAllowed(String value,String visibility,String owner,String kind,String id){
   String aud=normalizeVisibility(visibility);
   if(PUBLIC.equals(aud))return publicUrl(value,"story".equals(kind)?"stories":"post-media",owner);
   return NativeFeatures.CLOSE_FRIENDS_MEDIA_READY&&CLOSE.equals(aud)&&privateMarker(value,owner,kind,id);
 }
 /** Freshly sign only the exact row-owned private marker; never return public fallback. */
 static String resolve(SupabaseApi api,String viewer,String value,String visibility,String owner,String kind,String id)throws Exception{
   viewer(api,viewer);if(!mediaAllowed(value,visibility,owner,kind,id))throw new SupabaseApi.ApiError(403,"Media unavailable for this audience");
   if(PUBLIC.equals(normalizeVisibility(visibility)))return value;
   String path=value.substring((PRIVATE_BUCKET+"/").length());
   Object reply=api.auth("POST","/storage/v1/object/sign/"+PRIVATE_BUCKET+"/"+path,jsonBytes(json("expiresIn",SIGNED_TTL)),"application/json",null);
   viewer(api,viewer);
   if(!(reply instanceof JSONObject))throw new SupabaseApi.ApiError(403,"Private media unavailable");
   JSONObject j=(JSONObject)reply;String signed=str(j,"signedURL");if(signed.isEmpty())signed=str(j,"signedUrl");if(signed.isEmpty())throw new SupabaseApi.ApiError(403,"Private media unavailable");
   if(signed.startsWith("/object/sign/"))signed=SupabaseApi.BASE+"/storage/v1"+signed;
   else if(signed.startsWith("/storage/v1/object/sign/"))signed=SupabaseApi.BASE+signed;
   else if(signed.startsWith("object/sign/"))signed=SupabaseApi.BASE+"/storage/v1/"+signed;
   URI uri,base;try{uri=new URI(signed);base=new URI(SupabaseApi.BASE);}catch(Exception invalid){throw new SupabaseApi.ApiError(403,"Invalid private media authorization");}String expected="/storage/v1/object/sign/"+PRIVATE_BUCKET+"/"+path;
   if(!safeHost(uri,base)||!expected.equals(uri.getRawPath())||uri.getRawFragment()!=null||uri.getRawQuery()==null||!uri.getRawQuery().startsWith("token=")||uri.getRawQuery().length()<15||uri.getRawQuery().contains("&"))
      throw new SupabaseApi.ApiError(403,"Invalid private media authorization");
   return signed;
 }
 static List<JSONObject> listRows(SupabaseApi api,String mode)throws Exception{
   String viewer=api.userId();viewer(api,viewer);JSONArray rows;
   if("story".equals(mode)){
     String select="id,user_id,media_url,media_type,created_at,expires_at,is_archived,visibility,text_overlay,text_style,sticker_data,filter_name,profiles:user_id(username,display_name)";
     // Exact bytea values, two independent RLS-scoped requests. No broad/private fallback.
     JSONArray all=new JSONArray();
     for(String vis:new String[]{"\\x7075626c6963","\\x636c6f73655f667269656e6473"}){
       viewer(api,viewer);JSONArray part=api.list("stories","select",select,"visibility","eq."+vis,"is_archived","eq.false","expires_at","gt."+NativeMedia.isoNow(),"order","created_at.desc","limit","70");
       for(int i=0;i<part.length();i++)all.put(part.get(i));
     }rows=all;
   }else{
     rows=api.list("posts","select",SupabaseApi.POST_SELECT+",is_reel,is_archived,circle_id","is_reel","eq.true","is_archived","eq.false","circle_id","is.null","visibility","in.(public,close_friends)","order","created_at.desc","limit","40");
   }
   viewer(api,viewer);List<JSONObject> out=new ArrayList<>();Set<String> seen=new HashSet<>();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&seen.add(str(r,"id")))out.add(r);}
   out.sort((a,b)->str(b,"created_at").compareTo(str(a,"created_at")));return out;
 }
 static JSONObject post(SupabaseApi api,String id)throws Exception{
   JSONArray rows=api.list("posts","select",SupabaseApi.POST_SELECT+",is_reel,is_archived,circle_id","id","eq."+SupabaseApi.uuid(id),"is_archived","eq.false","circle_id","is.null","visibility","in.(public,close_friends)","limit","1");
   if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"Post unavailable");JSONObject r=rows.getJSONObject(0);
   if(normalizeVisibility(str(r,"visibility")).isEmpty()||!r.has("is_archived")||r.optBoolean("is_archived",true)||!r.has("circle_id")||!r.isNull("circle_id"))throw new SupabaseApi.ApiError(404,"Post unavailable");return r;
 }
 static List<JSONObject> postAssets(JSONObject row){
   List<JSONObject> list=new ArrayList<>();String owner=str(row,"user_id"),id=str(row,"id"),aud=str(row,"visibility");
   JSONArray media=row.optJSONArray("post_media");
   if(media!=null)for(int i=0;i<media.length();i++){JSONObject m=media.optJSONObject(i);String type=str(m,"media_type");if(("image".equals(type)||"video".equals(type))&&mediaAllowed(str(m,"media_url"),aud,owner,"post",id))list.add(m);}
   list.sort((a,b)->Integer.compare(a.optInt("display_order",0),b.optInt("display_order",0)));
   String type=str(row,"media_type"),url=str(row,"media_url");
   if(list.isEmpty()&&("image".equals(type)||"video".equals(type))&&mediaAllowed(url,aud,owner,"post",id))try{list.add(json("media_url",url,"media_type",type,"display_order",0));}catch(Exception ignored){}
   return list;
 }
 static boolean saved(SupabaseApi api,String viewer,String post)throws Exception{viewer(api,viewer);return api.list("saved_posts","select","id","user_id","eq."+viewer,"post_id","eq."+SupabaseApi.uuid(post),"limit","1").length()>0;}
 static boolean toggleSaved(SupabaseApi api,String viewer,String post)throws Exception{
   viewer(api,viewer);post=SupabaseApi.uuid(post);
   if(saved(api,viewer,post)){api.delete("saved_posts","user_id","eq."+viewer,"post_id","eq."+post);return false;}
   api.auth("POST","/rest/v1/saved_posts?on_conflict=user_id%2Cpost_id",jsonBytes(json("user_id",viewer,"post_id",post)),"application/json","resolution=ignore-duplicates,return=minimal");return true;
 }
 static String storyReaction(SupabaseApi api,String viewer,String story)throws Exception{
   viewer(api,viewer);JSONArray rows=api.list("story_reactions","select","reaction","user_id","eq."+viewer,"story_id","eq."+SupabaseApi.uuid(story),"limit","1");return rows.length()==0?"":str(rows.optJSONObject(0),"reaction");
 }
 static String reactStory(SupabaseApi api,String viewer,String story,String emoji)throws Exception{
   viewer(api,viewer);story=SupabaseApi.uuid(story);if(!Arrays.asList("❤️","😂","🔥","😮","😢","👏").contains(emoji))throw new IllegalArgumentException("Unsupported reaction");
   if(emoji.equals(storyReaction(api,viewer,story))){api.delete("story_reactions","story_id","eq."+story,"user_id","eq."+viewer);return "";}
   api.auth("POST","/rest/v1/story_reactions?on_conflict=story_id%2Cuser_id",jsonBytes(json("story_id",story,"user_id",viewer,"reaction",emoji)),"application/json","resolution=merge-duplicates,return=minimal");return emoji;
 }
 static JSONObject publish(SupabaseApi api,String viewer,String mode,String audience,String caption,List<Asset> assets)throws Exception{
   return publish(api,viewer,mode,audience,caption,assets,null);
 }
 static JSONObject publish(SupabaseApi api,String viewer,String mode,String audience,String caption,List<Asset> assets,JSONObject storyMusic)throws Exception{
   viewer(api,viewer);api.ensureCanPost();viewer(api,viewer);
   if(!Arrays.asList("post","story","reel").contains(mode)||!Arrays.asList(PUBLIC,CLOSE).contains(audience))throw new IllegalArgumentException("Choose a supported content type and audience");
   boolean story="story".equals(mode),reel="reel".equals(mode),restricted=CLOSE.equals(audience);if(restricted&&!NativeFeatures.CLOSE_FRIENDS_MEDIA_READY)throw new SupabaseApi.ApiError(403,"Close Friends media is not configured.");caption=caption==null?"":caption.trim();
   if(caption.length()>5000||assets==null||assets.size()>MAX_FILES)throw new IllegalArgumentException("Keep captions under 5000 characters and at most 10 files");
   if(story&&assets.size()!=1)throw new IllegalArgumentException("Choose one photo or video for a story");
   if(reel&&(assets.size()!=1||!"video".equals(assets.get(0).kind)))throw new IllegalArgumentException("A reel needs one video");
   if(!story&&!reel&&caption.isEmpty()&&assets.isEmpty())throw new IllegalArgumentException("Write something or select media");
   for(Asset a:assets){if(a==null||a.file==null||!a.file.isFile()||a.file.length()<=0||a.file.length()>MAX_FILE||(!photoMime(a.mime)&&!videoMime(a.mime)))throw new IllegalArgumentException("Each supported media file must be 50 MB or less");
     if(story&&"video".equals(a.kind)&&(a.durationMs<=0||a.durationMs>30_000))throw new IllegalArgumentException("Story videos must be 30 seconds or less. Trim before sharing.");}
   if(storyMusic!=null&&!story)throw new IllegalArgumentException("Music is available for Stories only.");
   JSONObject safeMusic=NativeMusicMetadata.safeWire(storyMusic);
   String id=UUID.randomUUID().toString(),kind=story?"story":"post";
   ArrayList<Uploaded> uploaded=new ArrayList<>();boolean inserted=false,uncertain=false;String table=story?"stories":"posts";
   try{
     for(Asset a:assets){
       viewer(api,viewer);String bucket=restricted?PRIVATE_BUCKET:story?"stories":"post-media";
       String path=viewer+"/"+(restricted?kind+"/"+id+"/":"")+UUID.randomUUID()+"."+extension(a.mime);
       String url=restricted?bucket+"/"+path:SupabaseApi.BASE+"/storage/v1/object/public/"+bucket+"/"+path;
       Uploaded asset=new Uploaded(bucket,path,url,a.kind);uploaded.add(asset);
       byte[] payload=readFile(a.file,MAX_FILE);api.auth("POST","/storage/v1/object/"+bucket+"/"+path,payload,a.mime,null);
     }
     viewer(api,viewer);Uploaded first=uploaded.isEmpty()?null:uploaded.get(0);
     JSONObject row=story?json("id",id,"user_id",viewer,"media_url",first.url,"media_type",first.kind,"visibility",audience)
       :json("id",id,"user_id",viewer,"caption",caption,"visibility",audience,"is_reel",reel,"media_url",first==null?null:first.url,"media_type",first==null?null:first.kind);
     if(story&&!caption.isEmpty()){
       // Native video/photo story captions use the same real saved overlay fields as the web viewer.
       JSONObject overlay=json("id",UUID.randomUUID().toString(),"text",caption,"x",50,"y",82,"color","#FFFFFF","fontStyle","modern","fontSize",22,"bold",true,"italic",false);
       row.put("text_overlay",caption);row.put("text_style",json("texts",new JSONArray().put(overlay),"drawings",new JSONArray()));
     }
     if(story&&safeMusic!=null)row.put("sticker_data",NativeMusicMetadata.mergeStickerData(row.optJSONObject("sticker_data"),safeMusic));
     JSONObject result;
     try{result=api.insert(table,row);inserted=true;}
     catch(Exception insertError){
       try{viewer(api,viewer);JSONArray found=api.list(table,"select","id,user_id,media_url","id","eq."+id,"user_id","eq."+viewer,"limit","1");
         if(found.length()==1&&id.equals(str(found.getJSONObject(0),"id"))&&viewer.equals(str(found.getJSONObject(0),"user_id"))){result=found.getJSONObject(0);inserted=true;}
         else throw insertError;
       }catch(Exception check){if(check==insertError)throw insertError;uncertain=true;throw new SupabaseApi.ApiError(500,"Could not confirm the post. Check your content before retrying.");}
     }
     if(!story&&!uploaded.isEmpty()){
       JSONArray mediaRows=new JSONArray();for(int i=0;i<uploaded.size();i++){Uploaded m=uploaded.get(i);mediaRows.put(json("post_id",id,"media_url",m.url,"media_type",m.kind,"display_order",i));}
       viewer(api,viewer);api.auth("POST","/rest/v1/post_media",mediaRows.toString().getBytes(StandardCharsets.UTF_8),"application/json","return=minimal");
     }
     return result;
   }catch(Exception ex){
     if(uncertain)throw ex;
     if(inserted){
       try{viewer(api,viewer);api.delete(table,"id","eq."+id,"user_id","eq."+viewer);
         JSONArray found=api.list(table,"select","id","id","eq."+id,"user_id","eq."+viewer,"limit","1");if(found.length()>0)throw new IOException("Rollback not confirmed");
       }catch(Exception e){throw new SupabaseApi.ApiError(500,"Content may have been saved incompletely. Check your content before retrying.");}
     }
     if(viewer.equals(api.userId()))for(Uploaded m:uploaded)try{if(m.path.startsWith(viewer+"/"))api.auth("DELETE","/storage/v1/object/"+m.bucket,jsonBytes(json("prefixes",new JSONArray().put(m.path))),"application/json",null);}catch(Exception ignored){}
     throw ex;
   }
 }
 static byte[] readFile(File file,int max)throws IOException{
   long size=file.length();if(size<=0||size>max)throw new IOException("Media exceeds the supported size");byte[] bytes=new byte[(int)size];
   try(InputStream stream=new FileInputStream(file)){int offset=0,n;while(offset<bytes.length&&(n=stream.read(bytes,offset,bytes.length-offset))>0)offset+=n;if(offset!=bytes.length||stream.read()!=-1)throw new IOException("File changed while reading");}
   return bytes;
 }
}
