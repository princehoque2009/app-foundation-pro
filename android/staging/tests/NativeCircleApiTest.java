package app.prangon.android;
import java.util.*;
import org.json.*;

public final class NativeCircleApiTest {
 static final String ME="11111111-1111-4111-8111-111111111111", OWNER="22222222-2222-4222-8222-222222222222",
 PUBLIC="33333333-3333-4333-8333-333333333333", PRIVATE="44444444-4444-4444-8444-444444444444",
 MINE="55555555-5555-4555-8555-555555555555", POST="66666666-6666-4666-8666-666666666666",
 MEMBER="77777777-7777-4777-8777-777777777777", INVITE="88888888-8888-4888-8888-888888888888";
 static class Store implements SupabaseApi.Store{String s;public String load(){return s;}public void save(String s){this.s=s;}public void clear(){s=null;}}
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static JSONObject j(Object... kv)throws Exception{return SupabaseApi.json(kv);}
 static SupabaseApi.Reply reply(Object o){return new SupabaseApi.Reply(200,o.toString());}
 static class Fixture implements SupabaseApi.Transport {
  List<String> req=new ArrayList<>();Map<String,JSONObject> groups=new LinkedHashMap<>();Set<String> membership=new HashSet<>();boolean failCreate,ambiguousCreate,failCover,failMember,failPost,badSignedHost;String lastCreated;JSONObject lastGroup,signedPost;
  Fixture()throws Exception{groups.put(PUBLIC,j("id",PUBLIC,"privacy","public","created_by",OWNER,"name","Open"));groups.put(PRIVATE,j("id",PRIVATE,"privacy","private","created_by",OWNER,"name","Secret"));groups.put(MINE,j("id",MINE,"privacy","public","created_by",ME,"name","My circle"));}
  String find(String url,String key)throws Exception{String raw=url.substring(url.indexOf('?')+1);for(String pair:raw.split("&")){String[] kv=pair.split("=",2);if(kv.length==2&&kv[0].equals(key))return java.net.URLDecoder.decode(kv[1],"UTF-8").replaceFirst("^eq\\.","");}return "";}
  public SupabaseApi.Reply execute(String m,String url,Map<String,String> headers,byte[] bytes)throws Exception{
   String b=bytes==null?"":new String(bytes,"UTF-8");req.add(m+" "+url+" "+b);check(url.startsWith(SupabaseApi.BASE+"/"),"wrong host");
   if(url.contains("/auth/v1/token"))return reply(j("access_token","test","refresh_token","refresh","expires_in",3600,"user",j("id",ME)));
   check("Bearer test".equals(headers.get("Authorization")),"missing bearer");
   if(url.contains("/storage/v1/object/sign/circle-media/")){String path=url.substring(url.indexOf("/storage/v1/object/sign/")+11);return reply(j("signedURL",badSignedHost?"https://evil.invalid/storage/v1"+path+"?token=fixture":path+"?token=fixture"));}
   if(url.contains("/storage/v1/object/")){if(m.equals("POST")&&url.contains("/banners/")&&failCover)return new SupabaseApi.Reply(400,"{\"message\":\"cover rejected\"}");return reply(j());}
   if(url.contains("/profiles?"))return reply(new JSONArray().put(j("id",ME,"is_suspended",false,"posting_disabled",false,"username","fixture")));
   if(url.contains("/rpc/get_my_circle_invitation_summaries"))return reply(new JSONArray().put(j("invitation_id",INVITE,"circle_id",PRIVATE,"circle_name","Invited secret")));
   if(url.contains("/rpc/set_circle_post_pin"))return new SupabaseApi.Reply(200,"true");
   if(url.contains("/community_groups")){
    if(m.equals("GET")){String id=find(url,"id");if(id.isEmpty())return reply(new JSONArray(groups.values()));JSONObject g=groups.get(id);return reply(g==null?new JSONArray():new JSONArray().put(g));}
    if(m.equals("POST")){JSONObject g=new JSONObject(b);lastCreated=g.getString("id");lastGroup=g;if(failCreate)return new SupabaseApi.Reply(400,"{\"message\":\"group rejected\"}");groups.put(lastCreated,g);if(ambiguousCreate)throw new java.io.IOException("timeout after commit");return reply(new JSONArray().put(g));}
    if(m.equals("PATCH"))return reply(new JSONArray().put(j("id",find(url,"id"))));
   }
   if(url.contains("/community_group_members")){
    if(m.equals("GET")){String id=find(url,"group_id");JSONArray a=new JSONArray();if(find(url,"id").equals(MEMBER))return reply(a.put(j("id",MEMBER,"role","member","user_id",OWNER)));
      if(find(url,"id").equals(ME))return reply(a.put(j("id",ME,"role","admin","user_id",ME)));
      if(id.isEmpty()){for(String g:membership)a.put(j("group_id",g,"id",MEMBER,"user_id",ME,"role","member"));}else if(membership.contains(id))a.put(j("group_id",id,"id",MEMBER,"user_id",ME,"role","member"));return reply(a);}
    if(m.equals("POST")){JSONObject r=new JSONObject(b);if(failMember)return new SupabaseApi.Reply(400,"{\"message\":\"membership failed\"}");membership.add(r.getString("group_id"));return reply(new JSONArray().put(r.put("id",MEMBER)));}
    if(m.equals("PATCH"))return reply(new JSONArray().put(j("id",MEMBER)));
    if(m.equals("DELETE")){membership.remove(find(url,"group_id"));return reply(new JSONArray().put(j("id",MEMBER)));}
   }
   if(url.contains("/circle_invitations")){if(m.equals("GET"))return reply(new JSONArray().put(j("id",INVITE,"circle_id",PRIVATE,"invited_user_id",ME,"status","pending","invited_by",OWNER)));return reply(new JSONArray().put(j("id",INVITE)));}
   if(url.contains("/community_group_posts")&&m.equals("GET")){if(failPost)return reply(new JSONArray());if(signedPost!=null&&find(url,"id").equals(POST))return reply(new JSONArray().put(signedPost));return reply(new JSONArray().put(j("id",POST,"group_id",find(url,"group_id"),"user_id",OWNER,"caption","post","is_pinned",false)));}
   if(url.endsWith("/community_group_posts")&&m.equals("POST")&&failPost)return new SupabaseApi.Reply(400,"{\"message\":\"post rejected\"}");
   if(url.contains("/circle_post_bookmarks")&&m.equals("GET"))return reply(new JSONArray());
   if(m.equals("POST"))return reply(new JSONArray().put(new JSONObject(b).put("id",POST)));
   if(m.equals("PATCH")||m.equals("DELETE"))return reply(new JSONArray().put(j("id",POST)));
   return reply(new JSONArray());
  }
 }
 interface Work{void run()throws Exception;}
 static void denial(Work work,String name)throws Exception{try{work.run();throw new AssertionError("Expected denial: "+name);}catch(SupabaseApi.ApiError|IllegalArgumentException ok){}}
 static boolean has(List<String> req,String text){for(String s:req)if(s.contains(text))return true;return false;}
 public static void main(String[] args)throws Exception{
  Fixture f=new Fixture();SupabaseApi a=new SupabaseApi(new Store(),f);a.login("fixture@example.invalid","password");NativeCircleApi s=new NativeCircleApi(a,true);
  List<JSONObject> dirs=s.directory(s.roles());check(dirs.size()==2,"private outsider excluded even if fixture returns it");
  check(s.invitations().getJSONObject(0).getString("circle_name").equals("Invited secret"),"invitee metadata only through scoped RPC");
  denial(()->s.group(PRIVATE),"invitee must not open private circle before joining");
  denial(()->s.posts(PRIVATE),"invitee must not read posts before joining");
  int n=f.req.size();denial(()->s.join(PRIVATE),"private self-join");check(!has(f.req.subList(n,f.req.size()),"POST "+SupabaseApi.BASE+"/rest/v1/community_group_members"),"no unauthorized join write");
  s.join(PUBLIC);check(f.membership.contains(PUBLIC),"public membership inserted");check(has(f.req,"\"role\":\"member\""),"member role scoped");
  s.leave(PUBLIC);check(!f.membership.contains(PUBLIC),"leave confirmed");denial(()->s.leave(MINE),"owner cannot leave");
  s.respond(INVITE,true);check(f.membership.contains(PRIVATE),"pending invitation accepted");check(s.directory(s.roles()).size()==3,"private member sees private circle");check(s.group(PRIVATE).getString("id").equals(PRIVATE)&&s.posts(PRIVATE).length()==1,"regular private member metadata and posts");
  n=f.req.size();denial(()->s.create("No image leakage","","Science","private",new NativeCircleApi.Photo(new byte[]{1},"image/png"),null),"private logo upload");
  check(!has(f.req.subList(n,f.req.size()),"/storage/"),"no private storage call");
  n=f.req.size();denial(()->new NativeCircleApi(a).publish(PRIVATE,"blocked",new NativeCircleApi.Photo(new byte[]{1},"image/png")),"private media default gate");check(!has(f.req.subList(n,f.req.size()),"/storage/"),"no staged storage upload by default");n=f.req.size();s.publish(PRIVATE,"private",new NativeCircleApi.Photo(new byte[]{1},"image/png"));
  check(has(f.req.subList(n,f.req.size()),"/storage/v1/object/circle-media/"+PRIVATE+"/"+ME+"/"),"private bucket strict owner path");
  check(has(f.req.subList(n,f.req.size()),"circle-media:"+PRIVATE+"/"+ME+"/"),"opaque marker saved");
  check(!has(f.req.subList(n,f.req.size()),"/storage/v1/object/public/"),"no persisted public URL");
  f.failPost=true;n=f.req.size();denial(()->s.publish(PRIVATE,"failed private",new NativeCircleApi.Photo(new byte[]{1},"image/png")),"failed private post");
  check(has(f.req.subList(n,f.req.size()),"DELETE "+SupabaseApi.BASE+"/storage/v1/object/circle-media"),"private rollback cleanup");f.failPost=false;
  String marker="circle-media:"+PRIVATE+"/"+ME+"/"+POST+"/"+MEMBER+".png";
  f.signedPost=j("id",POST,"group_id",PRIVATE,"user_id",ME,"media_url",marker,"media_type","image");
  String signed=s.signedMedia(f.signedPost);check(signed.startsWith(SupabaseApi.BASE+"/storage/v1/object/sign/circle-media/"),"signed same-origin response");check(has(f.req,"\"expiresIn\":30"),"short signing TTL");
  f.badSignedHost=true;denial(()->s.signedMedia(f.signedPost),"malicious signed host");f.badSignedHost=false;
  denial(()->NativeCircleApi.checkedPrivatePath("circle-media:"+PRIVATE+"/"+OWNER+"/"+POST+"/"+MEMBER+".png",PRIVATE,ME,POST),"wrong author path");
  f.membership.remove(PRIVATE);denial(()->s.signedMedia(f.signedPost),"revoked member signs");f.membership.add(PRIVATE);f.signedPost=null;
  NativeCircleApi.Photo photo=new NativeCircleApi.Photo(new byte[]{1,2,3},"image/png");
  f.failCover=true;n=f.req.size();denial(()->s.create("Fixture","","Science","public",photo,photo),"cover failure");check(has(f.req.subList(n,f.req.size()),"DELETE "+SupabaseApi.BASE+"/storage/v1/object/avatars"),"logo cleanup after cover error");f.failCover=false;
  f.failCreate=true;n=f.req.size();denial(()->s.create("Fixture","","Science","public",photo,photo),"creation rejected");check(has(f.req.subList(n,f.req.size()),"DELETE "+SupabaseApi.BASE+"/storage/v1/object/avatars")&&has(f.req.subList(n,f.req.size()),"DELETE "+SupabaseApi.BASE+"/storage/v1/object/banners"),"both uploads cleaned");f.failCreate=false;
  f.ambiguousCreate=true;n=f.req.size();NativeCircleApi.Created created=s.create("Fixture","","Science","public",photo,photo);check(f.membership.contains(created.circle.getString("id")),"owner membership confirmed");check(created.warning==null,"confirmed create despite ambiguous response");check(!has(f.req.subList(n,f.req.size()),"DELETE "+SupabaseApi.BASE+"/storage"),"committed images retained");f.ambiguousCreate=false;
  f.failMember=true;created=s.create("Owner repair","","General","private",null,null);check(created.warning!=null&&f.groups.containsKey(created.circle.getString("id")),"owner membership partial result preserves circle");f.failMember=false;s.repairOwnerMembership(created.circle.getString("id"));
  denial(()->s.pin(PUBLIC,POST,true),"nonowner pin");s.pin(MINE,POST,true);check(has(f.req,"/rpc/set_circle_post_pin"),"owner-only pin RPC");
  denial(()->s.setRole(MINE,MEMBER,"superadmin"),"unknown role");denial(()->s.setRole(PUBLIC,MEMBER,"moderator"),"nonowner role edit");denial(()->s.setRole(MINE,ME,"member"),"owner role immutable");
  s.setRole(MINE,MEMBER,"moderator");check(has(f.req,"\"role\":\"moderator\""),"owner role write");
  s.bookmark(MINE,POST,true);check(has(f.req,"/circle_post_bookmarks")&&has(f.req,"\"user_id\":\""+ME+"\""),"own bookmark");
  System.out.println("PASS: invitee summary only, actual member metadata/posts, directory/private visibility, public join/leave, owner guard, pending invitation, private branding denial, private upload/sign/revocation/rollback, upload rollback, ambiguous create retention, owner repair, owner-only moderation, bookmarks. Synthetic transport only; no network.");
 }
}
