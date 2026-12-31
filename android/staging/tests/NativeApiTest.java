package app.prangon.android;
import org.json.*;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
public final class NativeApiTest {
 static final String U="11111111-1111-4111-8111-111111111111", P="22222222-2222-4222-8222-222222222222", C="33333333-3333-4333-8333-333333333333";
 static final class Store implements SupabaseApi.Store {String s; public String load(){return s;}public void save(String v){s=v;}public void clear(){s=null;}}
 static final class Req {String method,url,body;Map<String,String> headers; Req(String m,String u,Map<String,String> h,byte[] b)throws Exception{method=m;url=u;headers=h;body=b==null?"":new String(b,"UTF-8");}}
 static void check(boolean x,String m){if(!x)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  Store store=new Store();List<Req> requests=new ArrayList<>();AtomicBoolean failMedia=new AtomicBoolean(false);AtomicBoolean suspended=new AtomicBoolean(false);
  SupabaseApi.Transport fake=(m,u,h,b)->{
   Req q=new Req(m,u,h,b);requests.add(q);
   check(u.startsWith(BackendConfig.URL+"/"),"invalid backend");
   check(h.get("apikey").equals(BackendConfig.PUBLISHABLE_KEY),"wrong public key");
   if(u.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-access","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",U,"email","fixture@example.invalid")).toString());
   check(h.get("Authorization").equals("Bearer fixture-access"),"missing session bearer");
   if(u.contains("/storage/v1/object/"))return new SupabaseApi.Reply(200,"{}");
   if(m.equals("POST")&&u.endsWith("/post_media")&&failMedia.get())return new SupabaseApi.Reply(400,"{\"message\":\"fixture media error\"}");
   if(m.equals("POST")){JSONObject obj=new JSONObject(q.body);obj.put("id",obj.optString("id",P));return new SupabaseApi.Reply(201,new JSONArray().put(obj).toString());}
   if(m.equals("GET")&&u.contains("/profiles?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",U,"is_suspended",suspended.get(),"posting_disabled",false)).toString());
   if(m.equals("GET")&&u.contains("/posts?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",P,"caption","Fixture")).toString());
   return new SupabaseApi.Reply(200,"[]");
  };
  SupabaseApi api=new SupabaseApi(store,fake);
  api.login("fixture@example.invalid","fixture-password");check(api.signedIn()&&api.userId().equals(U),"login/session");
  check(api.feed(null).length()==1,"feed");Req feed=requests.get(requests.size()-1);check(feed.url.contains("visibility=in.%28public%2Cclose_friends%29")&&feed.url.contains("circle_id=is.null"),"feed visibility");
  api.markRead(P);Req mark=requests.get(requests.size()-1);check(mark.method.equals("PATCH")&&mark.url.contains("user_id=eq."+U)&&mark.body.contains("true"),"own notification scope");
  try{api.createPost("private legacy path",new byte[]{1},"image/jpeg",C);throw new AssertionError("Legacy circle composer reachable");}catch(SupabaseApi.ApiError e){check(e.status==403,"legacy circle guard");}
  api.createPost("Photo fixture",new byte[]{1,2,3},"image/jpeg",null);
  check(requests.stream().anyMatch(r->r.url.contains("/storage/v1/object/post-media/"+U+"/")&&r.headers.get("Content-Type").equals("image/jpeg")),"photo upload path");
  check(requests.stream().anyMatch(r->r.url.endsWith("/post_media")&&r.body.contains("display_order")),"media row");
  int before=requests.size();failMedia.set(true);try{api.createPost("rollback fixture",new byte[]{1},"image/jpeg",null);throw new AssertionError("expected rollback");}catch(SupabaseApi.ApiError e){}
  check(requests.subList(before,requests.size()).stream().anyMatch(r->r.method.equals("DELETE")&&r.url.contains("/posts?")&&r.url.contains("user_id=eq."+U)),"post rollback");
  check(requests.subList(before,requests.size()).stream().anyMatch(r->r.method.equals("DELETE")&&r.url.contains("/storage/v1/object/post-media")),"media rollback");
  check(!SupabaseApi.activeSuspension(SupabaseApi.json("is_suspended",true,"suspended_until","2020-01-01T00:00:00.123+00:00")),"expired suspension should be allowed");
  check(SupabaseApi.activeSuspension(SupabaseApi.json("suspended_until",null)),"indefinite suspension");
  suspended.set(true);try{api.validateActiveAccount();throw new AssertionError("expected suspension denial");}catch(SupabaseApi.ApiError e){check(e.status==403,"suspension gate");}
  check(!api.signedIn()&&store.s==null,"suspended session cleared");
  suspended.set(false);api.login("fixture@example.invalid","fixture-password");api.logout();check(!api.signedIn()&&store.s==null,"logout clears store");
  System.out.println("Native API mocked transport PASS: password auth, session bearer, RLS-scoped public/Close Friends feed, notifications own-user read, legacy Circle path blocked, actual image/storage/post-media request contract, rollback and logout. No network or production writes.");
 }
}
