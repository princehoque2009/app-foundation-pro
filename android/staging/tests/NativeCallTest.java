package app.prangon.android;
import org.json.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class NativeCallTest{
 static final String A="11111111-1111-4111-8111-111111111111",B="22222222-2222-4222-8222-222222222222",C="33333333-3333-4333-8333-333333333333",ID="aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",CONV="bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",ICE="cccccccc-cccc-4ccc-8ccc-cccccccccccc";
 static JSONObject j(Object... kv)throws Exception{return SupabaseApi.json(kv);}
 static void check(boolean value,String s){if(!value)throw new AssertionError(s);}
 static class Store implements SupabaseApi.Store{String saved;public String load(){return saved;}public void save(String s){saved=s;}public void clear(){saved=null;}}
 static class Fake implements SupabaseApi.Transport{
  JSONObject row;String actor;int create=0,accept=0,ice=0,finish=0;boolean failCreate=false,failAccept=false,forged=false;
  Fake(String actor)throws Exception{this.actor=actor;}
  String past(){return "2000-01-01T00:00:00Z";}String future(){return "2099-01-01T00:00:00Z";}
  JSONObject ringing()throws Exception{return j("id",ID,"caller_id",A,"receiver_id",B,"conversation_id",CONV,"call_type","video","status","ringing","expires_at",future(),"offer",NativeCallApi.sdp("offer","v=0\r\ns=fixture-offer\r\n"),"answer",null);}
  SupabaseApi.Reply reply(Object val){return new SupabaseApi.Reply(200,val.toString());}
  public SupabaseApi.Reply execute(String method,String url,Map<String,String> headers,byte[] body)throws Exception{
   check(headers.get("Authorization").equals("Bearer mock-user"),"actual actor JWT only");String path=URI.create(url).getPath();
   if(method.equals("GET")&&path.endsWith("/call_invites")){if(row==null)return reply(new JSONArray());JSONObject copy=new JSONObject(row.toString());if(forged)copy.put("receiver_id",C);return reply(new JSONArray().put(copy));}
   if(method.equals("GET")&&path.endsWith("/call_invite_ice"))return reply(new JSONArray().put(j("id",ICE,"call_id",ID,"sender_id",actor.equals(A)?B:A,"candidate",j("candidate","candidate:1 1 UDP 1 192.0.2.10 12345 typ host","sdpMid","0","sdpMLineIndex",0))));
   if(method.equals("POST")&&path.endsWith("/create_call_invite")){JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));check(!req.has("caller_id")&&!req.has("p_caller_id"),"no caller spoof input");check(req.getString("p_receiver_id").equals(B)&&req.getString("p_id").equals(ID)&&req.getString("p_conversation_id").equals(CONV),"correct invite args");create++;row=ringing();row.put("offer",req.getJSONObject("p_offer"));if(failCreate){failCreate=false;throw new java.io.IOException("after commit");}return reply(new JSONArray().put(row));}
   if(method.equals("POST")&&path.endsWith("/transition_call_invite")){JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));check(req.getString("p_id").equals(ID)&&!req.has("actor"),"participant-derived transition");if(req.getString("p_status").equals("accepted")){check(actor.equals(B),"only receiver answer");accept++;row.put("status","accepted");row.put("answer",req.getJSONObject("p_answer"));if(failAccept){failAccept=false;throw new java.io.IOException("after commit");}}else{finish++;row.put("status",req.getString("p_status"));row.put("offer",JSONObject.NULL);row.put("answer",JSONObject.NULL);}return reply(row);}
   if(method.equals("POST")&&path.endsWith("/add_call_invite_ice")){JSONObject req=new JSONObject(new String(body,StandardCharsets.UTF_8));check(req.getString("p_call_id").equals(ID)&&!req.has("p_sender_id")&&req.getJSONObject("p_candidate").getString("candidate").startsWith("candidate:"),"ICE actor derived");ice++;return new SupabaseApi.Reply(200,"\""+ICE+"\"");}
   throw new AssertionError("Unexpected request");
  }
 }
 static NativeCallApi api(String actor,Fake fake)throws Exception{Store store=new Store();store.saved=j("access_token","mock-user","refresh_token","x","expires_at",System.currentTimeMillis()/1000+10000,"user",j("id",actor)).toString();return new NativeCallApi(new SupabaseApi(store,fake));}
 public static void main(String[] args)throws Exception{
  Fake caller=new Fake(A);NativeCallApi a=api(A,caller);caller.failCreate=true;NativeCallApi.Invite invite=a.create(ID,B,CONV,"video",NativeCallApi.sdp("offer","v=0\r\ns=fixture-offer\r\n"));check(invite.active()&&caller.create==1&&invite.caller.equals(A),"recover committed create without duplicate");
  check(a.incoming().isEmpty(),"caller cannot see own invite as incoming");a.sendIce(ID,"candidate:2 1 UDP 1 192.0.2.15 12344 typ host","0",0);check(caller.ice==1&&a.ice(ID,B).size()==1,"candidate exchange only explicit peer");
  Fake receiver=new Fake(B);receiver.row=new JSONObject(caller.row.toString());NativeCallApi b=api(B,receiver);check(b.incoming().size()==1,"receiver recovers incoming");receiver.failAccept=true;NativeCallApi.Invite accepted=b.accept(b.incoming().get(0),NativeCallApi.sdp("answer","v=0\r\ns=fixture-answer\r\n"));check(accepted.status.equals("accepted")&&receiver.accept==1,"recover committed answer");b.finish(ID,false,8);check(receiver.finish==1&&receiver.row.getString("status").equals("ended"),"verified hangup");
  Fake expired=new Fake(B);expired.row=expired.ringing();expired.row.put("expires_at",expired.past());NativeCallApi x=api(B,expired);check(x.incoming().isEmpty(),"expired invite never rings");
  Fake outsider=new Fake(C);outsider.row=outsider.ringing();NativeCallApi y=api(C,outsider);try{y.get(ID);throw new AssertionError("outsider invite accepted");}catch(SecurityException expected){}
  NativeCallState s=new NativeCallState();s.begin(false);s.ringing();s.accepted();check(s.phase()==NativeCallState.Phase.CONNECTING&&s.duration(50000)==0,"acceptance not media connected");s.peerConnected(1000);check(s.phase()==NativeCallState.Phase.CONNECTED&&s.duration(5000)==4,"actual peer connected timing");s.peerDisconnected();check(s.phase()==NativeCallState.Phase.RECONNECTING,"disconnection not connected");s.peerConnected(7000);check(s.duration(8000)==7,"recovery preserves elapsed");s.finish();s.idle();check(s.phase()==NativeCallState.Phase.IDLE&&s.duration(9000)==0,"clean session state");
  System.out.println("PASS private native call signaling RPC/ICE, receiver-only pending/expiry/outsider checks, committed create/answer recovery, verified end, actual peer connection state gating");
 }
}
