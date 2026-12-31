package app.prangon.android;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** Existing participant-only call_invites / call_invite_ice protocol. No client
 * supplies actor IDs; no SDP/ICE/identities in logs. */
final class NativeCallApi {
    static final String SELECT="id,caller_id,receiver_id,conversation_id,call_type,status,offer,answer,created_at,updated_at,expires_at,duration";
    static final class Invite {
        final String id,caller,receiver,conversation,type,status,expires;final JSONObject offer,answer;
        Invite(JSONObject row){id=SupabaseApi.uuid(row.optString("id"));caller=SupabaseApi.uuid(row.optString("caller_id"));receiver=SupabaseApi.uuid(row.optString("receiver_id"));conversation=SupabaseApi.uuid(row.optString("conversation_id"));type=row.optString("call_type");status=row.optString("status");expires=row.optString("expires_at");offer=row.optJSONObject("offer");answer=row.optJSONObject("answer");if(caller.equals(receiver)||!Arrays.asList("audio","video").contains(type)||!Arrays.asList("ringing","accepted","rejected","ended","busy","expired").contains(status))throw new IllegalArgumentException("Invalid invite");}
        boolean active(){return ("ringing".equals(status)||"accepted".equals(status))&&expiryMillis(expires)>System.currentTimeMillis();}
        boolean incoming(String actor){return receiver.equals(actor)&&caller!=null&&"ringing".equals(status)&&active()&&validSdp(offer,"offer");}
        String other(String actor){if(actor.equals(caller))return receiver;if(actor.equals(receiver))return caller;throw new SecurityException("Not a call participant");}
    }
    static final class Ice {
        final String id,sender,mid,candidate;final int index;
        Ice(JSONObject row){id=SupabaseApi.uuid(row.optString("id"));sender=SupabaseApi.uuid(row.optString("sender_id"));JSONObject v=row.optJSONObject("candidate");if(v==null)throw new IllegalArgumentException();candidate=v.optString("candidate");mid=v.isNull("sdpMid")?null:v.optString("sdpMid",null);index=v.optInt("sdpMLineIndex",-1);if(!candidate.startsWith("candidate:")||candidate.length()>2048||index<0||index>256)throw new IllegalArgumentException("Invalid ICE");}
    }
    private final SupabaseApi api;private final String actor;
    NativeCallApi(SupabaseApi api){this.api=api;actor=SupabaseApi.uuid(api.userId());}
    String actor(){return actor;}
    String displayName(String id)throws Exception{check();JSONObject p=api.profile(SupabaseApi.uuid(id));check();String n=p.optString("display_name","");return n.isEmpty()?p.optString("username","Prangon member"):n;}
    private void check()throws Exception{if(!api.signedIn()||!actor.equals(api.userId()))throw new SupabaseApi.ApiError(401,"Session expired");}
    private Invite parse(JSONObject row)throws Exception{Invite invite=new Invite(row);invite.other(actor);check();return invite;}
    static boolean validSdp(JSONObject value,String type){return value!=null&&type.equals(value.optString("type"))&&value.optString("sdp").startsWith("v=0")&&value.optString("sdp").length()<=65536;}
    static JSONObject sdp(String type,String text)throws Exception{JSONObject row=SupabaseApi.json("type",type,"sdp",text);if(!validSdp(row,type)||!Arrays.asList("offer","answer").contains(type))throw new IllegalArgumentException("Invalid call description");return row;}
    private Invite rpc(String name,JSONObject payload)throws Exception{
        check();Object value=api.auth("POST","/rest/v1/rpc/"+name,payload.toString().getBytes(StandardCharsets.UTF_8),"application/json",null);check();
        JSONObject row=value instanceof JSONObject?(JSONObject)value:value instanceof JSONArray&&((JSONArray)value).length()==1?((JSONArray)value).getJSONObject(0):null;
        if(row==null)throw new SupabaseApi.ApiError(500,"Call response unavailable");return parse(row);
    }
    List<Invite> incoming()throws Exception{
        check();JSONArray rows=api.list("call_invites","select",SELECT,"receiver_id","eq."+actor,"status","eq.ringing","expires_at","gt."+utc(),"order","created_at.desc","limit","5");check();
        List<Invite> result=new ArrayList<>();for(int i=0;i<rows.length();i++){Invite row=parse(rows.getJSONObject(i));if(row.incoming(actor))result.add(row);}return result;
    }
    Invite get(String id)throws Exception{
        check();id=SupabaseApi.uuid(id);JSONArray rows=api.list("call_invites","select",SELECT,"id","eq."+id,"limit","1");check();if(rows.length()==0)return null;if(rows.length()!=1)throw new SupabaseApi.ApiError(500,"Unexpected call response");Invite invite=parse(rows.getJSONObject(0));if(!id.equals(invite.id))throw new SecurityException("Unexpected call");return invite;
    }
    NativeTurnConfig turnCredentials(String call,String peer)throws Exception{
        check();call=SupabaseApi.uuid(call);peer=SupabaseApi.uuid(peer);if(actor.equals(peer))throw new IllegalArgumentException("Invalid call peer");
        try{
            Object response=api.auth("POST","/functions/v1/turn-credentials",SupabaseApi.json("callId",call,"peerId",peer).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);
            check();return NativeTurnConfig.parse(response,System.currentTimeMillis());
        }catch(SupabaseApi.ApiError e){
            if(e.status==401)throw e;
            return NativeTurnConfig.fallback(e.status==403?"forbidden":e.status==429?"rate_limited":"unavailable");
        }catch(Exception e){check();return NativeTurnConfig.fallback("unavailable");}
    }
    Invite create(String id,String receiver,String conversation,String type,JSONObject offer)throws Exception{
        check();id=SupabaseApi.uuid(id);receiver=SupabaseApi.uuid(receiver);if(actor.equals(receiver)||!Arrays.asList("audio","video").contains(type)||!validSdp(offer,"offer"))throw new IllegalArgumentException("Invalid outgoing call");
        JSONObject payload=SupabaseApi.json("p_id",id,"p_receiver_id",receiver,"p_call_type",type,"p_offer",offer,"p_conversation_id",conversation==null?null:SupabaseApi.uuid(conversation));
        Invite result;
        try{result=rpc("create_call_invite",payload);}
        catch(Exception first){try{result=get(id);if(result==null||!result.active()||!validSdp(result.offer,"offer")||!offer.optString("sdp").equals(result.offer.optString("sdp")))throw first;}catch(Exception failed){throw first;}}
        if(!id.equals(result.id)||!actor.equals(result.caller)||!receiver.equals(result.receiver)||!type.equals(result.type))throw new SecurityException("Call confirmation mismatch");return result;
    }
    Invite accept(Invite invite,JSONObject answer)throws Exception{
        check();if(!invite.incoming(actor)||!validSdp(answer,"answer"))throw new SupabaseApi.ApiError(403,"Call no longer ringing");
        Invite result;try{result=rpc("transition_call_invite",SupabaseApi.json("p_id",invite.id,"p_status","accepted","p_answer",answer));}
        catch(Exception first){try{result=get(invite.id);if(result==null||!"accepted".equals(result.status)||!validSdp(result.answer,"answer")||!answer.optString("sdp").equals(result.answer.optString("sdp")))throw first;}catch(Exception failure){throw first;}}
        if(!invite.id.equals(result.id)||!"accepted".equals(result.status))throw new SupabaseApi.ApiError(403,"Call no longer ringing");return result;
    }
    void finish(String id,boolean decline,int duration)throws Exception{
        check();id=SupabaseApi.uuid(id);
        String status=decline?"rejected":"ended";Invite result=rpc("transition_call_invite",SupabaseApi.json("p_id",id,"p_status",status,"p_duration",Math.min(21600,Math.max(0,duration))));
        if(!id.equals(result.id)||("ringing".equals(result.status)||"accepted".equals(result.status)))throw new SupabaseApi.ApiError(500,"Call end not confirmed");
    }
    void sendIce(String id,String candidate,String mid,int index)throws Exception{
        check();if(candidate==null||!candidate.startsWith("candidate:")||candidate.length()>2048||index<0||index>256)throw new IllegalArgumentException("Invalid ICE");
        api.auth("POST","/rest/v1/rpc/add_call_invite_ice",SupabaseApi.json("p_call_id",SupabaseApi.uuid(id),"p_candidate",SupabaseApi.json("candidate",candidate,"sdpMid",mid,"sdpMLineIndex",index)).toString().getBytes(StandardCharsets.UTF_8),"application/json",null);check();
    }
    List<Ice> ice(String id,String other)throws Exception{
        check();id=SupabaseApi.uuid(id);other=SupabaseApi.uuid(other);if(other.equals(actor))throw new IllegalArgumentException();
        JSONArray rows=api.list("call_invite_ice","select","id,call_id,sender_id,candidate","call_id","eq."+id,"sender_id","eq."+other,"order","created_at.asc","limit","128");check();
        List<Ice> result=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(!id.equals(row.optString("call_id"))||!other.equals(row.optString("sender_id")))throw new SecurityException("Unexpected ICE row");try{result.add(new Ice(row));}catch(IllegalArgumentException ignored){}}return result;
    }
    static long expiryMillis(String stamp){
        if(stamp==null||stamp.isEmpty())return 0;
        try{String s=stamp.replaceFirst(" ","T").replaceFirst("\\.[0-9]+(?=Z|[+-]|$)","");if(s.endsWith("Z"))s=s.substring(0,s.length()-1)+"+0000";s=s.replaceFirst("([+-][0-9]{2}):([0-9]{2})$","$1$2");if(s.matches(".*[+-][0-9]{2}$"))s+="00";SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);f.setLenient(false);return f.parse(s).getTime();}catch(Exception e){return 0;}
    }
    private static String utc(){SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date());}
}
