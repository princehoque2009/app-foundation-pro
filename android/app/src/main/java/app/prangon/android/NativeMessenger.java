package app.prangon.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.ContentResolver;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.net.Uri;
import android.media.MediaRecorder;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import java.io.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/** Self-contained native Android direct-text Messenger. The host mounts view(),
 * invokes start(), forwards resume/pause, back(), and close() on removal.
 * No WebView, persistent chat cache, unverified calls, or plaintext send. */
final class NativeMessenger {
    interface CallLauncher { void start(String friendId,String conversationId,boolean video,String displayName); }
    private CallLauncher callLauncher;
    void setCallLauncher(CallLauncher launcher){callLauncher=launcher;}
    private final Activity activity;
    private final NativeChatApi chat;
    private final Runnable exit,authExpired;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinearLayout root,header,main;
    private final int background,card,ink,secondary,soft,border,accent=0xffe83e58,accentSoft;
    private final boolean dark;
    private boolean closed,paused,started,loading,sending,contactsTab,groupsTab,hasOlder,groupLoading;
    private static final int PICK_ATTACHMENT=208,SAVE_ATTACHMENT=209,RECORD_PERMISSION=210;
    private List<NativeChatApi.Conversation> groups=new ArrayList<>();
    private Map<String,String> memberNames=new HashMap<>();
    private Map<String,List<NativeChatApi.MsgReaction>> reactionMap=new HashMap<>();
    private NativeChatApi.Message replying,saving;
    private NativeChatApi.Attachment chosen;
    private String pickerThread,recordThread,threadFilter="";
    private String groupError="";
    private EditText threadSearch;
    private TextView replyBanner,attachmentBanner,recordBtn;
    private MediaRecorder recorder;private File recordingFile;private AlertDialog mediaDialog;private VideoView playback;
    private int generation=0;
    private String filter="";
    private NativeChatApi.Conversation selected;
    private List<NativeChatApi.Conversation> conversations=new ArrayList<>();
    private List<NativeChatApi.Person> contacts=new ArrayList<>();
    private final Map<String,NativeChatApi.Message> messages=new LinkedHashMap<>();
    private NativeChatApi.Pending pending;
    private LinearLayout list,thread,composer;
    private ScrollView threadScroll;
    private EditText search,draft;
    private TextView status,send,discard;
    private NativeChatApi.Message oldest;
    private interface Job<T>{T work()throws Exception;}
    private interface Done<T>{void run(T value);}
    private final Runnable poll=new Runnable(){public void run(){
        if(closed||paused||!started)return;
        if(!loading&&!sending){if(selected==null)refreshList(false);else refreshThread(false);}
        schedule();
    }};
    NativeMessenger(Activity activity,SupabaseApi api,Runnable exit,Runnable authExpired){
        this.activity=activity;this.exit=exit;this.authExpired=authExpired;chat=new NativeChatApi(api);
        dark=(activity.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        background=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:Color.WHITE;ink=dark?0xfff2f1f3:0xff242125;
        secondary=dark?0xffb4b2ba:0xff6d666d;soft=dark?0xff29272e:0xffeeebeb;border=dark?0xff3b383e:0xffe4dfe0;
        accentSoft=dark?0xff42242f:0xffffe5ea;
        root=column();root.setBackgroundColor(background);header=row();header.setPadding(dp(16),dp(13),dp(14),dp(11));header.setBackgroundColor(card);
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));main=column();root.addView(main,new LinearLayout.LayoutParams(-1,0,1));
        showList();
    }
    View view(){return root;}
    void start(){if(closed||started)return;started=true;refreshList(true);schedule();}
    void pause(){paused=true;handler.removeCallbacks(poll);if(recorder!=null)stopRecord(false);stopPlayback();}
    void resume(){if(closed)return;paused=false;if(started&&!loading&&!sending){if(selected==null)refreshList(false);else refreshThread(false);}schedule();}
    void close(){if(closed)return;closed=true;generation++;handler.removeCallbacksAndMessages(null);if(recorder!=null)stopRecord(false);stopPlayback();if(mediaDialog!=null){try{mediaDialog.dismiss();}catch(Exception ignored){}}io.shutdownNow();chat.clear();messages.clear();conversations.clear();contacts.clear();groups.clear();reactionMap.clear();memberNames.clear();wipeChosen();if(pending!=null&&pending.attachment!=null)Arrays.fill(pending.attachment.bytes,(byte)0);pending=null;if(draft!=null)draft.setText("");root.removeAllViews();}
    boolean back(){
        if(selected==null)return false;
        if(sending||pending!=null){new AlertDialog.Builder(activity).setTitle("Leave this conversation?").setMessage("The last send may already have been saved. Return to the thread and refresh before sending it again.").setNegativeButton("Stay",null).setPositiveButton("Leave",(d,w)->leaveThread()).show();}
        else if(recorder!=null){stopRecord(false);leaveThread();}else leaveThread();
        return true;
    }
    void openFriend(String userId){
        if(closed)return;started=true;if(sending||pending!=null){message("Finish or dismiss the pending message first.");return;}
        final int g=++generation;selected=null;loading=true;main.removeAllViews();setTitle("Messages",this::leaveThread,null);
        add(main,statusView("Opening conversation…"));
        run(g,()->{chat.validateAccount();return chat.openFriend(userId);},c->{loading=false;showThread(c);},e->{loading=false;showList();setListStatus(error(e));});schedule();
    }
    void openConversation(String id){
        if(closed||sending||pending!=null)return;started=true;final int g=++generation;selected=null;loading=true;main.removeAllViews();setTitle("Messages",this::leaveThread,null);add(main,statusView("Opening conversation…"));
        run(g,()->{chat.validateAccount();return chat.openConversation(id);},result->{loading=false;showThread(result);},e->{loading=false;showList();setListStatus(error(e));});schedule();
    }
    void openGroup(String id){
        if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){message("Group chat needs the staged server update.");return;}
        if(closed||sending||pending!=null)return;started=true;final int g=++generation;selected=null;loading=true;main.removeAllViews();setTitle("Group",this::leaveThread,null);add(main,statusView("Opening group…"));
        run(g,()->{chat.validateAccount();return chat.openGroup(id);},result->{loading=false;showThread(result);},e->{loading=false;showList();setListStatus(error(e));});schedule();
    }
    private void schedule(){handler.removeCallbacks(poll);if(!closed&&!paused&&started)handler.postDelayed(poll,15_000);}
    private void leaveThread(){generation++;loading=false;sending=false;if(recorder!=null)stopRecord(false);stopPlayback();wipeChosen();if(pending!=null&&pending.attachment!=null)Arrays.fill(pending.attachment.bytes,(byte)0);pending=null;selected=null;replying=null;threadFilter="";messages.clear();memberNames.clear();reactionMap.clear();oldest=null;hasOlder=false;showList();refreshList(false);}
    private int dp(float v){return Math.round(v*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private GradientDrawable fill(int c,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void space(LinearLayout p,int h){View v=new View(activity);p.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void wide(LinearLayout p,int w){p.addView(new View(activity),new LinearLayout.LayoutParams(dp(w),1));}
    private TextView control(String title,boolean primary,Runnable onClick){
        TextView v=label(title,13,primary?Color.WHITE:accent,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(13),dp(11),dp(13),dp(11));v.setMinHeight(dp(42));v.setBackground(fill(primary?accent:accentSoft,14,0));
        v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->onClick.run());return v;
    }
    private TextView statusView(String s){TextView t=label(s,13,secondary,false);t.setPadding(dp(16),dp(14),dp(16),dp(14));return t;}
    private void message(String s){if(!closed)Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
    private String error(Exception e){if(e instanceof SupabaseApi.ApiError){int status=((SupabaseApi.ApiError)e).status;if(status==401)return "Your session expired.";if(status==403)return "This action isn't available for your account.";if(status==429)return "Too many requests. Try again shortly.";}return "Couldn't connect or confirm the request. Please retry.";}
    private <T> void run(int g,Job<T> job,Done<T> done,Done<Exception> failed){
        if(closed)return;
        try{io.execute(()->{try{T value=job.work();handler.post(()->{if(!closed&&generation==g&&!activity.isFinishing())done.run(value);});}
          catch(Exception e){handler.post(()->{if(closed||generation!=g||activity.isFinishing())return;if(e instanceof SupabaseApi.ApiError&&((SupabaseApi.ApiError)e).status==401){close();if(authExpired!=null)authExpired.run();return;}failed.run(e);});}});}
        catch(RejectedExecutionException ignored){}
    }
    private void setTitle(String title,Runnable back,Runnable refresh){
        header.removeAllViews();TextView b=control("‹",false,back);b.setContentDescription("Back");header.addView(b,new LinearLayout.LayoutParams(dp(44),dp(42)));wide(header,11);
        TextView name=label(title,22,ink,true);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(refresh!=null){wide(header,5);TextView r=control("Refresh",false,refresh);header.addView(r,new LinearLayout.LayoutParams(-2,dp(42)));}
    }
    private void showList(){
        selected=null;main.removeAllViews();setTitle("Messages",exit,()->refreshList(true));
        LinearLayout intro=column();intro.setPadding(dp(14),dp(13),dp(14),dp(6));
        search=new EditText(activity);search.setSingleLine(true);search.setTextSize(14);search.setTextColor(ink);search.setHintTextColor(secondary);search.setHint("Search people and conversations");search.setPadding(dp(13),dp(10),dp(13),dp(10));search.setBackground(fill(card,15,border));search.setText(filter);search.setContentDescription("Search conversations");add(intro,search);space(intro,10);
        LinearLayout choices=row();choices.setPadding(dp(3),dp(3),dp(3),dp(3));choices.setBackground(fill(soft,16,0));TextView c=control("Chats",!contactsTab&&!groupsTab,()->switchMode(0)),f=control("People",contactsTab,()->switchMode(1)),g=control("Groups",groupsTab,()->switchMode(2));choices.addView(c,new LinearLayout.LayoutParams(0,dp(42),1));wide(choices,4);choices.addView(f,new LinearLayout.LayoutParams(0,dp(42),1));if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){wide(choices,4);choices.addView(g,new LinearLayout.LayoutParams(0,dp(42),1));}add(intro,choices);
        if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY&&groupsTab){space(intro,8);add(intro,control("＋ New group",true,this::createGroupDialog));}
        space(intro,8);TextView note=label("Text chat • web-only hidden and disappearing-message preferences do not sync to this device.",11,secondary,false);add(intro,note);add(main,intro);
        status=statusView("");status.setVisibility(View.GONE);add(main,status);
        ScrollView sv=new ScrollView(activity);sv.setFillViewport(false);list=column();list.setPadding(dp(14),dp(6),dp(14),dp(16));sv.addView(list,new ScrollView.LayoutParams(-1,-2));main.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){filter=s.toString();renderList();}public void afterTextChanged(Editable e){}});
        renderList();
    }
    private void switchContacts(boolean next){switchMode(next?1:0);}
    private void switchMode(int mode){if(mode==2&&!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){message("Group chat needs the staged server update.");return;}contactsTab=mode==1;groupsTab=mode==2;filter="";showList();if((contactsTab&&contacts.isEmpty()||groupsTab&&groups.isEmpty())&&!loading)refreshList(true);}
    private void setListStatus(String text){if(status==null)return;status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);}
    private static final class Listing{final List<NativeChatApi.Conversation> conv,groups;final List<NativeChatApi.Person> people;final String groupError;Listing(List<NativeChatApi.Conversation> a,List<NativeChatApi.Person> b,List<NativeChatApi.Conversation> g,String e){conv=a;people=b;groups=g;groupError=e;}}
    private void refreshList(boolean showLoading){
        if(closed||selected!=null||loading)return;loading=true;final int g=generation;
        if(showLoading)setListStatus("Loading conversations…");
        run(g,()->{chat.validateAccount();List<NativeChatApi.Conversation> direct=chat.conversations();List<NativeChatApi.Person> people=chat.contacts();List<NativeChatApi.Conversation> groups=new ArrayList<>();String error="";try{if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)groups=chat.groups();}catch(Exception e){error="Group chat service is unavailable."; }return new Listing(direct,people,groups,error);},result->{loading=false;conversations=result.conv;contacts=result.people;groups=result.groups;groupError=result.groupError;setListStatus(groupsTab?groupError:"");renderList();},e->{loading=false;setListStatus(error(e)+" Tap Refresh to retry.");});
    }
    private boolean matches(NativeChatApi.Person p){String f=filter.trim().toLowerCase(Locale.ROOT);if(f.startsWith("@"))f=f.substring(1);return f.isEmpty()||p.name.toLowerCase(Locale.ROOT).contains(f)||p.username.toLowerCase(Locale.ROOT).contains(f);}
    private TextView initials(NativeChatApi.Person p){String name=p.name.trim();String ch=name.isEmpty()?"P":new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT);TextView a=label(ch,19,accent,true);a.setGravity(Gravity.CENTER);a.setBackground(fill(accentSoft,40,0));return a;}
    private void renderList(){
        if(list==null||selected!=null)return;list.removeAllViews();int shown=0;
        if(groupsTab){for(NativeChatApi.Conversation group:groups){if(!filter.trim().isEmpty()&&!group.title.toLowerCase(Locale.ROOT).contains(filter.trim().toLowerCase(Locale.ROOT)))continue;shown++;LinearLayout item=row();item.setPadding(dp(14),dp(14),dp(14),dp(14));item.setBackground(fill(card,17,border));TextView icon=label("▦",22,accent,true);icon.setGravity(Gravity.CENTER);icon.setBackground(fill(accentSoft,15,0));item.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));wide(item,11);LinearLayout name=column();add(name,label(group.title,16,ink,true));space(name,5);add(name,label("Group chat",12,secondary,false));item.addView(name,new LinearLayout.LayoutParams(0,-2,1));item.addView(label("›",22,secondary,false));item.setClickable(true);item.setFocusable(true);item.setOnClickListener(v->openGroup(group.id));add(list,item);space(list,8);}}
        else if(contactsTab){for(NativeChatApi.Person p:contacts)if(matches(p)){shown++;list.addView(personRow(p,"Tap to open a direct conversation","",false,()->openFriend(p.id)));}}
        else{for(NativeChatApi.Conversation c:conversations)if(matches(c.person)){shown++;String sub=c.last==null?"Start a conversation":preview(c.last);list.addView(personRow(c.person,sub,shortTime(c.updated),c.unread,()->verifyOpen(c)));}}
        if(shown==0){LinearLayout empty=column();empty.setPadding(dp(18),dp(28),dp(18),dp(28));empty.setBackground(fill(card,18,border));add(empty,label(filter.trim().isEmpty()?(groupsTab?"No groups yet":contactsTab?"No followed contacts":"No conversations yet"):"No matching people",17,ink,true));space(empty,8);add(empty,label(groupsTab?"Create a group with people you follow.":contactsTab?"Follow people in Prangon to start a chat.":"Find someone in People to start a private conversation.",13,secondary,false));if(!contactsTab&&!groupsTab){space(empty,12);add(empty,control("Find a contact",true,()->switchContacts(true)));}add(list,empty);}
        else{space(list,6);TextView info=label("Up to 200 recent conversation memberships and followed people.",11,secondary,false);info.setGravity(Gravity.CENTER);add(list,info);}
    }
    private void createGroupDialog(){if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)return;
        if(closed||loading)return;final int g=generation;LinearLayout form=column();form.setPadding(dp(18),dp(10),dp(18),dp(12));EditText name=new EditText(activity);name.setHint("Group name");name.setSingleLine(true);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});add(form,name);
        EditText description=new EditText(activity);description.setHint("Description (optional)");description.setMaxLines(2);description.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});add(form,description);space(form,7);add(form,label("Choose people you follow",13,secondary,true));ScrollView picker=new ScrollView(activity);LinearLayout choices=column();picker.addView(choices);form.addView(picker,new LinearLayout.LayoutParams(-1,dp(230)));final Set<String> members=new LinkedHashSet<>();
        for(NativeChatApi.Person p:contacts){CheckBox cb=new CheckBox(activity);cb.setText(p.name+"  @"+p.username);cb.setTextColor(ink);cb.setOnCheckedChangeListener((v,checked)->{if(checked){if(members.size()>=50){cb.setChecked(false);message("Limit of 50 invitees");}else members.add(p.id);}else members.remove(p.id);});add(choices,cb);}
        final String id=UUID.randomUUID().toString();AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("New group").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Create",null).create();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String title=name.getText().toString().trim(),desc=description.getText().toString().trim();if(title.length()<2){message("Enter a group name");return;}dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);name.setEnabled(false);description.setEnabled(false);for(int i=0;i<choices.getChildCount();i++)choices.getChildAt(i).setEnabled(false);List<String> selected=new ArrayList<>(members);run(g,()->chat.createGroup(id,title,desc,selected),result->{dialog.dismiss();showThread(result);},e->{if(dialog.isShowing())dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);message(error(e)+" Retry to confirm.");});});
    }
    private void showMembers(){
        if(selected==null||!selected.group)return;final int g=generation;final String id=selected.id;
        run(g,()->chat.members(id),members->{String[] names=new String[members.size()];for(int i=0;i<members.size();i++){NativeChatApi.Member m=members.get(i);names[i]=m.person.name+"  ·  "+m.role;}new AlertDialog.Builder(activity).setTitle("Group members ("+members.size()+")").setItems(names,(d,w)->{}).setPositiveButton("Done",null).show();},e->message(error(e)));
    }
    private String preview(NativeChatApi.Message m){String s=m.text.replace('\n',' ').replace('\r',' ');if(s.length()>100)s=s.substring(0,100)+"…";return (m.legacy?"Legacy • ":"")+(chat.actor().equals(m.sender)?"You: ":"")+s;}
    private View personRow(NativeChatApi.Person p,String preview,String at,boolean unread,Runnable click){
        LinearLayout r=row();r.setPadding(dp(12),dp(13),dp(12),dp(13));r.setBackground(fill(card,17,border));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,0,0,dp(8));r.setLayoutParams(lp);
        r.addView(initials(p),new LinearLayout.LayoutParams(dp(43),dp(43)));wide(r,10);LinearLayout lines=column();
        TextView name=label(p.name+(p.verified?"  ✓":""),15,ink,true);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);add(lines,name);space(lines,5);
        TextView sub=label(preview,12,secondary,unread);sub.setMaxLines(1);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);add(lines,sub);r.addView(lines,new LinearLayout.LayoutParams(0,-2,1));
        if(!at.isEmpty()||unread){LinearLayout right=column();right.setGravity(Gravity.END);if(!at.isEmpty())add(right,label(at,10,secondary,false));if(unread){space(right,4);TextView dot=label("New",10,accent,true);dot.setGravity(Gravity.END);add(right,dot);}r.addView(right,new LinearLayout.LayoutParams(-2,-2));}
        r.setClickable(true);r.setFocusable(true);r.setContentDescription("Open conversation with "+p.name);r.setOnClickListener(v->click.run());return r;
    }
    private void verifyOpen(NativeChatApi.Conversation c){
        if(loading)return;final int g=generation;loading=true;setListStatus("Opening conversation…");
        run(g,()->{chat.validateAccount();if(!chat.isDirect(c.id,c.person.id))throw new SupabaseApi.ApiError(403,"Conversation unavailable");return c;},result->{loading=false;showThread(result);},e->{loading=false;setListStatus(error(e));});
    }
    private void showThread(NativeChatApi.Conversation c){
        generation++;selected=c;messages.clear();pending=null;loading=false;sending=false;hasOlder=false;oldest=null;main.removeAllViews();
        setTitle(c.group?c.title:c.person.name+(c.person.verified?" ✓":""),()->back(),()->refreshThread(true));
        LinearLayout banner=column();banner.setPadding(dp(14),dp(8),dp(14),dp(8));banner.setBackgroundColor(card);add(banner,label("Conversation encryption • no end-to-end key exchange",11,secondary,false));LinearLayout tools=row();TextView searchBtn=control("Search chat",false,()->{threadSearch.setVisibility(threadSearch.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);if(threadSearch.getVisibility()==View.GONE){threadFilter="";threadSearch.setText("");renderThread(false,false);}});tools.addView(searchBtn,new LinearLayout.LayoutParams(0,dp(40),1));if(c.group){wide(tools,6);tools.addView(control("Members",false,this::showMembers),new LinearLayout.LayoutParams(0,dp(40),1));}add(banner,tools);
        if(!c.group&&callLauncher!=null){space(banner,6);LinearLayout calling=row();calling.addView(control("Voice call",false,()->{if(!sending&&pending==null&&recorder==null)callLauncher.start(c.person.id,c.id,false,c.person.name);else message("Finish the pending message first.");}),new LinearLayout.LayoutParams(0,dp(42),1));wide(calling,6);calling.addView(control("Video call",false,()->{if(!sending&&pending==null&&recorder==null)callLauncher.start(c.person.id,c.id,true,c.person.name);else message("Finish the pending message first.");}),new LinearLayout.LayoutParams(0,dp(42),1));add(banner,calling);}
        threadSearch=new EditText(activity);threadSearch.setTextSize(14);threadSearch.setTextColor(ink);threadSearch.setHintTextColor(secondary);threadSearch.setHint("Search loaded messages");threadSearch.setSingleLine(true);threadSearch.setVisibility(View.GONE);threadSearch.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){threadFilter=s.toString();renderThread(false,false);}public void afterTextChanged(Editable e){}});add(banner,threadSearch);add(main,banner);
        status=statusView("Loading messages…");add(main,status);
        threadScroll=new ScrollView(activity);threadScroll.setFillViewport(true);threadScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);thread=column();thread.setPadding(dp(14),dp(9),dp(14),dp(12));threadScroll.addView(thread,new ScrollView.LayoutParams(-1,-2));main.addView(threadScroll,new LinearLayout.LayoutParams(-1,0,1));
        composer=column();composer.setPadding(dp(12),dp(9),dp(12),dp(12));composer.setBackgroundColor(card);
        replyBanner=control("",false,()->{replying=null;replyBanner.setVisibility(View.GONE);});replyBanner.setVisibility(View.GONE);add(composer,replyBanner);
        attachmentBanner=control("",false,()->{wipeChosen();attachmentBanner.setVisibility(View.GONE);});attachmentBanner.setVisibility(View.GONE);add(composer,attachmentBanner);
        LinearLayout extras=row();extras.addView(control("＋ Attach",false,this::pickAttachment),new LinearLayout.LayoutParams(0,dp(42),1));wide(extras,6);recordBtn=control("Record voice",false,this::voiceAction);extras.addView(recordBtn,new LinearLayout.LayoutParams(0,dp(42),1));if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){add(composer,extras);space(composer,6);}
        discard=control("Dismiss pending draft",false,this::confirmDiscard);discard.setVisibility(View.GONE);add(composer,discard);
        LinearLayout r=row();r.setGravity(Gravity.BOTTOM);
        draft=new EditText(activity);draft.setTextColor(ink);draft.setHintTextColor(secondary);draft.setTextSize(15);draft.setHint("Message…");draft.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);draft.setMaxLines(4);draft.setMinLines(1);draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});draft.setPadding(dp(13),dp(10),dp(12),dp(10));draft.setBackground(fill(soft,18,border));draft.setContentDescription("Message text");if(android.os.Build.VERSION.SDK_INT>=26){draft.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);draft.setImeOptions(draft.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);}r.addView(draft,new LinearLayout.LayoutParams(0,-2,1));wide(r,8);
        send=control("Send",true,this::sendText);send.setContentDescription("Send message");r.addView(send,new LinearLayout.LayoutParams(dp(72),dp(46)));add(composer,r);add(main,composer);
        if(c.group){final int g=generation;run(g,()->chat.members(c.id),members->{memberNames.clear();for(NativeChatApi.Member m:members)memberNames.put(m.person.id,m.person.name);renderThread(false,false);},e->{});}
        refreshThread(true);schedule();
    }
    private void setThreadStatus(String text){if(status==null)return;status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);}
    private void refreshThread(boolean initial){
        if(closed||selected==null||loading||sending)return;final int g=generation;final String id=selected.id;final boolean group=selected.group;loading=true;
        run(g,()->chat.thread(id,group,null),page->{loading=false;
            boolean wasEmpty=messages.isEmpty();boolean near=nearBottom();for(NativeChatApi.Message m:page.rows)messages.put(m.id,m);
            if(wasEmpty){hasOlder=page.older;if(!page.rows.isEmpty())oldest=page.rows.get(0);}
            renderThread(initial||wasEmpty||near,false);if(pending==null)setThreadStatus("");
            markRead(g,id,page.rows);loadReactions(g);
            if(pending!=null){NativeChatApi.Message confirmed=messages.get(pending.id);if(confirmed!=null&&chat.actor().equals(confirmed.sender)&&(pending.plain.isEmpty()&&confirmed.attachment||pending.plain.equals(confirmed.text))&&!confirmed.undecryptable){finishSend(confirmed);}}
        },e->{loading=false;setThreadStatus(error(e)+" Tap Refresh to retry.");});
    }
    private void markRead(int g,String id,List<NativeChatApi.Message> rows){
        if(paused)return;
        run(g,()->{chat.markRead(id,rows);return true;},x->{},e->{}); // failure does not invalidate loaded history
    }
    private boolean nearBottom(){if(threadScroll==null||thread==null)return true;return thread.getHeight()-threadScroll.getHeight()-threadScroll.getScrollY()<dp(90);}
    private void loadOlder(){
        if(loading||selected==null||!hasOlder||oldest==null)return;
        final int g=generation;final String id=selected.id;final NativeChatApi.Message cursor=oldest;final boolean group=selected.group;loading=true;setThreadStatus("Loading earlier messages…");
        run(g,()->chat.thread(id,group,cursor),page->{loading=false;hasOlder=page.older;if(!page.rows.isEmpty())oldest=page.rows.get(0);for(NativeChatApi.Message m:page.rows)if(!messages.containsKey(m.id))messages.put(m.id,m);setThreadStatus("");renderThread(false,true);markRead(g,id,page.rows);loadReactions(g);},e->{loading=false;setThreadStatus(error(e));});
    }
    private void loadReactions(int g){
        if(selected==null)return;final boolean group=selected.group;final List<NativeChatApi.Message> current=new ArrayList<>(messages.values());
        run(g,()->chat.reactions(current,group),result->{reactionMap=result;renderThread(nearBottom(),false);},e->{});
    }
    private void renderThread(boolean toBottom,boolean preservePrepend){
        if(thread==null||threadScroll==null||selected==null)return;
        final int oldHeight=thread.getHeight(),oldY=threadScroll.getScrollY();
        thread.removeAllViews();
        if(hasOlder){TextView more=control("Load earlier messages",false,this::loadOlder);add(thread,more);space(thread,10);}
        List<NativeChatApi.Message> ordered=new ArrayList<>(messages.values());Collections.sort(ordered,(a,b)->{int c=a.created.compareTo(b.created);return c==0?a.id.compareTo(b.id):c;});
        if(ordered.isEmpty()){space(thread,16);add(thread,label("You're at the beginning of this conversation.",13,secondary,false));}
        String find=threadFilter.trim().toLowerCase(Locale.ROOT);
        if(!find.isEmpty()){List<NativeChatApi.Message> filtered=new ArrayList<>();for(NativeChatApi.Message m:ordered)if(!m.deleted&&m.text.toLowerCase(Locale.ROOT).contains(find))filtered.add(m);ordered=filtered;add(thread,label(ordered.size()+" matches in loaded history",12,secondary,true));space(thread,8);}
        String date="";
        for(NativeChatApi.Message m:ordered){String day=m.created.length()>=10?m.created.substring(0,10):"";if(!day.equals(date)){date=day;TextView d=label(day,11,secondary,true);d.setGravity(Gravity.CENTER);d.setPadding(0,dp(11),0,dp(9));add(thread,d);}add(thread,bubble(m));space(thread,7);}
        final ScrollView sv=threadScroll;final LinearLayout layout=thread;
        sv.post(()->{if(closed||sv!=threadScroll)return;if(toBottom)sv.scrollTo(0,Math.max(0,layout.getHeight()-sv.getHeight()));else if(preservePrepend)sv.scrollTo(0,Math.max(0,oldY+layout.getHeight()-oldHeight));else sv.scrollTo(0,oldY);});
    }
    private View bubble(NativeChatApi.Message m){
        boolean own=chat.actor().equals(m.sender);
        LinearLayout r=column();r.setGravity(own?Gravity.END:Gravity.START);
        LinearLayout bubble=column();bubble.setPadding(dp(12),dp(10),dp(12),dp(8));bubble.setBackground(fill(own?accentSoft:card,17,own?0:border));
        if(m.group&&!own){TextView sender=label(memberNames.getOrDefault(m.sender,"Group member"),11,accent,true);bubble.addView(sender,new LinearLayout.LayoutParams(-2,-2));space(bubble,4);}
        if(!m.replyId.isEmpty()){NativeChatApi.Message target=messages.get(m.replyId);String excerpt=target==null||target.deleted?"Earlier message":target.text;excerpt=excerpt.length()>80?excerpt.substring(0,80)+"…":excerpt;TextView quoted=label("↪ "+excerpt,11,secondary,true);quoted.setMaxLines(2);bubble.addView(quoted,new LinearLayout.LayoutParams(-2,-2));space(bubble,5);}
        TextView text=label(m.text,15,m.undecryptable||m.deleted?secondary:ink,false);
        int screen=activity.getResources().getDisplayMetrics().widthPixels;text.setMaxWidth(Math.max(dp(150),(int)(screen*.70)));text.setTextIsSelectable(false);text.setOnLongClickListener(v->{messageActions(m);return true;});bubble.addView(text,new LinearLayout.LayoutParams(-2,-2));
        if(m.legacy){space(bubble,4);bubble.addView(label("Legacy unencrypted",10,secondary,false),new LinearLayout.LayoutParams(-2,-2));}
        if(m.attachment&&!m.deleted){space(bubble,5);TextView attachment=control("Open "+m.mediaType,false,()->openAttachment(m));bubble.addView(attachment,new LinearLayout.LayoutParams(-1,-2));}
        if(!m.deleted&&!m.undecryptable){bubble.setOnLongClickListener(v->{messageActions(m);return true;});LinearLayout reactions=row();Map<String,Integer> counts=new LinkedHashMap<>();List<NativeChatApi.MsgReaction> rr=reactionMap.get(m.id);if(rr!=null)for(NativeChatApi.MsgReaction x:rr)counts.put(x.emoji,counts.containsKey(x.emoji)?counts.get(x.emoji)+1:1);for(Map.Entry<String,Integer> x:counts.entrySet()){TextView count=control(x.getKey()+" "+x.getValue(),false,()->react(m,x.getKey()));reactions.addView(count,new LinearLayout.LayoutParams(-2,dp(34)));wide(reactions,3);}if(!counts.isEmpty()){space(bubble,4);add(bubble,reactions);}}
        space(bubble,5);TextView time=label(shortTime(m.created)+(own?(m.group?" · Sent":m.read?" · Read":" · Sent"):""),10,secondary,false);time.setGravity(Gravity.END);bubble.addView(time,new LinearLayout.LayoutParams(-1,-2));r.addView(bubble,new LinearLayout.LayoutParams(-2,-2));return r;
    }
    private static String shortTime(String s){if(s==null||s.length()<16)return "";return s.substring(11,16)+" UTC";}
    private void sendText(){
        if(closed||selected==null||sending)return;final String plain=draft.getText().toString().trim();
        if(pending==null&&plain.isEmpty()&&chosen==null)return;
        final NativeChatApi.Conversation c=selected;final int g=generation;sending=true;draft.setEnabled(false);send.setEnabled(false);send.setText("Sending…");discard.setVisibility(View.GONE);setThreadStatus("");
        // Prepare once on the worker. The Pending object stays in memory after
        // timeout so retry uses exactly the same encrypted payload and UUID.
        final NativeChatApi.Pending old=pending;final NativeChatApi.Attachment file=chosen;final String reply=replying==null?null:replying.id;
        run(g,()->old==null?chat.prepare(c.id,c.group,plain,reply,file):old,prepared->{
            pending=prepared;
            run(g,()->chat.send(prepared,c.group?null:c.person.id),this::finishSend,e->{sending=false;send.setEnabled(true);send.setText("Retry");discard.setVisibility(View.VISIBLE);setThreadStatus(error(e)+" Retry preserves the same message ID.");});
        },e->{sending=false;draft.setEnabled(true);send.setEnabled(true);send.setText("Send");setThreadStatus("Message encryption failed. Nothing was sent.");});
    }
    private void finishSend(NativeChatApi.Message m){
        if(closed||selected==null||!selected.id.equals(m.conversation))return;messages.put(m.id,m);pending=null;sending=false;draft.setEnabled(true);draft.setText("");send.setEnabled(true);send.setText("Send");discard.setVisibility(View.GONE);wipeChosen();attachmentBanner.setVisibility(View.GONE);replying=null;replyBanner.setVisibility(View.GONE);setThreadStatus("");renderThread(true,false);
        ((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(draft.getWindowToken(),0);schedule();
    }
    private void confirmDiscard(){
        if(pending==null||sending)return;
        new AlertDialog.Builder(activity).setTitle("Dismiss pending draft?").setMessage("A connection failure can happen after a message was saved. Refresh the conversation before sending a replacement.").setNegativeButton("Keep retry",null).setPositiveButton("Dismiss",(d,w)->{NativeChatApi.Pending discarded=pending;pending=null;if(discarded!=null)try{io.execute(()->chat.discard(discarded));}catch(Exception ignored){}wipeChosen();attachmentBanner.setVisibility(View.GONE);replying=null;replyBanner.setVisibility(View.GONE);draft.setEnabled(true);draft.setText("");send.setText("Send");discard.setVisibility(View.GONE);setThreadStatus("");refreshThread(true);}).show();
    }
    private void messageActions(NativeChatApi.Message m){
        if(m.deleted||m.undecryptable||sending||pending!=null)return;
        final String[] choices=NativeFeatures.PRIVATE_CHAT_MIGRATION_READY?new String[]{"Reply","❤️","😂","😮","😢","👍","🔥"}:new String[]{"Reply"};
        new AlertDialog.Builder(activity).setTitle("Message actions").setItems(choices,(d,index)->{
            if(index==0){replying=m;String excerpt=m.text.length()>60?m.text.substring(0,60)+"…":m.text;replyBanner.setText("↪ Reply: "+excerpt+"  ×");replyBanner.setVisibility(View.VISIBLE);draft.requestFocus();}
            else react(m,choices[index]);
        }).setNegativeButton("Cancel",null).show();
    }
    private void react(NativeChatApi.Message m,String emoji){if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){message("Reactions need the staged server update.");return;}final int g=generation;run(g,()->{chat.react(m,emoji);return true;},x->loadReactions(g),e->message(error(e)));}
    private void wipeChosen(){if(chosen!=null)Arrays.fill(chosen.bytes,(byte)0);chosen=null;}
    private void choose(NativeChatApi.Attachment attachment){if(closed||selected==null){Arrays.fill(attachment.bytes,(byte)0);return;}wipeChosen();chosen=attachment;attachmentBanner.setText("📎 "+attachment.filename+"  ×");attachmentBanner.setVisibility(View.VISIBLE);setThreadStatus("Attachment selected. Tap Send when ready.");}
    private void pickAttachment(){
        if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)return;
        if(selected==null||sending||pending!=null||recorder!=null)return;pickerThread=selected.id;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{activity.startActivityForResult(intent,PICK_ATTACHMENT);}catch(Exception e){message("No file picker is available.");}
    }
    boolean handleActivityResult(int request,int result,Intent data){
        if(request!=PICK_ATTACHMENT&&request!=SAVE_ATTACHMENT)return false;
        if(closed||selected==null||result!=Activity.RESULT_OK||data==null||data.getData()==null)return true;
        Uri uri=data.getData();final int g=generation;
        if(request==PICK_ATTACHMENT){if(!selected.id.equals(pickerThread))return true;setThreadStatus("Reading attachment…");
            run(g,()->readAttachment(uri),this::choose,e->setThreadStatus("Couldn't read file. Choose one under 20 MB."));}
        else{NativeChatApi.Message saved=saving;saving=null;if(saved==null||!saved.conversation.equals(selected.id))return true;
            run(g,()->{byte[] bytes=chat.download(saved);try(OutputStream out=activity.getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("No destination");out.write(bytes);}finally{Arrays.fill(bytes,(byte)0);}return true;},x->message("Attachment saved"),e->message("Couldn't save the attachment."));}
        return true;
    }
    private NativeChatApi.Attachment readAttachment(Uri uri)throws Exception{
        ContentResolver resolver=activity.getContentResolver();String name="attachment";String mime=resolver.getType(uri);
        try(Cursor cursor=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(cursor!=null&&cursor.moveToFirst()){if(!cursor.isNull(0))name=cursor.getString(0);if(!cursor.isNull(1)&&cursor.getLong(1)>NativeChatApi.MAX_ATTACHMENT)throw new IOException("File too large");}}
        try(InputStream in=resolver.openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException("Couldn't read file");byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>NativeChatApi.MAX_ATTACHMENT)throw new IOException("File too large");out.write(buffer,0,n);}return new NativeChatApi.Attachment(out.toByteArray(),name,mime);}
    }
    private void voiceAction(){
        if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)return;
        if(selected==null||sending||pending!=null)return;if(recorder!=null){stopRecord(true);return;}
        recordThread=selected.id;
        if(Build.VERSION.SDK_INT>=23&&activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){activity.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},RECORD_PERMISSION);return;}
        startRecord();
    }
    boolean handleRequestPermissionsResult(int request,String[] permissions,int[] grants){
        if(request!=RECORD_PERMISSION)return false;
        if(!closed&&selected!=null&&selected.id.equals(recordThread)&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)startRecord();else message("Microphone permission is required to record voice.");return true;
    }
    private void startRecord(){
        if(closed||selected==null||!selected.id.equals(recordThread)||recorder!=null)return;
        try{recordingFile=File.createTempFile("prangon_voice_",".m4a",activity.getCacheDir());MediaRecorder r=new MediaRecorder();recorder=r;r.setAudioSource(MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(64000);r.setAudioSamplingRate(44100);r.setMaxDuration(60000);r.setMaxFileSize(NativeChatApi.MAX_ATTACHMENT);r.setOutputFile(recordingFile.getAbsolutePath());r.setOnInfoListener((mr,what,extra)->{if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED||what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)handler.post(()->stopRecord(true));});r.prepare();r.start();recordBtn.setText("■ Stop");setThreadStatus("Recording voice… max 60 seconds.");}
        catch(Exception e){stopRecord(false);message("Couldn't start microphone.");}
    }
    private void stopRecord(boolean keep){
        MediaRecorder r=recorder;recorder=null;File file=recordingFile;recordingFile=null;boolean good=false;
        if(r!=null){try{r.stop();good=true;}catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}}
        if(recordBtn!=null)recordBtn.setText("Record voice");
        if(!keep||!good||file==null||closed||selected==null||!selected.id.equals(recordThread)){if(file!=null)file.delete();return;}
        final int g=generation;final File source=file;
        run(g,()->{try(InputStream in=new FileInputStream(source);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>NativeChatApi.MAX_ATTACHMENT)throw new IOException("Recording too large");out.write(b,0,n);}return new NativeChatApi.Attachment(out.toByteArray(),"voice_"+System.currentTimeMillis()+".m4a","audio/mp4");}finally{source.delete();}},this::choose,e->message("Couldn't prepare voice recording."));
    }
    private void stopPlayback(){if(playback!=null){try{playback.stopPlayback();}catch(Exception ignored){}playback=null;}}
    private void openAttachment(NativeChatApi.Message m){
        if(m.deleted||!m.attachment)return;final int g=generation;
        if("file".equals(m.mediaType)){requestSave(m);return;}
        if("image".equals(m.mediaType)){
            run(g,()->{byte[] bytes=chat.download(m);try{BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);options.inSampleSize=Math.max(1,Math.max(options.outWidth,options.outHeight)/1200);options.inJustDecodeBounds=false;Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(bitmap==null)throw new IOException("Invalid image");return bitmap;}finally{Arrays.fill(bytes,(byte)0);}},bitmap->{ImageView image=new ImageView(activity);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setMaxHeight(dp(520));mediaDialog=new AlertDialog.Builder(activity).setTitle("Photo").setView(image).setPositiveButton("Close",null).setNeutralButton("Save",(d,w)->requestSave(m)).create();mediaDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();mediaDialog=null;});mediaDialog.show();},e->message("Attachment unavailable."));
        }else{
            run(g,()->chat.mediaUrl(m),url->{VideoView video=new VideoView(activity);playback=video;LinearLayout box=column();box.setPadding(dp(12),dp(12),dp(12),dp(12));box.addView(video,new LinearLayout.LayoutParams(-1,dp("audio".equals(m.mediaType)?130:320)));MediaController controls=new MediaController(activity);controls.setAnchorView(video);video.setMediaController(controls);video.setOnErrorListener((p,what,extra)->{message("This media format may not be supported on this device.");return true;});add(box,control("Play / pause",false,()->{if(video.isPlaying())video.pause();else video.start();}));mediaDialog=new AlertDialog.Builder(activity).setTitle("audio".equals(m.mediaType)?"Voice message":"Video").setView(box).setPositiveButton("Close",null).setNeutralButton("Save",(d,w)->requestSave(m)).create();mediaDialog.setOnDismissListener(d->{stopPlayback();mediaDialog=null;});mediaDialog.show();video.setVideoURI(Uri.parse(url));},e->message("Attachment unavailable."));
        }
    }
    private void requestSave(NativeChatApi.Message m){
        saving=m;String name=m.mediaUrl.substring(m.mediaUrl.lastIndexOf('/')+1).replaceAll("[^A-Za-z0-9._-]","_");if(name.isEmpty())name="attachment";if(name.length()>120)name=name.substring(0,120);Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name);
        try{activity.startActivityForResult(intent,SAVE_ATTACHMENT);}catch(Exception e){saving=null;message("No document destination is available.");}
    }
}
