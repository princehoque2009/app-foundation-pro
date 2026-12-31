package app.prangon.android;
import android.app.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;
import java.io.*;
import java.util.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MessengerParityTest {
  static final String ME="11111111-1111-4111-8111-111111111111",MAYA="22222222-2222-4222-8222-222222222222",ARI="33333333-3333-4333-8333-333333333333",CID="44444444-4444-4444-8444-444444444444",CID2="55555555-5555-4555-8555-555555555555",NID="66666666-6666-4666-8666-666666666666",NID2="77777777-7777-4777-8777-777777777777",MID="88888888-8888-4888-8888-888888888888",MID2="99999999-9999-4999-8999-999999999999";
  static class Store implements SupabaseApi.Store{String value;public String load(){return value;}public void save(String v){value=v;}public void clear(){value=null;}}
  static JSONObject person(String id,String name,String username)throws Exception{return SupabaseApi.json("id",id,"display_name",name,"username",username,"avatar_url",null,"is_verified",false,"is_suspended",false,"posting_disabled",false);}
  static JSONObject note(String id,String owner,String text,String audience)throws Exception{return SupabaseApi.json("id",id,"user_id",owner,"content",text,"emoji",null,"music",null,"audience",audience,"created_at",NativeSocialExtras.iso(System.currentTimeMillis()-1000),"expires_at",NativeSocialExtras.iso(System.currentTimeMillis()+86400000));}
  static JSONObject msg(String id,String conv,String actor,String text,String stamp,String reply,boolean read)throws Exception{return SupabaseApi.json("id",id,"conversation_id",conv,"sender_id",actor,"content",new ChatCrypto().encrypt(conv,text),"media_url",null,"media_type",null,"created_at",stamp,"is_read",read,"is_deleted",false,"message_type","text","reply_to_id",reply);}
  private static View find(View v,String text,boolean desc){if(desc&&text.equals(v.getContentDescription()==null?"":v.getContentDescription().toString()))return v;if(!desc&&v instanceof TextView&&((TextView)v).getText().toString().contains(text))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),text,desc);if(found!=null)return found;}}return null;}
  private static View waitFor(View root,String text,boolean desc)throws Exception{long end=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();View hit=find(root,text,desc);if(hit!=null)return hit;Thread.sleep(15);}throw new AssertionError("Missing "+text);}
  private static Dialog waitDialog(String text)throws Exception{long end=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Dialog d=ShadowDialog.getLatestDialog();if(d!=null&&d.isShowing()&&find(d.getWindow().getDecorView(),text,false)!=null)return d;Thread.sleep(15);}throw new AssertionError("Missing sheet "+text);}
  private static void snapshot(Activity a, View root,String filename,Dialog modal)throws Exception{
    Shadows.shadowOf(Looper.getMainLooper()).idle();float density=a.getResources().getDisplayMetrics().density;int w=Math.round(393*density),h=Math.round(852*density);
    root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));root.layout(0,0,w,h);Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(new NativeDesign(a).bg);root.draw(c);
    if(modal!=null){c.drawColor(0x66000000);View decor=modal.getWindow().getDecorView();int mh=Math.min(Math.round(720*density),(int)(h*.89f));decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(mh,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,mh);c.save();c.translate(0,h-mh);decor.draw(c);c.restore();}
    File out=new File(System.getProperty("preview.dir"),filename+".png");try(FileOutputStream f=new FileOutputStream(out)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,f));}assertTrue(out.length()>10000);b.recycle();
  }
  @Test public void actualMessengerAndNotesEntry()throws Exception{Assume.assumeTrue(System.getProperty("preview.dir")!=null);render(false);}
  @Test @Config(sdk=35,qualifiers="w393dp-h852dp-night-xxhdpi") public void darkMessengerAndNotesEntry()throws Exception{Assume.assumeTrue(System.getProperty("preview.dir")!=null);render(true);}
  void render(boolean dark)throws Exception{
    JSONObject me=person(ME,"Rafi Ahmed","rafi"),maya=person(MAYA,"Maya Rahman","maya.notes"),ari=person(ARI,"Ari Khan","ari.creates");
    JSONObject first=msg(MID,CID,MAYA,"Hey! Are you free later today?","2026-12-31T09:02:00Z",null,true),second=msg(MID2,CID,ME,"Of course, let's catch up ☀️","2026-12-31T09:03:00Z",MID,true);
    final JSONObject[] myNote={note(NID,ME,"A little progress every day ✨","close_friends")};
    JSONObject their=note(NID2,MAYA,"Coffee and a fresh start ☕","followers");List<JSONObject> sent=new ArrayList<>();List<JSONObject> updated=new ArrayList<>();
    SupabaseApi api=new SupabaseApi(new Store(),(method,url,headers,body)->{
      String u=URLDecoder.decode(url,"UTF-8");if(u.contains("/auth/v1/token"))return new SupabaseApi.Reply(200,SupabaseApi.json("access_token","fixture-token","refresh_token","fixture-refresh","expires_in",3600,"user",SupabaseApi.json("id",ME)).toString());
      if(!"Bearer fixture-token".equals(headers.get("Authorization")))throw new AssertionError("Unauthorized mock request");
      if(u.contains("/profiles?")){JSONArray rows=new JSONArray();if(u.contains("id=eq."+ME))rows.put(me);else if(u.contains("id=eq."+MAYA))rows.put(maya);else if(u.contains("id=eq."+ARI))rows.put(ari);else {if(u.contains(MAYA))rows.put(maya);if(u.contains(ARI))rows.put(ari);}return new SupabaseApi.Reply(200,rows.toString());}
      if(u.contains("/friendships?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("friend_id",MAYA,"profiles",maya)).put(SupabaseApi.json("friend_id",ARI,"profiles",ari)).toString());
      if(u.contains("/conversation_participants?")){JSONArray rows=new JSONArray();if(u.contains("user_id=eq."+ME)){rows.put(SupabaseApi.json("user_id",ME,"conversation_id",CID)).put(SupabaseApi.json("user_id",ME,"conversation_id",CID2));}else if(u.contains("conversation_id=eq."+CID)){rows.put(SupabaseApi.json("user_id",ME,"conversation_id",CID)).put(SupabaseApi.json("user_id",MAYA,"conversation_id",CID));}else{rows.put(SupabaseApi.json("user_id",ME,"conversation_id",CID)).put(SupabaseApi.json("user_id",MAYA,"conversation_id",CID)).put(SupabaseApi.json("user_id",ME,"conversation_id",CID2)).put(SupabaseApi.json("user_id",ARI,"conversation_id",CID2));}return new SupabaseApi.Reply(200,rows.toString());}
      if(u.contains("/conversations?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id",CID,"updated_at","2026-12-31T09:03:00Z")).put(SupabaseApi.json("id",CID2,"updated_at","2026-12-31T08:02:00Z")).toString());
      if(u.contains("/messages?")||u.endsWith("/messages")){if(method.equals("PATCH"))return new SupabaseApi.Reply(204,"");if(method.equals("POST")){JSONObject r=new JSONObject(new String(body,StandardCharsets.UTF_8));assertTrue(r.getString("content").startsWith("enc:v1:"));sent.add(r);r.put("created_at","2026-12-31T09:04:00Z").put("is_deleted",false).put("is_read",false);return new SupabaseApi.Reply(201,new JSONArray().put(r).toString());}if(u.contains("id=eq."))return new SupabaseApi.Reply(200,"[]");return new SupabaseApi.Reply(200,new JSONArray().put(second).put(first).toString());}
      if(u.contains("/user_notes?")){if(method.equals("POST")){JSONObject row=new JSONObject(new String(body,StandardCharsets.UTF_8));updated.add(row);row.put("id",NID);myNote[0]=row;return new SupabaseApi.Reply(201,new JSONArray().put(row).toString());}JSONArray rows=new JSONArray().put(myNote[0]);if(!u.contains("user_id=eq."+ME))rows.put(their);return new SupabaseApi.Reply(200,rows.toString());}
      if(u.contains("/call_invites?"))return new SupabaseApi.Reply(200,new JSONArray().put(SupabaseApi.json("id","aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa","caller_id",ME,"receiver_id",MAYA,"conversation_id",CID,"call_type","audio","status","ended","created_at","2026-12-31T09:05:00Z")).toString());
      if(method.equals("POST")||method.equals("PATCH")||method.equals("DELETE"))return new SupabaseApi.Reply(204,"");
      return new SupabaseApi.Reply(200,"[]");
    });api.login("fixture@example.invalid","FixturePassword!");
    var controller=Robolectric.buildActivity(Activity.class).setup();Activity a=controller.get();
    NativeMessenger messenger=new NativeMessenger(a,api,()->{},()->{});messenger.setHostActions(()->{},()->{},()->{},()->{});messenger.setCallLauncher((f,c,v,n)->{assertEquals(MAYA,f);assertEquals(CID,c);});a.setContentView(messenger.view());messenger.start();View root=messenger.view();
    String mode=dark?"dark":"light";waitFor(root,"Maya Rahman",false);waitFor(root,"Coffee and a fresh start",false);assertNotNull(find(root,"Settings",true));assertNotNull(find(root,"Camera — create story",true));snapshot(a,root,mode+"-chats",null);
    waitFor(root,"Edit your note",true).performClick();Dialog noteDialog=waitDialog("Edit note");View noteRoot=noteDialog.getWindow().getDecorView();snapshot(a,root,mode+"-note",noteDialog);EditText noteInput=(EditText)waitFor(noteRoot,"Your note",true);noteInput.setText("Fixture updated note");waitFor(noteRoot,"Update note",false).performClick();
    long end=System.currentTimeMillis()+12000;while(updated.isEmpty()&&System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(20);}assertEquals("Fixture updated note",updated.get(0).getString("content"));assertEquals("close_friends",updated.get(0).getString("audience"));Shadows.shadowOf(Looper.getMainLooper()).idle();
    waitFor(root,"Calls",true).performClick();waitFor(root,"Outgoing voice",false);snapshot(a,root,mode+"-calls",null);
    waitFor(root,"Chats",true).performClick();waitFor(root,"Open conversation with Maya Rahman",true).performClick();waitFor(root,"Hey! Are you free later today?",false);assertNotNull(find(root,"Voice call",true));snapshot(a,root,mode+"-thread",null);
    EditText message=(EditText)waitFor(root,"Message text",true);message.setText("Synthetic encrypted reply");waitFor(root,"Send message",true).performClick();end=System.currentTimeMillis()+12000;while(sent.isEmpty()&&System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(20);}assertFalse(sent.isEmpty());assertEquals(CID,sent.get(0).getString("conversation_id"));
    messenger.close();controller.pause().stop().destroy();
  }
}
