package app.prangon.android;
import org.json.*;
import java.io.*;
import java.util.*;
import java.nio.file.*;
public final class MusicContractTest{
 static final String U="11111111-1111-4111-8111-111111111111";
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  JSONArray rows=new JSONArray(new String(Files.readAllBytes(Paths.get(args[0])),"UTF-8"));
  LinkedHashMap<String,NativeMusicCatalog.Track> tracks=NativeMusicCatalog.parse(rows);check(tracks.size()==8,"eight originals");
  NativeMusicCatalog.Track t=tracks.get("velvet-sky");
  check(t!=null&&t.file.equals("velvet-sky.mp3"),"bundled original");
  check(NativeMusicMetadata.noteId("prangon-music:velvet-sky").equals(t.id),"note wire");
  check(NativeMusicMetadata.noteId("Legacy title")==null&&NativeMusicMetadata.noteId("prangon-music:../evil")==null,"no old text/arbitrary file playback");
  NativeMusicCatalog.Selection chosen=new NativeMusicCatalog.Selection(t,100000,0.4f,6000);
  check(chosen.offsetMs==t.durationMs-6000&&Math.abs(chosen.volume-.4f)<.001,"offset bounded");
  check(chosen.fit(30000).offsetMs==0,"long video reclamps clip");
  JSONObject old=SupabaseApi.json("stickers",new JSONArray().put(SupabaseApi.json("id","old","emoji","✨")),"extra","preserved");
  JSONObject data=NativeMusicMetadata.mergeStickerData(old,chosen.wire(6000));check(data.getJSONArray("stickers").length()==1&&data.getString("extra").equals("preserved")&&data.getJSONObject("music").getString("id").equals(t.id),"existing sticker metadata preserved");
  for(JSONObject bad:new JSONObject[]{SupabaseApi.json("id","../track","offsetMs",1,"volume",1),SupabaseApi.json("id","velvet-sky","offsetMs",-1,"volume",1),SupabaseApi.json("id","velvet-sky","offsetMs",1.1,"volume",1),SupabaseApi.json("id","velvet-sky","offsetMs","0","volume",1),SupabaseApi.json("id","velvet-sky","offsetMs",0,"volume",2)})try{NativeMusicMetadata.safeWire(bad);throw new AssertionError("invalid clip accepted");}catch(IllegalArgumentException expected){}
  rows.put(SupabaseApi.json("id","evil","title","Fake","artist","Fake","category","X","file","../evil.mp3","durationMs",10000));check(NativeMusicCatalog.parse(rows).size()==8,"unsafe file rejected");
  List<String> calls=new ArrayList<>();JSONObject[] story={null},note={null};
  SupabaseApi api=new SupabaseApi(new Store(),(m,u,h,b)->{
    calls.add(m+" "+u);
    if(u.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","test","refresh_token","test","expires_in",3600,"user",SupabaseApi.json("id",U,"email","demo@example.invalid")).toString());
    check("Bearer test".equals(h.get("Authorization")),"viewer-scoped auth");
    if(u.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",U,"is_suspended",false,"posting_disabled",false)).toString());
    if(u.contains("/storage/v1/object/"))return new SupabaseApi.Reply(200,"{}");
    if(u.endsWith("/rest/v1/stories")&&m.equals("POST")){story[0]=new JSONObject(new String(b,"UTF-8"));return new SupabaseApi.Reply(201,new JSONArray().put(story[0]).toString());}
    if(u.contains("/rest/v1/user_notes?")&&m.equals("POST")){note[0]=new JSONObject(new String(b,"UTF-8"));return new SupabaseApi.Reply(201,new JSONArray().put(note[0]).toString());}
    return new SupabaseApi.Reply(200,"[]");
  });
  api.login("demo@example.invalid","fixture");File f=File.createTempFile("fixture",".jpg",new File(args[1]));try{Files.write(f.toPath(),new byte[]{1,2,3});
   NativeContentApi.Asset a=new NativeContentApi.Asset(f,"image/jpeg","jpg",0);
   JSONObject result=NativeContentApi.publish(api,U,"story","public","Caption stays",Collections.singletonList(a),chosen.wire(6000));
   check(result.getJSONObject("text_style").getJSONArray("texts").getJSONObject(0).getString("text").equals("Caption stays"),"native text overlay unchanged");
   JSONObject wire=result.getJSONObject("sticker_data").getJSONObject("music");
   check(wire.getString("id").equals(t.id)&&wire.getInt("offsetMs")==chosen.offsetMs&&Math.abs(wire.getDouble("volume")-.4)<.001,"actual story wire metadata");
   int before=calls.size();try{NativeContentApi.publish(api,U,"story","public","",Collections.singletonList(a),SupabaseApi.json("id","../../bad","offsetMs",0,"volume",1));throw new AssertionError("invalid music accepted");}catch(IllegalArgumentException expected){}
   check(calls.subList(before,calls.size()).stream().noneMatch(c->c.contains("/storage/")),"invalid metadata fails before media upload");
   NativeSocialExtras extras=new NativeSocialExtras(api);extras.saveNote("Hello","close_friends","",NativeMusicMetadata.noteValue(t.id));check(note[0].getString("music").equals("prangon-music:velvet-sky")&&note[0].getString("audience").equals("close_friends"),"actual note save preserves audience");
   extras.saveNote("Hello","followers","","Legacy title");check(note[0].getString("music").equals("Legacy title"),"legacy label preserved as text");
  }finally{f.delete();}
  System.out.println("PASS original music catalog/wire metadata, bounded offsets and volume, invalid path/type rejection, sticker + overlay preservation, actual mocked story/note payloads, private audience preserved. No production requests.");
 }
}
