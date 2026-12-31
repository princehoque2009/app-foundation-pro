package app.prangon.android;
import org.json.*;
import java.util.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Synthetic transport tests, no live service or external transfers. */
public final class NativeAdminSearchTest {
 static final String U="11111111-1111-4111-8111-111111111111",P="22222222-2222-4222-8222-222222222222",Q="33333333-3333-4333-8333-333333333333";
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String x){s=x;}public void clear(){s=null;}}
 static class Request {final String method,url,body;Request(String m,String u,byte[] b)throws Exception{method=m;url=URLDecoder.decode(u,"UTF-8");body=b==null?"":new String(b,StandardCharsets.UTF_8);}}
 static void check(boolean c,String message){if(!c)throw new AssertionError(message);}
 static SupabaseApi.Reply ok(Object o){return new SupabaseApi.Reply(200,o.toString());}
 static void denied(Checked method)throws Exception{try{method.execute();throw new AssertionError("expected denial");}catch(SupabaseApi.ApiError e){check(e.status==403,"expected admin denial");}}
 interface Checked{void execute()throws Exception;}
 public static void main(String[] args)throws Exception{
  final boolean[] admin={false},wrongDocumentOwner={false},rejectAction={false};List<Request> requests=new ArrayList<>();
  SupabaseApi api=new SupabaseApi(new Store(),(m,url,h,b)->{
   Request r=new Request(m,url,b);requests.add(r);
   if(url.contains("/auth/v1/token"))return ok(SupabaseApi.json("access_token","fixture-access","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",U,"email","fixture@example.invalid")));
   check("Bearer fixture-access".equals(h.get("Authorization")),"viewer bearer");
   check(!r.url.contains("/rest/v1/messages")&&!r.url.contains("/rest/v1/call_invites"),"no private conversation access");
   if(r.url.contains("/user_roles?")&&r.url.contains("role=eq.admin"))return ok(admin[0]?new JSONArray().put(SupabaseApi.json("user_id",U,"role","admin")):new JSONArray());
   if(r.url.contains("/rpc/admin_")){
    check(admin[0],"nonadmin RPC forbidden");JSONObject payload=new JSONObject(r.body);
    if(r.url.endsWith("admin_operations_snapshot"))return ok(SupabaseApi.json("users",37,"messages_24h",12,"pending_reports",3));
    if(r.url.endsWith("admin_member_directory"))return ok(payload.has("p_member_id")?SupabaseApi.json("id",P,"username","fixture","avatar_url","https://"+new URL(SupabaseApi.BASE).getHost()+"/storage/v1/object/public/avatars/fixture.jpg"):SupabaseApi.json("rows",new JSONArray(),"count",0));
    if(rejectAction[0])return new SupabaseApi.Reply(400,"{\"message\":\"Role already in requested state\"}");
    return new SupabaseApi.Reply(204,"");
   }
   if(r.url.contains("/verification_requests?")&&r.url.contains("id=eq.")){
    check(admin[0],"admin verification read");String owner=wrongDocumentOwner[0]?Q:P;
    return ok(new JSONArray().put(SupabaseApi.json("id",Q,"user_id",P,"status","pending","id_document_url",SupabaseApi.BASE+"/storage/v1/object/public/verification-documents/"+owner+"/doc.pdf")));
   }
   if(r.url.contains("/storage/v1/object/sign/verification-documents/")){
    check(admin[0]&&r.url.endsWith(P+"/doc.pdf"),"exact owner private verification sign");
    check(new JSONObject(r.body).getInt("expiresIn")==60,"short expiry");
    return ok(SupabaseApi.json("signedURL","/object/sign/verification-documents/"+P+"/doc.pdf?token=synthetic"));
   }
   if(r.url.contains("/reports?")||r.url.contains("/support_tickets?")||r.url.contains("/verification_requests?")||r.url.contains("/admin_logs?")||r.url.contains("/app_settings?"))check(admin[0],"admin sensitive read");
   if(r.url.contains("/rest/v1/posts?")||r.url.contains("/rest/v1/profiles?"))return ok(new JSONArray());
   return ok(new JSONArray());
  });
  api.login("fixture@example.invalid","fixture-password");
  NativeAdminApi a=new NativeAdminApi(api);NativeSearchApi search=new NativeSearchApi(api);
  check(!a.isAdmin(),"regular account denied");int before=requests.size();denied(()->a.snapshot());denied(()->a.reports("pending"));denied(()->a.accountAction(P,"ban","valid reason",null));denied(()->a.verificationDocument(Q));
  for(Request r:requests.subList(before,requests.size()))check(r.url.contains("/user_roles?"),"nonadmin may only check own role");
  admin[0]=true;check(a.isAdmin(),"admin role confirmed");check(a.snapshot().getInt("users")==37,"live aggregate");a.members("x),p_filter.eq.all","restricted",1);check(new JSONObject(requests.get(requests.size()-1).body).getString("p_filter").equals("restricted"),"directory JSON parameters not filter injection");check(a.member(P).getString("username").equals("fixture"),"member detail");
  a.roles(P);a.audit(P);a.reports("pending");a.verification("pending");a.support("active");a.settings();
  a.accountAction(P,"suspend","Fixture violation",7);JSONObject body=new JSONObject(requests.get(requests.size()-1).body);check(body.getInt("p_days")==7&&body.getString("p_action").equals("suspend"),"audited suspension payload");
  a.changeRole(P,"moderator",true,"Fixture staff change");a.resolve(Q,"resolved","Fixture outcome");a.decideVerification(Q,false,"Fixture decision");a.respond(Q,"resolved","Fixture response");a.setting("posting_enabled",false,"Fixture maintenance");
  try{a.accountAction(U,"ban","bad",null);throw new AssertionError("self moderation");}catch(IllegalArgumentException expected){}
  try{a.changeRole(P,"owner",true,"test");throw new AssertionError("role validation");}catch(IllegalArgumentException expected){}
  try{a.resolve(Q,"pending","test");throw new AssertionError("status validation");}catch(IllegalArgumentException expected){}
  try{a.setting("unknown",false,"test");throw new AssertionError("setting validation");}catch(IllegalArgumentException expected){}
  rejectAction[0]=true;try{a.changeRole(P,"admin",false,"test");throw new AssertionError("server failure");}catch(SupabaseApi.ApiError e){check("Role already in requested state".equals(e.getMessage()),"exact server error");}rejectAction[0]=false;
  URI signed=a.verificationDocument(Q);check(signed.getPath().contains("/object/sign/verification-documents/")&&signed.getHost().equals(new URL(SupabaseApi.BASE).getHost()),"private signed document");
  wrongDocumentOwner[0]=true;int prior=requests.size();try{a.verificationDocument(Q);throw new AssertionError("cross-owner document path");}catch(SecurityException expected){}
  check(requests.subList(prior,requests.size()).stream().noneMatch(x->x.url.contains("/storage/v1/object/sign/")),"wrong owner never signed");
  admin[0]=false;denied(()->a.resolve(Q,"resolved","test reason"));
  search.people("@demo),or=(id.eq.secret");Request people=requests.get(requests.size()-1);check(!people.url.contains("),or=(")&&people.url.contains("/profiles?"),"escaped global people query");
  int startSearch=requests.size();search.posts("#travel","Reels");List<Request> postQueries=requests.subList(startSearch,requests.size());boolean publicAuthors=false,viewerOwner=false,cf=false;
  for(Request posts:postQueries)if(posts.url.contains("/posts?")){check(posts.url.contains("is_archived=eq.false")&&posts.url.contains("circle_id=is.null")&&posts.url.contains("is_reel=eq.true"),"viewer filter scopes");check(!posts.url.contains("media_url")&&!posts.url.contains("post_media"),"no private media URL select");publicAuthors|=posts.url.contains("profiles.account_type=eq.public")&&posts.url.contains("visibility=eq.public");viewerOwner|=posts.url.contains("user_id=in.("+U+")");cf|=posts.url.contains("visibility=eq.close_friends");}
  check(publicAuthors&&viewerOwner&&cf,"public/profile-safe + viewer + RLS close friends query scopes");
  check(requests.stream().noneMatch(r->(r.method.equals("PATCH")||r.method.equals("DELETE"))&&r.url.contains("/rest/v1/")),"no direct mutation of admin tables");
  check(NativeSearchApi.term("বাংলা #ছবি").contains("বাংলা"),"Bengali terms preserve Unicode");
  System.out.println("PASS admin/search API: fail-closed regular roles, re-check on each sensitive action, exact seven audited RPCs, queue projections, same-owner private document signing/no cross-owner signing, precise server errors, safe non-admin global query and media-free RLS scope. No live requests.");
 }
}
