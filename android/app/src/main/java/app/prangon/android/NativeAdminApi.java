package app.prangon.android;

import org.json.*;
import java.util.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Admin operations are viewer-authenticated RPCs backed by live server checks.
 * No service credential, direct moderation writes or staff bypass to messages.
 * Every sensitive read rechecks the current account's admin role. */
final class NativeAdminApi {
    private final SupabaseApi api;
    static final String[] FILTERS={"all","verified","suspended","restricted"};
    static final String[] ROLES={"admin","moderator","advisor","support"};
    static final String[] ACTIONS={"warn","suspend","ban","unsuspend","disable_messaging","enable_messaging","disable_posting","enable_posting","disable_group_creation","enable_group_creation","remove_verification"};
    static final String[] SETTINGS={"maintenance_mode","messaging_enabled","posting_enabled","stories_enabled","calls_enabled"};
    NativeAdminApi(SupabaseApi api){this.api=api;}
    static String s(JSONObject o,String key){return o==null||o.isNull(key)?"":o.optString(key,"");}
    static String human(String raw){if(raw==null||raw.isEmpty())return "Unavailable";String x=raw.replace('_',' ');return x.substring(0,1).toUpperCase(Locale.ROOT)+x.substring(1);}
    static String name(JSONObject o){String n=s(o,"display_name");if(n.isEmpty())n=s(o,"username");return n.isEmpty()?"Prangon member":n;}
    private static byte[] bytes(JSONObject j){return j.toString().getBytes(StandardCharsets.UTF_8);}
    boolean isAdmin()throws Exception{
        if(!api.signedIn()||api.recoverySession())return false;
        String actor=SupabaseApi.uuid(api.userId());
        JSONArray rows=api.list("user_roles","select","user_id,role","user_id","eq."+actor,"role","eq.admin","limit","1");
        return actor.equals(api.userId())&&rows.length()==1&&actor.equals(s(rows.optJSONObject(0),"user_id"))&&"admin".equals(s(rows.optJSONObject(0),"role"));
    }
    private String requireAdmin()throws Exception{
        String actor=api.userId();if(!isAdmin()||!actor.equals(api.userId()))throw new SupabaseApi.ApiError(403,"Administrator required.");
        return actor;
    }
    private void same(String actor)throws Exception{if(!api.signedIn()||!actor.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Sign-in changed.");}
    private Object rpc(String name,JSONObject payload)throws Exception{
        String actor=requireAdmin();synchronized(api){same(actor);Object result=api.auth("POST","/rest/v1/rpc/"+name,bytes(payload),"application/json",null);same(actor);return result;}
    }
    private JSONObject objectRpc(String name,JSONObject payload)throws Exception{Object r=rpc(name,payload);if(!(r instanceof JSONObject))throw new SupabaseApi.ApiError(500,"Unexpected dashboard response.");return (JSONObject)r;}
    private JSONArray list(String table,String... query)throws Exception{String actor=requireAdmin();synchronized(api){same(actor);JSONArray result=api.list(table,query);same(actor);return result;}}
    private static String reason(String text,int max){String r=text==null?"":text.trim();if(r.length()<3||r.length()>max)throw new IllegalArgumentException("Enter a reason of 3–"+max+" characters.");return r;}
    private static void in(String value,String[] options){if(!Arrays.asList(options).contains(value))throw new IllegalArgumentException("Unsupported choice.");}
    JSONObject snapshot()throws Exception{return objectRpc("admin_operations_snapshot",new JSONObject());}
    JSONObject members(String search,String filter,int page)throws Exception{
        in(filter,FILTERS);String term=search==null?"":search.trim();if(term.length()>120)term=term.substring(0,120);
        return objectRpc("admin_member_directory",SupabaseApi.json("p_search",term,"p_filter",filter,"p_page",Math.max(0,page),"p_size",30));
    }
    JSONObject member(String id)throws Exception{return objectRpc("admin_member_directory",SupabaseApi.json("p_member_id",SupabaseApi.uuid(id)));}
    JSONArray roles(String id)throws Exception{return list("user_roles","select","role","user_id","eq."+SupabaseApi.uuid(id),"limit","30");}
    JSONArray audit(String member)throws Exception{
        if(member==null)return list("admin_logs","select","id,action_type,created_at,target_type,target_id","order","created_at.desc","limit","80");
        return list("admin_logs","select","id,action_type,created_at,target_type,target_id","target_type","eq.user","target_id","eq."+SupabaseApi.uuid(member),"order","created_at.desc","limit","12");
    }
    void accountAction(String target,String action,String text,Integer days)throws Exception{
        String id=SupabaseApi.uuid(target);if(id.equals(api.userId()))throw new IllegalArgumentException("You cannot moderate your own account.");in(action,ACTIONS);
        if("suspend".equals(action)&&(days==null||!Arrays.asList(1,3,7,14,30).contains(days)))throw new IllegalArgumentException("Choose a valid suspension duration.");
        rpc("admin_account_action",SupabaseApi.json("p_user_id",id,"p_action",action,"p_reason",reason(text,500),"p_days","suspend".equals(action)?days:null));
    }
    void changeRole(String target,String role,boolean add,String text)throws Exception{
        String id=SupabaseApi.uuid(target);if(id.equals(api.userId()))throw new IllegalArgumentException("You cannot change your own roles.");in(role,ROLES);
        rpc("admin_change_role",SupabaseApi.json("p_user_id",id,"p_role",role,"p_add",add,"p_reason",reason(text,500)));
    }
    JSONArray reports(String status)throws Exception{
        in(status,new String[]{"all","pending","reviewed","resolved","dismissed"});
        return queue("reports","id,report_type,status,created_at,updated_at",status);
    }
    JSONObject report(String id)throws Exception{return detail("reports","id,reporter_id,reported_user_id,reported_post_id,reported_comment_id,report_type,description,status,admin_notes,created_at,updated_at",id);}
    JSONObject reportedPublicPost(String id)throws Exception{
        JSONArray rows=list("posts","select","id,user_id,caption,media_type,created_at,profiles:profiles!posts_user_id_fkey!inner(account_type)","id","eq."+SupabaseApi.uuid(id),"profiles.account_type","eq.public","visibility","eq.public","is_archived","eq.false","circle_id","is.null","limit","1");
        return rows.length()==0?null:rows.getJSONObject(0);
    }
    void resolve(String id,String outcome,String notes)throws Exception{in(outcome,new String[]{"reviewed","resolved","dismissed"});rpc("admin_resolve_report",SupabaseApi.json("p_report_id",SupabaseApi.uuid(id),"p_status",outcome,"p_notes",reason(notes,500)));}
    JSONArray verification(String status)throws Exception{
        in(status,new String[]{"all","pending","approved","rejected"});
        return queue("verification_requests","id,user_id,status,created_at,profile:profiles!verification_requests_user_id_fkey(id,username,display_name,avatar_url,is_verified)",status);
    }
    JSONObject verificationDetail(String id)throws Exception{return detail("verification_requests","id,user_id,status,created_at,updated_at,full_name,id_document_url,admin_notes,profile:profiles!verification_requests_user_id_fkey(id,username,display_name,avatar_url,is_verified)",id);}
    void decideVerification(String id,boolean approve,String notes)throws Exception{
        // Server independently forbids deciding one's own request.
        JSONObject request=verificationDetail(id);if(api.userId().equals(s(request,"user_id")))throw new IllegalArgumentException("You cannot decide your own verification.");
        rpc("admin_process_verification",SupabaseApi.json("p_request_id",SupabaseApi.uuid(id),"p_approved",approve,"p_notes",reason(notes,500)));
    }
    JSONArray support(String status)throws Exception{
        in(status,new String[]{"all","active","open","in_progress","resolved","closed"});
        return queue("support_tickets","id,user_id,subject,category,status,created_at",status);
    }
    JSONObject ticket(String id)throws Exception{return detail("support_tickets","id,user_id,subject,description,category,status,admin_response,created_at,updated_at",id);}
    void respond(String id,String status,String message)throws Exception{
        in(status,new String[]{"in_progress","resolved","closed"});rpc("admin_respond_to_support",SupabaseApi.json("p_ticket_id",SupabaseApi.uuid(id),"p_status",status,"p_response",reason(message,2000)));
    }
    JSONArray settings()throws Exception{return list("app_settings","select","setting_key,setting_value,description,updated_at","setting_key","in.("+join(SETTINGS)+")","limit","10");}
    void setting(String key,boolean enabled,String text)throws Exception{in(key,SETTINGS);rpc("admin_set_operational_setting",SupabaseApi.json("p_key",key,"p_enabled",enabled,"p_reason",reason(text,500)));}
    private JSONArray queue(String table,String columns,String status)throws Exception{
        ArrayList<String> args=new ArrayList<>(Arrays.asList("select",columns,"order","created_at.desc","limit","80"));
        if(!"all".equals(status)){args.add("status");args.add("active".equals(status)?"in.(open,in_progress)":"eq."+status);}
        return list(table,args.toArray(new String[0]));
    }
    private JSONObject detail(String table,String columns,String id)throws Exception{JSONArray rows=list(table,"select",columns,"id","eq."+SupabaseApi.uuid(id),"limit","1");if(rows.length()!=1)throw new SupabaseApi.ApiError(404,"Record unavailable.");return rows.getJSONObject(0);}
    private static String join(String[] items){StringBuilder b=new StringBuilder();for(String x:items){if(b.length()>0)b.append(',');b.append(x);}return b.toString();}
    /** A verification submission stores a historical public-form URL for its
     * actually private bucket. Only sign the exact owner folder and same host.
     * Never render or hand the signed link to an external app. */
    URI verificationDocument(String requestId)throws Exception{
        String actor=requireAdmin();JSONObject request=verificationDetail(requestId);
        String owner=SupabaseApi.uuid(s(request,"user_id")),raw=s(request,"id_document_url");if(raw.isEmpty())throw new SupabaseApi.ApiError(404,"No document was submitted.");
        URI base=new URI(SupabaseApi.BASE),stored=new URI(raw);
        String prefix="/storage/v1/object/public/verification-documents/";
        if(!"https".equalsIgnoreCase(stored.getScheme())||!base.getHost().equals(stored.getHost())||(stored.getPort()!=-1&&stored.getPort()!=443)||stored.getUserInfo()!=null||stored.getRawQuery()!=null||stored.getRawFragment()!=null||stored.getPath()==null||!stored.getPath().startsWith(prefix))throw new SecurityException("Document location is not authorized.");
        String object=stored.getPath().substring(prefix.length());
        if(!object.matches(java.util.regex.Pattern.quote(owner)+"/[A-Za-z0-9_.-]{1,180}")||object.contains(".."))throw new SecurityException("Document location is not authorized.");
        Object result;synchronized(api){same(actor);result=api.auth("POST","/storage/v1/object/sign/verification-documents/"+object,bytes(SupabaseApi.json("expiresIn",60)),"application/json",null);same(actor);}
        if(!(result instanceof JSONObject))throw new SupabaseApi.ApiError(500,"Document link unavailable.");
        String path=s((JSONObject)result,"signedURL");if(path.isEmpty())path=s((JSONObject)result,"signedUrl");
        if(path.startsWith("/object/sign/"))path="/storage/v1"+path;
        URI signed=path.startsWith("/")?new URI(base.toString()+path):new URI(path);
        String expected="/storage/v1/object/sign/verification-documents/"+object;
        if(!"https".equalsIgnoreCase(signed.getScheme())||!base.getHost().equals(signed.getHost())||(signed.getPort()!=-1&&signed.getPort()!=443)||signed.getUserInfo()!=null||!expected.equals(signed.getPath())||signed.getRawQuery()==null)throw new SecurityException("Document link is not authorized.");
        return signed;
    }
}
