package app.prangon.android;
import org.json.*;import java.util.*;
class ExtrasTest{
 static final String U="11111111-1111-4111-8111-111111111111",F="22222222-2222-4222-8222-222222222222",N="33333333-3333-4333-8333-333333333333";
 static void check(boolean x,String m){if(!x)throw new AssertionError(m);}
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 public static void main(String[] args)throws Exception{
  Store store=new Store();List<String> calls=new ArrayList<>();
  SupabaseApi.Transport fake=(method,url,headers,body)->{
   String payload=body==null?"":new String(body,"UTF-8");calls.add(method+" "+url+" "+payload+" "+headers.get("Prefer"));
   if(url.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","a","refresh_token","r","expires_in",3600,"user",SupabaseApi.json("id",U)).toString());
   if(url.contains("/profiles?")&&method.equals("GET"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",U,"is_suspended",false,"posting_disabled",false)).toString());
   if(url.contains("/friendships?")&&method.equals("GET"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("friend_id",F)).toString());
   if(method.equals("POST"))return new SupabaseApi.Reply(201,new JSONArray().put(new JSONObject(payload)).toString());
   return new SupabaseApi.Reply(200,"[]");
  };
  SupabaseApi api=new SupabaseApi(store,fake);api.login("fixture@example.invalid","test");NativeSocialExtras extras=new NativeSocialExtras(api);
  check(extras.saveNote("Test note","close_friends",null,null).getString("audience").equals("close_friends"),"note audience");
  check(calls.stream().anyMatch(s->s.contains("user_notes?on_conflict=user_id")&&s.contains("merge-duplicates")&&s.contains("expires_at")),"note upsert");
  extras.deleteOwnNote();check(calls.stream().anyMatch(s->s.startsWith("DELETE")&&s.contains("/user_notes?")&&s.contains(U)),"own delete");
  extras.react(N,"❤️");check(calls.stream().anyMatch(s->s.contains("note_reactions?on_conflict=note_id%2Cuser_id")&&s.contains("merge-duplicates")),"reaction upsert");
  extras.react(N,null);check(calls.stream().anyMatch(s->s.startsWith("DELETE")&&s.contains("note_reactions")&&s.contains(U)),"reaction remove");
  extras.setCloseFriend(F,true);check(calls.stream().anyMatch(s->s.startsWith("POST")&&s.contains("/close_friends")&&s.contains(U)&&s.contains(F)),"close friend owner insert");
  extras.setCloseFriend(F,false);check(calls.stream().anyMatch(s->s.startsWith("DELETE")&&s.contains("close_friends")&&s.contains(U)&&s.contains(F)),"close friend owner delete");
  extras.activeNotes();check(calls.stream().anyMatch(s->s.contains("/user_notes?")&&s.contains("expires_at=gt.")&&s.contains("close_friends")),"active note RLS scope");
  try{extras.saveNote("test","invalid",null,null);throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{extras.setCloseFriend(U,true);throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("Native extras API mock PASS: own note upsert/expiry/audience/delete, reaction upsert/remove, active scope, close friends owner/eligibility/mutation filters, invalid audience/self-add rejection.");
 }
}
