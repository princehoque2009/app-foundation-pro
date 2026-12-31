package app.prangon.android;

import org.json.*;
import java.util.*;
/** Viewer-scoped metadata search; never requests media URLs or private messages.
 * Actual visibility is enforced by the existing posts/profiles RLS. */
final class NativeSearchApi {
    private final SupabaseApi api;
    NativeSearchApi(SupabaseApi api){this.api=api;}
    static String term(String input){
        String raw=input==null?"":input.trim();
        // PostgREST grammar separators, wildcard operators, controls and escape
        // characters never reach filter syntax; letters incl Bengali supported.
        String s=raw.replaceFirst("^[@#]","").replaceAll("[^\\p{L}\\p{M}\\p{N} _.-]"," ").replaceAll("\\s+"," ").trim();
        return s.length()>100?s.substring(0,100):s;
    }
    JSONArray people(String input)throws Exception{
        String q=term(input);if(q.isEmpty())return new JSONArray();
        return api.list("profiles","select","id,username,display_name,avatar_url,is_verified,followers_count","or","(username.ilike.*"+q+"*,display_name.ilike.*"+q+"*)","limit","40");
    }
    JSONArray posts(String input,String filter)throws Exception{
        String q=term(input);if(q.isEmpty())return new JSONArray();
        if(!Arrays.asList("All","Photos","Videos","Reels","Text").contains(filter))throw new IllegalArgumentException("Unknown search filter.");
        // The legacy posts SELECT is broader than profile privacy. Restrict
        // public search server-side to public profiles, separately including
        // the viewer's own/followed authors and RLS-authorized Close Friends.
        String viewer=SupabaseApi.uuid(api.userId());
        LinkedHashMap<String,JSONObject> unique=new LinkedHashMap<>();
        ArrayList<String> publicQuery=postQuery(q,filter,true);publicQuery.addAll(Arrays.asList("visibility","eq.public","profiles.account_type","eq.public"));merge(unique,api.list("posts",publicQuery.toArray(new String[0])));
        if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");
        JSONArray edges=api.list("friendships","select","friend_id,profiles!friendships_friend_id_fkey!inner(account_type)","user_id","eq."+viewer,"profiles.account_type","eq.private","limit","1000");
        LinkedHashSet<String> ids=new LinkedHashSet<>();ids.add(viewer);for(int i=0;i<edges.length();i++){JSONObject e=edges.optJSONObject(i);if(e!=null)ids.add(SupabaseApi.uuid(e.getString("friend_id")));}
        // Split IDs to keep PostgREST request URLs below proxy limits. Search
        // results are capped; each page still uses server-side predicates.
        ArrayList<String> batch=new ArrayList<>();
        for(String id:ids){batch.add(id);if(batch.size()==80){if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");merge(unique,ownedQuery(q,filter,batch));batch.clear();}}
        if(!batch.isEmpty()){if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");merge(unique,ownedQuery(q,filter,batch));}
        if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");
        ArrayList<String> close=postQuery(q,filter,false);close.addAll(Arrays.asList("visibility","eq.close_friends"));merge(unique,api.list("posts",close.toArray(new String[0])));
        if(!viewer.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");
        ArrayList<JSONObject> ordered=new ArrayList<>(unique.values());Collections.sort(ordered,(a,b)->NativeAdminApi.s(b,"created_at").compareTo(NativeAdminApi.s(a,"created_at")));
        JSONArray results=new JSONArray();for(int i=0;i<Math.min(50,ordered.size());i++)results.put(ordered.get(i));return results;
    }
    private JSONArray ownedQuery(String q,String filter,List<String> owners)throws Exception{
        ArrayList<String> args=postQuery(q,filter,false);StringBuilder ids=new StringBuilder();for(String id:owners){if(ids.length()>0)ids.append(',');ids.append(id);}
        args.addAll(Arrays.asList("visibility","eq.public","user_id","in.("+ids+")"));return api.list("posts",args.toArray(new String[0]));
    }
    private ArrayList<String> postQuery(String q,String filter,boolean publicAuthor){
        String profile=publicAuthor?"profiles:profiles!posts_user_id_fkey!inner(id,username,display_name,is_verified,account_type)":"profiles:profiles!posts_user_id_fkey(id,username,display_name,is_verified)";
        ArrayList<String> args=new ArrayList<>(Arrays.asList("select","id,user_id,caption,media_type,is_reel,visibility,created_at,"+profile,"caption","ilike.*"+q+"*","is_archived","eq.false","circle_id","is.null","order","created_at.desc","limit","50"));
        if("Reels".equals(filter)){args.add("is_reel");args.add("eq.true");}
        if("Photos".equals(filter)||"Videos".equals(filter)){args.add("media_type");args.add("eq."+("Photos".equals(filter)?"image":"video"));args.add("is_reel");args.add("eq.false");}
        if("Text".equals(filter)){args.add("media_type");args.add("is.null");args.add("is_reel");args.add("eq.false");}
        return args;
    }
    private void merge(Map<String,JSONObject> out,JSONArray values)throws Exception{for(int i=0;i<values.length();i++){JSONObject row=values.getJSONObject(i);out.put(SupabaseApi.uuid(row.getString("id")),row);}}

}
