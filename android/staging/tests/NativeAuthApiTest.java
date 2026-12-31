package app.prangon.android;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
class NativeAuthApiTest {
 static final String U="11111111-1111-4111-8111-111111111111";
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static class Memory implements SupabaseApi.Store{String value;public String load(){return value;}public void save(String s){value=s;}public void clear(){value=null;}}
 static JSONObject session(String suffix)throws Exception{return SupabaseApi.json("access_token","token"+suffix,"refresh_token","refresh"+suffix,"expires_in",3600,"user",SupabaseApi.json("id",U,"email","fixture@example.invalid"));}
 public static void main(String[] a)throws Exception{
  Memory store=new Memory();List<String> paths=new ArrayList<>();
  final boolean[] sessionOnSignup={false};
  SupabaseApi api=new SupabaseApi(store,(method,url,headers,body)->{
   paths.add(method+" "+url);JSONObject v=body==null?new JSONObject():new JSONObject(new String(body,"UTF-8"));
   if(url.contains("/signup?")){check(url.contains("redirect_to=https%3A%2F%2Fprangon.lovable.app%2F"),"signup redirect");check(v.getJSONObject("data").getString("username").equals("fixture_1"),"metadata username");check(v.getJSONObject("data").getString("date_of_birth").equals("2000-01-01"),"metadata DOB");return new SupabaseApi.Reply(200,sessionOnSignup[0]?session("1").toString():SupabaseApi.json("id",U).toString());}
   if(url.contains("/resend?")){check(v.getString("type").equals("signup"),"resend verification");return new SupabaseApi.Reply(200,"{}");}
   if(url.contains("/recover?")){check(url.contains("redirect_to=https%3A%2F%2Fprangon.lovable.app%2Fsettings"),"recovery route");check(!v.has("code_challenge"),"PKCE disabled until configured");return new SupabaseApi.Reply(200,"{}");}
   if(url.contains("/verify")){check(v.getString("type").equals("recovery"),"recovery OTP type");return new SupabaseApi.Reply(200,session("2").toString());}
   if(url.endsWith("/auth/v1/user")){check(method.equals("PUT")&&headers.get("Authorization").equals("Bearer token2"),"password change bearer");check(v.getString("password").equals("NewPassword1!"),"exact new password");return new SupabaseApi.Reply(200,"{}");}
   if(url.contains("/logout"))return new SupabaseApi.Reply(204,"");
   throw new AssertionError("Unexpected request");
  });
  check(!api.signup("fixture@example.invalid","Password1!","fixture_1","Fixture","2000-01-01")&&!api.signedIn()&&store.value==null,"verification signup does not sign in");
  api.resendSignup("fixture@example.invalid");api.requestRecovery("fixture@example.invalid",null);
  try{api.signup("fixture@example.invalid","Password1!","fixture_1","Fixture","2025-01-01");throw new AssertionError("underage accepted");}catch(IllegalArgumentException expected){}
  try{api.signup("fixture@example.invalid","weak","fixture_1","Fixture","2000-01-01");throw new AssertionError("weak accepted");}catch(IllegalArgumentException expected){}
  try{api.requestRecovery("fixture@example.invalid","x".repeat(43));throw new AssertionError("unconfigured callback enabled");}catch(IllegalArgumentException expected){}
  sessionOnSignup[0]=true;check(api.signup("fixture@example.invalid","Password1!","fixture_1","Fixture","2000-01-01"),"returned session installs");api.logout();
  api.verifyRecoveryCode("fixture@example.invalid","123456");check(api.recoverySession()&&new JSONObject(store.value).optBoolean("_prangon_recovery"),"recovery persisted and gate");
  api.changePassword("NewPassword1!");api.logout();check(!api.signedIn()&&store.value==null,"reset logout");
  // An old in-flight response may not succeed after account/session changes.
  Memory raceStore=new Memory();raceStore.value=session("3").put("expires_at",System.currentTimeMillis()/1000+10000).toString();
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  SupabaseApi race=new SupabaseApi(raceStore,(method,url,headers,body)->{entered.countDown();release.await(5,TimeUnit.SECONDS);return new SupabaseApi.Reply(200,"[]");});
  ExecutorService pool=Executors.newSingleThreadExecutor();Future<Boolean> pending=pool.submit(()->{try{race.list("profiles","limit","1");return false;}catch(SupabaseApi.ApiError e){return e.status==401;}});
  check(entered.await(5,TimeUnit.SECONDS),"request reached transport");race.clear();release.countDown();check(pending.get(5,TimeUnit.SECONDS),"old response discarded");pool.shutdownNow();
  System.out.println("PASS real signup metadata/confirmation/session handling, DOB/password rules, resend, native OTP recovery + browser fallback, password bearer/reset logout, old-session race rejection. No production requests.");
 }
}
