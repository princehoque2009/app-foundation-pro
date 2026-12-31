package app.prangon.android;
import org.json.*;
import java.nio.charset.StandardCharsets;
public final class NativeTurnTest{
 static final String A="11111111-1111-4111-8111-111111111111",B="22222222-2222-4222-8222-222222222222",CALL="33333333-3333-4333-8333-333333333333";
 static JSONObject j(Object... kv)throws Exception{return SupabaseApi.json(kv);}
 static void check(boolean value,String s){if(!value)throw new AssertionError(s);}
 static class Store implements SupabaseApi.Store{String saved;public String load(){return saved;}public void save(String s){saved=s;}public void clear(){saved=null;}}
 static JSONObject response(long now)throws Exception{return j("relayAvailable",true,"expiresAt",now+21720000L,"iceServers",new JSONArray().put(j("urls",new JSONArray().put("stun:stun.cloudflare.com:3478"))).put(j("urls",new JSONArray().put("turn:turn.cloudflare.com:3478?transport=udp").put("turns:turn.cloudflare.com:443?transport=tcp"),"username","synthetic","credential","ephemeral")));}
 public static void main(String[] args)throws Exception{
  long now=System.currentTimeMillis();NativeTurnConfig cfg=NativeTurnConfig.parse(response(now),now);check(cfg.relayAvailable&&cfg.servers.size()==2&&cfg.servers.get(1).credential.equals("ephemeral"),"valid relay config");check(!cfg.toString().contains("ephemeral")&&!cfg.servers.get(1).toString().contains("synthetic"),"redacted diagnostics");
  check(!NativeTurnConfig.parse(response(now-21730000L),now).relayAvailable,"expired config");check(!NativeTurnConfig.parse(j("relayAvailable",true,"expiresAt",now+21720000L,"iceServers",new JSONArray().put(j("urls","turn:evil.invalid:3478","username","u","credential","x"))),now).relayAvailable,"host allowlist");
  check(!NativeTurnConfig.parse(j("relayAvailable",false,"reason","not_configured"),now).relayAvailable,"unconfigured fallback");
  Store store=new Store();store.saved=j("access_token","mock-jwt","refresh_token","mock-refresh","expires_at",now/1000+10000,"user",j("id",A)).toString();
  final int[] count={0};SupabaseApi api=new SupabaseApi(store,(method,url,headers,body)->{check(method.equals("POST")&&url.endsWith("/functions/v1/turn-credentials"),"exact Edge endpoint");check(headers.get("Authorization").equals("Bearer mock-jwt"),"authenticated user JWT");JSONObject request=new JSONObject(new String(body,StandardCharsets.UTF_8));check(request.length()==2&&request.getString("callId").equals(CALL)&&request.getString("peerId").equals(B),"no actor or TTL supplied");count[0]++;return count[0]==1?new SupabaseApi.Reply(200,response(System.currentTimeMillis()).toString()):count[0]==2?new SupabaseApi.Reply(200,j("relayAvailable",false,"reason","not_configured").toString()):new SupabaseApi.Reply(429,"{}");});
  NativeCallApi callApi=new NativeCallApi(api);check(callApi.turnCredentials(CALL,B).relayAvailable,"Edge config accepted");check(callApi.turnCredentials(CALL,B).reason.equals("not_configured"),"fallback explicit");check(callApi.turnCredentials(CALL,B).reason.equals("rate_limited"),"rate-limit fallback");api.clear();try{callApi.turnCredentials(CALL,B);throw new AssertionError("signed-out request accepted");}catch(SupabaseApi.ApiError expected){}
  System.out.println("PASS native relay config, allowlist, TTL, diagnostics redaction, verified JWT request body, no-config/rate-limit fallback, signed-out rejected");
 }
}
