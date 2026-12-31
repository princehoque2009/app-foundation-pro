package app.prangon.android;
import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Same three functional feed modes as the web UI, with existing session and
 * viewer RLS. No fake ranking or private URL conversion. */
final class NativeFeedParity {
 static final int SIZE=12;
 static final class Page{final JSONArray posts;final String next;Page(JSONArray p,String n){posts=p;next=n;}}
 static Page load(SupabaseApi api,String mode,String cursor)throws Exception{
  if("foryou".equals(mode)){
   try{Object response=api.auth("POST","/functions/v1/personalized-feed",SupabaseApi.json("cursor",cursor,"limit",SIZE).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
    if(!(response instanceof JSONObject))throw new Exception("Ranking unavailable");JSONObject row=(JSONObject)response;JSONArray raw=row.optJSONArray("posts");if(raw==null)throw new Exception("Ranking unavailable");JSONArray safe=new JSONArray();for(int i=0;i<raw.length();i++){JSONObject p=raw.optJSONObject(i);if(p!=null&&!p.optBoolean("is_reel")&&!p.optBoolean("is_archived")&&p.isNull("circle_id")&&Arrays.asList("public","close_friends").contains(NativeContentApi.normalizeVisibility(NativeContentApi.str(p,"visibility"))))safe.put(p);}
    return new Page(safe,row.optBoolean("hasMore")&&!row.isNull("nextCursor")?row.optString("nextCursor"):null);
   }catch(Exception e){return chronological(api,null,null);}
  }
  if("friends".equals(mode)){String viewer=SupabaseApi.uuid(api.userId());JSONArray links=api.list("friendships","select","friend_id","user_id","eq."+viewer,"limit","2000");LinkedHashSet<String> ids=new LinkedHashSet<>();for(int i=0;i<links.length();i++)ids.add(SupabaseApi.uuid(links.getJSONObject(i).getString("friend_id")));if(ids.isEmpty())return new Page(new JSONArray(),null);
   ArrayList<String> group=new ArrayList<>();LinkedHashMap<String,JSONObject> all=new LinkedHashMap<>();for(String id:ids){group.add(id);if(group.size()==80){merge(all,chronological(api,cursor,group).posts);group.clear();}}if(!group.isEmpty())merge(all,chronological(api,cursor,group).posts);
   ArrayList<JSONObject> list=new ArrayList<>(all.values());Collections.sort(list,(a,b)->NativeContentApi.str(b,"created_at").compareTo(NativeContentApi.str(a,"created_at")));JSONArray page=new JSONArray();for(int i=0;i<Math.min(SIZE,list.size());i++)page.put(list.get(i));return new Page(page,next(page));
  }
  return chronological(api,cursor,null);
 }
 private static void merge(Map<String,JSONObject> out,JSONArray rows)throws Exception{for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);out.put(p.getString("id"),p);}}
 private static Page chronological(SupabaseApi api,String cursor,Collection<String> owners)throws Exception{
  ArrayList<String> q=new ArrayList<>(Arrays.asList("select",SupabaseApi.POST_SELECT,"is_reel","eq.false","is_archived","eq.false","circle_id","is.null","visibility","in.(public,close_friends)","order","created_at.desc","limit",String.valueOf(SIZE)));
  if(cursor!=null&&!cursor.isEmpty()){q.add("created_at");q.add("lt."+cursor);}if(owners!=null){StringBuilder ids=new StringBuilder();for(String id:owners){if(ids.length()>0)ids.append(',');ids.append(id);}q.add("user_id");q.add("in.("+ids+")");}
  JSONArray rows=api.list("posts",q.toArray(new String[0]));return new Page(rows,next(rows));
 }
 private static String next(JSONArray p)throws JSONException{return p.length()==SIZE?NativeContentApi.str(p.getJSONObject(p.length()-1),"created_at"):null;}
}
