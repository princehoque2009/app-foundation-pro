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
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
import android.view.MotionEvent;
import android.util.LruCache;
import org.json.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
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
    private final SupabaseApi api;
    private final NativeDesign design;
    private final ExecutorService imageIo=Executors.newFixedThreadPool(2);
    private final AvatarLoader avatars;
    private final NativeSocialExtrasDialog notesDialog;
    private NativeSocialExtrasDialog.NoteData noteData;
    private Runnable openProfile,openStory,openNotifications,openHelp;
    private int navTab=0;
    private String chatFilter="All",noteDraft="";
    private boolean callsLoading;
    private String callsError="";
    private List<CallRow> callRows=new ArrayList<>();
    private NativeChatApi.Person self;
    private final android.content.SharedPreferences flags;
    void setHostActions(Runnable profile,Runnable story,Runnable notifications,Runnable help){openProfile=profile;openStory=story;openNotifications=notifications;openHelp=help;if(selected==null)showList();}
    private static final class CallRow {final String id,conversation,type,status,created;final boolean outgoing;final NativeChatApi.Person person;CallRow(String id,String conversation,String type,String status,String created,boolean outgoing,NativeChatApi.Person person){this.id=id;this.conversation=conversation;this.type=type;this.status=status;this.created=created;this.outgoing=outgoing;this.person=person;}}

    private final Runnable exit,authExpired;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinearLayout root,header,main;
    private final int background,card,ink,secondary,soft,border,accent=NativeDesign.ACCENT,accentSoft;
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
    private TextView status,send,discard,unreadBadge;
    private NativeChatApi.Message oldest;
    private interface Job<T>{T work()throws Exception;}
    private interface Done<T>{void run(T value);}
    private final Runnable poll=new Runnable(){public void run(){
        if(closed||paused||!started)return;
        if(!loading&&!sending){if(selected==null){if(navTab==1)refreshCalls();else if(navTab==0||navTab==2)refreshList(false);}else refreshThread(false);}
        schedule();
    }};
    NativeMessenger(Activity activity,SupabaseApi api,Runnable exit,Runnable authExpired){
        this.activity=activity;this.api=api;this.exit=exit;this.authExpired=authExpired;chat=new NativeChatApi(api);
        design=new NativeDesign(activity);avatars=new AvatarLoader(activity,design,imageIo);
        notesDialog=new NativeSocialExtrasDialog(activity,api,io,avatars);
        notesDialog.setOnNotesChanged(()->refreshNotes());
        notesDialog.setReplyLauncher((owner,text)->{noteDraft=text;openFriend(owner);});
        flags=activity.getSharedPreferences("prangon-messenger-flags:"+chat.actor(),Context.MODE_PRIVATE);
        dark=(activity.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        background=design.bg;card=design.card;ink=design.ink;secondary=design.muted;soft=design.soft;border=design.line;accentSoft=design.accentSoft;
        root=column();root.setBackgroundColor(background);header=row();header.setPadding(dp(12),dp(12),dp(14),dp(8));header.setBackgroundColor(background);
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));main=column();root.addView(main,new LinearLayout.LayoutParams(-1,0,1));
        showList();
    }
    View view(){return root;}
    void start(){if(closed||started)return;started=true;refreshList(true);schedule();}
    void pause(){notesDialog.pause();paused=true;handler.removeCallbacks(poll);if(recorder!=null)stopRecord(false);stopPlayback();}
    void resume(){if(closed)return;paused=false;if(started&&!loading&&!sending){if(selected==null){if(navTab==1)refreshCalls();else if(navTab==0||navTab==2)refreshList(false);}else refreshThread(false);}schedule();}
    void close(){if(closed)return;closed=true;notesDialog.clear();avatars.clear();imageIo.shutdownNow();generation++;handler.removeCallbacksAndMessages(null);if(recorder!=null)stopRecord(false);stopPlayback();if(mediaDialog!=null){try{mediaDialog.dismiss();}catch(Exception ignored){}}io.shutdownNow();chat.clear();messages.clear();conversations.clear();contacts.clear();groups.clear();reactionMap.clear();memberNames.clear();wipeChosen();if(pending!=null&&pending.attachment!=null)Arrays.fill(pending.attachment.bytes,(byte)0);pending=null;if(draft!=null)draft.setText("");root.removeAllViews();}
    boolean back(){
        if(selected==null){if(navTab!=0){switchTab(0);return true;}return false;}
        if(sending||pending!=null){new AlertDialog.Builder(activity).setTitle("Leave this conversation?").setMessage("The last send may already have been saved. Return to the thread and refresh before sending it again.").setNegativeButton("Stay",null).setPositiveButton("Leave",(d,w)->leaveThread()).show();}
        else if(recorder!=null){stopRecord(false);leaveThread();}else leaveThread();
        return true;
    }
    void openFriend(String userId){
        if(closed)return;started=true;if(sending||pending!=null){message("Finish or dismiss the pending message first.");return;}
        final int g=++generation;selected=null;loading=true;main.removeAllViews();setTitle("Messages",this::leaveThread,null);
        add(main,statusView("Opening conversation…"));
        run(g,()->{chat.validateAccount();return chat.openFriend(userId);},c->{loading=false;showThread(c);},e->{loading=false;noteDraft="";showList();setListStatus(error(e));});schedule();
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
    private void leaveThread(){generation++;callsLoading=false;loading=false;sending=false;if(recorder!=null)stopRecord(false);stopPlayback();wipeChosen();if(pending!=null&&pending.attachment!=null)Arrays.fill(pending.attachment.bytes,(byte)0);pending=null;selected=null;replying=null;threadFilter="";noteDraft="";navTab=0;messages.clear();memberNames.clear();reactionMap.clear();oldest=null;hasOlder=false;showList();refreshList(false);}
    private int dp(float v){return Math.round(v*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1);t.setTypeface(NativeDesign.font(activity,bold));return t;}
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
    private View icon(String key,int color){return glyph(activity,design,key,color);}
    private FrameLayout iconButton(String icon,String description,boolean shaded,Runnable action){
        FrameLayout frame=new FrameLayout(activity);if(shaded)frame.setBackground(fill(soft,100,0));View symbol=icon(icon,ink);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.CENTER);frame.addView(symbol,p);frame.setContentDescription(description);frame.setClickable(true);frame.setFocusable(true);frame.setOnClickListener(v->action.run());return frame;
    }
    private void showListHeader(){
        header.removeAllViews();header.setPadding(dp(12),dp(14),dp(14),dp(8));header.setBackgroundColor(background);
        if(navTab==0){
            header.addView(iconButton("Back","Back to home",false,exit),new LinearLayout.LayoutParams(dp(36),dp(40)));wide(header,7);
            View portrait=avatars.avatar(self==null?"You":self.name,self==null?"":self.avatar,36);
            portrait.setContentDescription("Your profile");portrait.setClickable(true);portrait.setOnClickListener(v->{if(openProfile!=null)openProfile.run();else showOwnProfile();});
            header.addView(portrait,new LinearLayout.LayoutParams(dp(36),dp(36)));wide(header,10);
        }
        String title=navTab==0?"Chats":navTab==1?"Calls":navTab==2?"People":"Settings";
        TextView titleText=label(title,navTab==0?26:28,ink,true);titleText.setTypeface(NativeDesign.weight(activity,800));titleText.setLetterSpacing(-.035f);header.addView(titleText,new LinearLayout.LayoutParams(0,-2,1));
        if(navTab==0){
            if(openStory!=null){header.addView(iconButton("Camera","Camera — create story",true,openStory),new LinearLayout.LayoutParams(dp(40),dp(40)));wide(header,8);}
            header.addView(iconButton("Pen","New chat",true,()->{switchTab(2);if(search!=null){search.requestFocus();((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);}}),new LinearLayout.LayoutParams(dp(40),dp(40)));
        }else header.addView(iconButton("Back","Back to chats",false,()->switchTab(0)),new LinearLayout.LayoutParams(dp(40),dp(40)));
    }
    private void showOwnProfile(){String name=self==null?"Your profile":self.name;new AlertDialog.Builder(activity).setTitle(name).setMessage(self==null?"Open Profile from the home screen.":"@"+self.username).setPositiveButton("Close",null).show();}
    private void switchTab(int tab){if(closed)return;navTab=tab;contactsTab=tab==2;groupsTab=false;filter="";showList();if(tab==1)refreshCalls();else if(tab==0||tab==2)refreshList(false);}
    private boolean flag(String id,String name){return flags.getBoolean(id+":"+name,false);}
    private void toggleFlag(String id,String name){flags.edit().putBoolean(id+":"+name,!flag(id,name)).apply();renderList();}
    private void showConversationActions(NativeChatApi.Conversation c){
        if(c==null||c.group)return;
        new AlertDialog.Builder(activity).setTitle(c.person.name).setItems(new String[]{flag(c.id,"pinned")?"Unpin chat":"Pin chat",flag(c.id,"favourite")?"Remove favourite":"Add to favourites"},(d,i)->toggleFlag(c.id,i==0?"pinned":"favourite")).setNegativeButton("Cancel",null).show();
    }
    private void refreshNotes(){final int g=generation;run(g,notesDialog::loadNotes,data->{noteData=data;if(selected==null&&navTab==0)renderList();},e->{});}
    private void showList(){
        selected=null;main.removeAllViews();showListHeader();
        if(navTab==0||navTab==2){
            LinearLayout intro=column();intro.setPadding(dp(16),dp(3),dp(16),dp(12));
            LinearLayout searchBar=row();searchBar.setPadding(dp(12),0,dp(12),0);searchBar.setBackground(fill(soft,12,0));searchBar.addView(icon("Search",secondary),new LinearLayout.LayoutParams(dp(18),dp(18)));wide(searchBar,7);
            search=new EditText(activity);search.setSingleLine(true);search.setTextSize(14.5f);search.setTypeface(NativeDesign.font(activity,false));search.setTextColor(ink);search.setHintTextColor(secondary);search.setHint("Search");search.setPadding(0,0,0,0);search.setBackgroundColor(Color.TRANSPARENT);search.setText(filter);search.setContentDescription("Search conversations");searchBar.addView(search,new LinearLayout.LayoutParams(0,dp(44),1));add(intro,searchBar);add(main,intro);
            search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){filter=s.toString();renderList();}public void afterTextChanged(Editable e){}});
        }else if(navTab==1){TextView sub=label("Recent voice & video calls",13,secondary,false);sub.setPadding(dp(16),0,dp(16),dp(12));add(main,sub);}
        View divider=new View(activity);divider.setBackgroundColor(border);main.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        status=statusView("");status.setVisibility(View.GONE);add(main,status);
        FrameLayout panel=new FrameLayout(activity);main.addView(panel,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView sv=new ScrollView(activity);sv.setFillViewport(false);sv.setVerticalScrollBarEnabled(false);list=column();list.setPadding(dp(12),dp(6),dp(12),dp(98));sv.addView(list,new ScrollView.LayoutParams(-1,-2));panel.addView(sv,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout nav=row();nav.setPadding(dp(5),dp(5),dp(5),dp(5));nav.setBackground(design.lens(false));nav.setElevation(dp(8));
        String[] labels={"Chats","Calls","People","Settings"};String[] icons={"Chats","Phone","Users","Settings2"};
        for(int i=0;i<labels.length;i++){final int idx=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(dp(3),dp(5),dp(3),dp(5));if(i==navTab)item.setBackground(design.lens(true));FrameLayout well=new FrameLayout(activity);well.addView(icon(icons[i],i==navTab?accent:ink),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
            if(i==0){unreadBadge=label("",9,Color.WHITE,true);unreadBadge.setGravity(Gravity.CENTER);unreadBadge.setBackground(fill(accent,20,0));well.addView(unreadBadge,new FrameLayout.LayoutParams(dp(17),dp(17),Gravity.TOP|Gravity.END));updateUnreadBadge();}
            item.addView(well,new LinearLayout.LayoutParams(dp(34),dp(31)));TextView name=label(labels[i],11,ink,true);name.setGravity(Gravity.CENTER);item.addView(name,new LinearLayout.LayoutParams(-1,-2));item.setContentDescription(labels[i]);item.setSelected(i==navTab);item.setClickable(true);item.setFocusable(true);item.setOnClickListener(v->switchTab(idx));nav.addView(item,new LinearLayout.LayoutParams(0,dp(62),1));if(i<3)wide(nav,3);}
        FrameLayout.LayoutParams nlp=new FrameLayout.LayoutParams(-1,dp(72),Gravity.BOTTOM);nlp.setMargins(dp(12),0,dp(12),dp(12));panel.addView(nav,nlp);
        renderList();
    }
    private void switchContacts(boolean next){switchMode(next?1:0);}
    private void switchMode(int mode){if(mode==2&&!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){message("Group chat needs the staged server update.");return;}navTab=mode==1?2:0;contactsTab=mode==1;groupsTab=mode==2;filter="";showList();if((contactsTab&&contacts.isEmpty()||groupsTab&&groups.isEmpty())&&!loading)refreshList(true);}
    private void setListStatus(String text){if(status==null)return;status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);}
    private static final class Listing{final List<NativeChatApi.Conversation> conv,groups;final List<NativeChatApi.Person> people;final String groupError;final NativeSocialExtrasDialog.NoteData notes;final NativeChatApi.Person self;Listing(List<NativeChatApi.Conversation> a,List<NativeChatApi.Person> b,List<NativeChatApi.Conversation> g,String e,NativeSocialExtrasDialog.NoteData notes,NativeChatApi.Person self){conv=a;people=b;groups=g;groupError=e;this.notes=notes;this.self=self;}}
    private void refreshList(boolean showLoading){
        if(closed||selected!=null||loading)return;loading=true;final int g=generation;
        if(showLoading)setListStatus("Loading conversations…");
        run(g,()->{chat.validateAccount();List<NativeChatApi.Conversation> direct=chat.conversations();List<NativeChatApi.Person> people=chat.contacts();List<NativeChatApi.Conversation> groups=new ArrayList<>();String error="";try{if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)groups=chat.groups();}catch(Exception e){error="Group chat service is unavailable."; }NativeSocialExtrasDialog.NoteData notes=null;NativeChatApi.Person me=null;try{notes=notesDialog.loadNotes();me=notes.self;}catch(Exception ignored){try{me=new NativeChatApi.Person(api.profile(chat.actor()));}catch(Exception ignored2){}}return new Listing(direct,people,groups,error,notes,me);},result->{loading=false;conversations=result.conv;contacts=result.people;groups=result.groups;groupError=result.groupError;if(result.notes!=null)noteData=result.notes;if(result.self!=null)self=result.self;showListHeader();setListStatus(groupsTab?groupError:"");renderList();},e->{loading=false;setListStatus(error(e)+" Tap Refresh to retry.");});
    }
    private boolean matches(NativeChatApi.Person p){String f=filter.trim().toLowerCase(Locale.ROOT);if(f.startsWith("@"))f=f.substring(1);return f.isEmpty()||p.name.toLowerCase(Locale.ROOT).contains(f)||p.username.toLowerCase(Locale.ROOT).contains(f);}
    private TextView initials(NativeChatApi.Person p){String name=p.name.trim();String ch=name.isEmpty()?"P":new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT);TextView a=label(ch,19,accent,true);a.setGravity(Gravity.CENTER);a.setBackground(fill(accentSoft,40,0));return a;}
    private void updateUnreadBadge(){if(unreadBadge==null)return;int n=0;for(NativeChatApi.Conversation c:conversations)if(c.unread)n++;unreadBadge.setText(n>99?"99+":String.valueOf(n));unreadBadge.setVisibility(n==0?View.GONE:View.VISIBLE);}
    private void renderList(){
        if(list==null||selected!=null)return;updateUnreadBadge();list.removeAllViews();int shown=0;
        if(navTab==1){renderCalls();return;}if(navTab==3){renderSettings();return;}
        if(navTab==0){
            add(list,notesDialog.notesStrip(noteData));View separator=new View(activity);separator.setBackgroundColor(border);list.addView(separator,new LinearLayout.LayoutParams(-1,dp(1)));
            HorizontalScrollView hs=new HorizontalScrollView(activity);hs.setHorizontalScrollBarEnabled(false);LinearLayout chips=row();chips.setPadding(dp(4),dp(8),dp(4),dp(8));
            List<String> fs=new ArrayList<>(Arrays.asList("All","Unread","Pinned","Favourites"));if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)fs.add("Groups");
            for(String f:fs){boolean current=groupsTab?f.equals("Groups"):f.equals(chatFilter);String visible=f;if(f.equals("Unread")){int count=0;for(NativeChatApi.Conversation c:conversations)if(c.unread)count++;if(count>0)visible+=" · "+count;}
                TextView chip=label(visible,12,current?Color.WHITE:secondary,true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(13),0,dp(13),0);chip.setBackground(fill(current?accent:soft,100,0));chip.setSelected(current);chip.setOnClickListener(v->{groupsTab=f.equals("Groups");chatFilter=groupsTab?"All":f;renderList();});chips.addView(chip,new LinearLayout.LayoutParams(-2,dp(36)));wide(chips,5);}
            hs.addView(chips);add(list,hs);
            if(groupsTab&&NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){add(list,control("New group",true,this::createGroupDialog));space(list,5);}
        }

        if(groupsTab){for(NativeChatApi.Conversation group:groups){if(!filter.trim().isEmpty()&&!group.title.toLowerCase(Locale.ROOT).contains(filter.trim().toLowerCase(Locale.ROOT)))continue;shown++;LinearLayout item=row();item.setPadding(dp(14),dp(14),dp(14),dp(14));item.setBackground(design.ripple(background,16));TextView icon=label("▦",22,accent,true);icon.setGravity(Gravity.CENTER);icon.setBackground(fill(accentSoft,15,0));item.addView(icon,new LinearLayout.LayoutParams(dp(48),dp(48)));wide(item,11);LinearLayout name=column();add(name,label(group.title,16,ink,true));space(name,5);add(name,label("Group chat",12,secondary,false));item.addView(name,new LinearLayout.LayoutParams(0,-2,1));item.addView(label("›",22,secondary,false));item.setClickable(true);item.setFocusable(true);item.setOnClickListener(v->openGroup(group.id));add(list,item);space(list,8);}}
        else if(contactsTab){for(NativeChatApi.Person p:contacts)if(matches(p)){shown++;list.addView(personRow(p,"Tap to open a direct conversation","",false,()->openFriend(p.id)));}}
        else{List<NativeChatApi.Conversation> sorted=new ArrayList<>(conversations);Collections.sort(sorted,(a,b)->Boolean.compare(flag(b.id,"pinned"),flag(a.id,"pinned")));
            for(NativeChatApi.Conversation c:sorted)if(matches(c.person)&&(!chatFilter.equals("Unread")||c.unread)&&(!chatFilter.equals("Pinned")||flag(c.id,"pinned"))&&(!chatFilter.equals("Favourites")||flag(c.id,"favourite"))){shown++;String sub=c.last==null?"@"+c.person.username:preview(c.last);View row=personRow(c.person,sub,shortTime(c.updated),c.unread,()->verifyOpen(c));row.setOnLongClickListener(v->{showConversationActions(c);return true;});list.addView(row);}}
        if(shown==0){LinearLayout empty=column();empty.setPadding(dp(18),dp(28),dp(18),dp(28));empty.setBackground(fill(background,18,0));add(empty,label(filter.trim().isEmpty()?(groupsTab?"No groups yet":contactsTab?"No followed contacts":"No conversations yet"):"No matching people",17,ink,true));space(empty,8);add(empty,label(groupsTab?"Create a group with people you follow.":contactsTab?"Follow people in Prangon to start a chat.":"Find someone in People to start a private conversation.",13,secondary,false));if(!contactsTab&&!groupsTab){space(empty,12);add(empty,control("Find a contact",true,()->switchContacts(true)));}add(list,empty);}
        
    }
    private void refreshCalls(){
        if(closed||callsLoading||navTab!=1)return;callsLoading=true;final int g=generation;
        run(g,()->{
            chat.validateAccount();String actor=chat.actor();
            JSONArray rows=api.list("call_invites","select","id,caller_id,receiver_id,conversation_id,call_type,status,created_at","or","(caller_id.eq."+actor+",receiver_id.eq."+actor+")","order","created_at.desc","limit","60");
            Map<String,NativeChatApi.Person> cache=new HashMap<>();for(NativeChatApi.Person p:contacts)cache.put(p.id,p);for(NativeChatApi.Conversation c:conversations)cache.put(c.person.id,c.person);
            List<CallRow> output=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String caller=SupabaseApi.uuid(row.getString("caller_id")),receiver=SupabaseApi.uuid(row.getString("receiver_id"));if(!actor.equals(caller)&&!actor.equals(receiver))continue;String other=actor.equals(caller)?receiver:caller;NativeChatApi.Person person=cache.get(other);if(person==null){try{person=new NativeChatApi.Person(api.profile(other));cache.put(other,person);}catch(Exception ignored){continue;}}output.add(new CallRow(SupabaseApi.uuid(row.getString("id")),SupabaseApi.uuid(row.getString("conversation_id")),row.optString("call_type"),row.optString("status"),row.optString("created_at"),actor.equals(caller),person));}
            return output;
        },data->{callsLoading=false;callsError="";callRows=data;if(navTab==1&&selected==null)renderList();},e->{callsLoading=false;callsError="Couldn't load recent calls. Try again.";if(navTab==1&&selected==null)renderList();});
    }
    private void renderCalls(){
        if(callsError.length()>0){add(list,statusView(callsError));add(list,control("Retry",false,this::refreshCalls));}
        if(callRows.isEmpty()){LinearLayout empty=column();empty.setPadding(dp(18),dp(34),dp(18),dp(24));empty.setGravity(Gravity.CENTER);empty.addView(icon("Phone",secondary),new LinearLayout.LayoutParams(dp(48),dp(48)));space(empty,12);TextView title=label(callsLoading?"Loading calls…":"No calls yet",17,ink,true);title.setGravity(Gravity.CENTER);add(empty,title);TextView detail=label("Your recent voice and video calls appear here.",13,secondary,false);detail.setGravity(Gravity.CENTER);space(empty,7);add(empty,detail);add(list,empty);return;}
        for(CallRow c:callRows){LinearLayout r=row();r.setPadding(dp(10),dp(11),dp(10),dp(11));r.setBackground(design.ripple(background,16));r.addView(avatars.avatar(c.person.name,c.person.avatar,48),new LinearLayout.LayoutParams(dp(48),dp(48)));wide(r,12);LinearLayout col=column();add(col,label(c.person.name,15,ink,true));space(col,4);String type="video".equals(c.type)?"Video":"Voice";String direction=c.outgoing?"Outgoing":"Incoming";String status=Arrays.asList("rejected","expired","busy").contains(c.status)?" · "+c.status:"";add(col,label(direction+" "+type.toLowerCase(Locale.ROOT)+status+" · "+shortTime(c.created),12,secondary,false));r.addView(col,new LinearLayout.LayoutParams(0,-2,1));if(callLauncher!=null){r.addView(iconButton("video".equals(c.type)?"Video":"Phone","Call "+c.person.name,true,()->callLauncher.start(c.person.id,c.conversation,"video".equals(c.type),c.person.name)),new LinearLayout.LayoutParams(dp(40),dp(40)));}add(list,r);}
    }
    private View settingRow(String iconName,String title,String detail,Runnable action){
        LinearLayout row=row();row.setPadding(dp(14),dp(12),dp(14),dp(12));FrameLayout glyphBox=new FrameLayout(activity);glyphBox.setBackground(fill(accentSoft,100,0));glyphBox.addView(icon(iconName,accent),new FrameLayout.LayoutParams(dp(19),dp(19),Gravity.CENTER));row.addView(glyphBox,new LinearLayout.LayoutParams(dp(36),dp(36)));wide(row,12);LinearLayout lines=column();add(lines,label(title,14.5f,ink,true));space(lines,4);add(lines,label(detail,12,secondary,false));row.addView(lines,new LinearLayout.LayoutParams(0,-2,1));row.addView(icon("ChevronRight",secondary),new LinearLayout.LayoutParams(dp(18),dp(18)));row.setClickable(true);row.setOnClickListener(v->action.run());return row;
    }
    private void renderSettings(){
        LinearLayout profile=row();profile.setPadding(dp(16),dp(16),dp(16),dp(16));profile.setBackground(fill(card,24,border));profile.addView(avatars.avatar(self==null?"You":self.name,self==null?"":self.avatar,56),new LinearLayout.LayoutParams(dp(56),dp(56)));wide(profile,14);LinearLayout names=column();add(names,label(self==null?"Your profile":self.name,16,ink,true));space(names,4);add(names,label(self==null?"View profile":"@"+self.username+" · View profile",12,secondary,false));profile.addView(names,new LinearLayout.LayoutParams(0,-2,1));profile.addView(icon("ChevronRight",secondary),new LinearLayout.LayoutParams(dp(18),dp(18)));profile.setOnClickListener(v->{if(openProfile!=null)openProfile.run();else showOwnProfile();});add(list,profile);space(list,16);
        LinearLayout panel=column();panel.setBackground(fill(card,24,border));if(openNotifications!=null){add(panel,settingRow("Inbox","Notifications","Sounds, previews and alerts",openNotifications));}
        add(panel,settingRow("Lock","Close Friends","Manage your note audience",notesDialog::openCloseFriends));
        add(panel,settingRow("Info","Security","Message encryption and storage",()->new AlertDialog.Builder(activity).setTitle("Message security").setMessage("Messages are encrypted before sending. This app uses the conversation ID encryption protocol, not end-to-end key exchange. Web-only hidden and disappearing preferences do not currently sync.").setPositiveButton("Done",null).show()));
        add(panel,settingRow("Music","Notes","24-hour updates and music",notesDialog::openNotes));if(openHelp!=null)add(panel,settingRow("Info","Help & support","Open help",openHelp));add(list,panel);space(list,16);add(list,control("Back to chats",false,()->switchTab(0)));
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
        LinearLayout r=row();r.setPadding(dp(10),dp(10),dp(10),dp(10));r.setBackground(design.ripple(background,16));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,0,0,dp(4));r.setLayoutParams(lp);
        r.addView(avatars.avatar(p.name,p.avatar,48),new LinearLayout.LayoutParams(dp(48),dp(48)));wide(r,12);LinearLayout lines=column();
        TextView name=label(p.name+(p.verified?"  ✓":""),15,ink,unread);name.setMaxLines(1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);add(lines,name);space(lines,3);
        TextView sub=label(preview,13,unread?ink:secondary,unread);sub.setMaxLines(1);sub.setEllipsize(android.text.TextUtils.TruncateAt.END);add(lines,sub);r.addView(lines,new LinearLayout.LayoutParams(0,-2,1));
        if(!at.isEmpty()||unread){LinearLayout right=column();right.setGravity(Gravity.END);if(!at.isEmpty())add(right,label(at,11,unread?accent:secondary,unread));if(unread){space(right,4);TextView dot=label("•",13,Color.WHITE,true);dot.setGravity(Gravity.CENTER);dot.setBackground(fill(accent,30,0));right.addView(dot,new LinearLayout.LayoutParams(dp(20),dp(20)));}r.addView(right,new LinearLayout.LayoutParams(-2,-2));}
        r.setClickable(true);r.setFocusable(true);r.setContentDescription("Open conversation with "+p.name);r.setOnClickListener(v->click.run());return r;
    }
    private void verifyOpen(NativeChatApi.Conversation c){
        if(closed||selected!=null)return;final int g=++generation;loading=true;setListStatus("Opening conversation…");
        run(g,()->{chat.validateAccount();if(!chat.isDirect(c.id,c.person.id))throw new SupabaseApi.ApiError(403,"Conversation unavailable");return c;},result->{loading=false;showThread(result);},e->{loading=false;setListStatus(error(e));});
    }
    private void showThread(NativeChatApi.Conversation c){
        generation++;selected=c;callsLoading=false;messages.clear();pending=null;loading=false;sending=false;hasOlder=false;oldest=null;main.removeAllViews();
        header.removeAllViews();header.setPadding(dp(8),dp(8),dp(8),dp(8));header.setBackgroundColor(card);
        header.addView(iconButton("Back","Back to chats",false,()->back()),new LinearLayout.LayoutParams(dp(36),dp(36)));wide(header,5);
        FrameLayout ring=new FrameLayout(activity);ring.setPadding(dp(2),dp(2),dp(2),dp(2));ring.setBackground(design.coralGradient(100));ring.addView(avatars.avatar(c.group?c.title:c.person.name,c.group?"":c.person.avatar,36),new FrameLayout.LayoutParams(-1,-1));header.addView(ring,new LinearLayout.LayoutParams(dp(40),dp(40)));wide(header,8);
        LinearLayout name=column();TextView title=label(c.group?c.title:c.person.name+(c.person.verified?" ✓":""),14.5f,ink,true);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(name,title);space(name,3);TextView subtitle=label(c.group?"Group chat":"@"+c.person.username,11,secondary,false);subtitle.setMaxLines(1);add(name,subtitle);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(!c.group&&callLauncher!=null){header.addView(iconButton("Phone","Voice call",false,()->startCallFromThread(c,false)),new LinearLayout.LayoutParams(dp(36),dp(36)));header.addView(iconButton("Video","Video call",false,()->startCallFromThread(c,true)),new LinearLayout.LayoutParams(dp(36),dp(36)));}
        header.addView(iconButton("Info","Chat information",false,()->{String[] options=c.group?new String[]{"Search in chat","Members","Refresh"}:new String[]{"Search in chat","Refresh","Message security"};new AlertDialog.Builder(activity).setTitle(c.group?c.title:c.person.name).setItems(options,(d,i)->{if(i==0)toggleThreadSearch();else if(c.group&&i==1)showMembers();else if((c.group&&i==2)||(!c.group&&i==1))refreshThread(true);else new AlertDialog.Builder(activity).setMessage("Encrypted messages use a conversation-level key; this is not full end-to-end key exchange.").setPositiveButton("Done",null).show();}).show();}),new LinearLayout.LayoutParams(dp(36),dp(36)));
        View line=new View(activity);line.setBackgroundColor(border);main.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
        threadSearch=new EditText(activity);threadSearch.setTextSize(14);threadSearch.setTextColor(ink);threadSearch.setHintTextColor(secondary);threadSearch.setHint("Search loaded messages");threadSearch.setSingleLine(true);threadSearch.setVisibility(View.GONE);threadSearch.setBackground(fill(soft,12,0));threadSearch.setPadding(dp(12),dp(8),dp(12),dp(8));threadSearch.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){threadFilter=s.toString();renderThread(false,false);}public void afterTextChanged(Editable e){}});add(main,threadSearch);
        status=statusView("Loading messages…");add(main,status);
        threadScroll=new ScrollView(activity);threadScroll.setFillViewport(true);threadScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);thread=column();thread.setPadding(dp(12),dp(9),dp(12),dp(12));threadScroll.addView(thread,new ScrollView.LayoutParams(-1,-2));main.addView(threadScroll,new LinearLayout.LayoutParams(-1,0,1));
        composer=column();composer.setPadding(dp(10),dp(7),dp(10),dp(10));composer.setBackgroundColor(background);
        replyBanner=control("",false,()->{replying=null;replyBanner.setVisibility(View.GONE);});replyBanner.setTextColor(ink);replyBanner.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);replyBanner.setVisibility(View.GONE);add(composer,replyBanner);
        attachmentBanner=control("",false,()->{wipeChosen();attachmentBanner.setVisibility(View.GONE);});attachmentBanner.setVisibility(View.GONE);add(composer,attachmentBanner);
        discard=control("Dismiss pending draft",false,this::confirmDiscard);discard.setVisibility(View.GONE);add(composer,discard);
        LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(6),dp(5),dp(6),dp(5));r.setBackground(fill(soft,100,0));
        if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)r.addView(iconButton("Plus","Attach a file",false,this::pickAttachment),new LinearLayout.LayoutParams(dp(36),dp(38)));
        r.addView(iconButton("Smile","Insert emoji",false,()->{String[] emoji={"😀","😂","❤️","👍","🔥","🎉","🥹","✨"};new AlertDialog.Builder(activity).setTitle("Emoji").setItems(emoji,(d,i)->{if(draft.isEnabled())draft.append(emoji[i]);}).show();}),new LinearLayout.LayoutParams(dp(36),dp(38)));
        draft=new EditText(activity);draft.setTextColor(ink);draft.setHintTextColor(secondary);draft.setTextSize(15);draft.setTypeface(NativeDesign.font(activity,false));draft.setHint("Message…");draft.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);draft.setMaxLines(4);draft.setMinLines(1);draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});draft.setPadding(dp(6),dp(9),dp(4),dp(9));draft.setBackgroundColor(Color.TRANSPARENT);draft.setContentDescription("Message text");if(android.os.Build.VERSION.SDK_INT>=26){draft.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);draft.setImeOptions(draft.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);}r.addView(draft,new LinearLayout.LayoutParams(0,-2,1));
        if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){recordBtn=control("●",false,this::voiceAction);recordBtn.setContentDescription("Record voice message");recordBtn.setPadding(0,0,0,0);recordBtn.setBackground(fill(Color.TRANSPARENT,100,0));r.addView(recordBtn,new LinearLayout.LayoutParams(dp(38),dp(38)));}
        send=control("➤",true,this::sendText);send.setTextSize(19);send.setPadding(0,0,0,0);send.setBackground(design.coralGradient(100));send.setContentDescription("Send message");r.addView(send,new LinearLayout.LayoutParams(dp(42),dp(42)));add(composer,r);add(main,composer);
        if(!noteDraft.isEmpty()){draft.setText(noteDraft);draft.setSelection(draft.length());noteDraft="";}
        if(c.group){final int g=generation;run(g,()->chat.members(c.id),members->{memberNames.clear();for(NativeChatApi.Member m:members)memberNames.put(m.person.id,m.person.name);renderThread(false,false);},e->{});}
        refreshThread(true);schedule();
    }
    private void startCallFromThread(NativeChatApi.Conversation c,boolean video){if(!sending&&pending==null&&recorder==null&&callLauncher!=null)callLauncher.start(c.person.id,c.id,video,c.person.name);else message("Finish the pending message first.");}
    private void toggleThreadSearch(){threadSearch.setVisibility(threadSearch.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);if(threadSearch.getVisibility()==View.GONE){threadFilter="";threadSearch.setText("");renderThread(false,false);}else{threadSearch.requestFocus();((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(threadSearch,InputMethodManager.SHOW_IMPLICIT);}}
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
        LinearLayout bubble=column();bubble.setPadding(dp(12),dp(9),dp(12),dp(8));bubble.setBackground(own&&!m.deleted&&!m.call?design.coralGradient(19):fill(soft,19,0));
        if(m.group&&!own){TextView sender=label(memberNames.getOrDefault(m.sender,"Group member"),11,accent,true);bubble.addView(sender,new LinearLayout.LayoutParams(-2,-2));space(bubble,4);}
        if(!m.replyId.isEmpty()){NativeChatApi.Message target=messages.get(m.replyId);String excerpt=target==null||target.deleted?"Earlier message":target.text;excerpt=excerpt.length()>80?excerpt.substring(0,80)+"…":excerpt;TextView quoted=label("↪ "+excerpt,11,own?0xfffbedeb:secondary,true);quoted.setMaxLines(2);bubble.addView(quoted,new LinearLayout.LayoutParams(-2,-2));space(bubble,5);}
        TextView text=label(m.text,15,m.undecryptable||m.deleted?secondary:own&&!m.call?Color.WHITE:ink,false);
        int screen=activity.getResources().getDisplayMetrics().widthPixels;text.setMaxWidth(Math.max(dp(150),(int)(screen*.70)));text.setTextIsSelectable(false);text.setOnLongClickListener(v->{messageActions(m);return true;});bubble.addView(text,new LinearLayout.LayoutParams(-2,-2));
        if(m.legacy){space(bubble,4);bubble.addView(label("Legacy unencrypted",10,own?0xfffbedeb:secondary,false),new LinearLayout.LayoutParams(-2,-2));}
        if(m.attachment&&!m.deleted){space(bubble,5);TextView attachment=control("Open "+m.mediaType,false,()->openAttachment(m));bubble.addView(attachment,new LinearLayout.LayoutParams(-1,-2));}
        if(!m.deleted&&!m.undecryptable){bubble.setOnLongClickListener(v->{messageActions(m);return true;});LinearLayout reactions=row();Map<String,Integer> counts=new LinkedHashMap<>();List<NativeChatApi.MsgReaction> rr=reactionMap.get(m.id);if(rr!=null)for(NativeChatApi.MsgReaction x:rr)counts.put(x.emoji,counts.containsKey(x.emoji)?counts.get(x.emoji)+1:1);for(Map.Entry<String,Integer> x:counts.entrySet()){TextView count=control(x.getKey()+" "+x.getValue(),false,()->react(m,x.getKey()));reactions.addView(count,new LinearLayout.LayoutParams(-2,dp(34)));wide(reactions,3);}if(!counts.isEmpty()){space(bubble,4);add(bubble,reactions);}}
        space(bubble,5);TextView time=label(shortTime(m.created)+(own?(m.group?" · Sent":m.read?" · ✓✓":" · ✓"):""),10,own&&!m.call&&!m.deleted?0xfffbedeb:secondary,false);time.setGravity(Gravity.END);bubble.addView(time,new LinearLayout.LayoutParams(-1,-2));r.addView(bubble,new LinearLayout.LayoutParams(-2,-2));return r;
    }
    private static String shortTime(String s){if(s==null||s.length()<16)return "";try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));Date d=f.parse(s.substring(0,19));return new SimpleDateFormat("h:mm a",Locale.getDefault()).format(d);}catch(Exception e){return s.substring(11,16);}}
    private void sendText(){
        if(closed||selected==null||sending)return;final String plain=draft.getText().toString().trim();
        if(pending==null&&plain.isEmpty()&&chosen==null)return;
        final NativeChatApi.Conversation c=selected;final int g=generation;sending=true;draft.setEnabled(false);send.setEnabled(false);send.setText("…");send.setContentDescription("Sending message");discard.setVisibility(View.GONE);setThreadStatus("");
        // Prepare once on the worker. The Pending object stays in memory after
        // timeout so retry uses exactly the same encrypted payload and UUID.
        final NativeChatApi.Pending old=pending;final NativeChatApi.Attachment file=chosen;final String reply=replying==null?null:replying.id;
        run(g,()->old==null?chat.prepare(c.id,c.group,plain,reply,file):old,prepared->{
            pending=prepared;
            run(g,()->chat.send(prepared,c.group?null:c.person.id),this::finishSend,e->{sending=false;send.setEnabled(true);send.setText("↻");send.setContentDescription("Retry message");discard.setVisibility(View.VISIBLE);setThreadStatus(error(e)+" Retry preserves the same message ID.");});
        },e->{sending=false;draft.setEnabled(true);send.setEnabled(true);send.setText("➤");send.setContentDescription("Send message");setThreadStatus("Message encryption failed. Nothing was sent.");});
    }
    private void finishSend(NativeChatApi.Message m){
        if(closed||selected==null||!selected.id.equals(m.conversation))return;messages.put(m.id,m);pending=null;sending=false;draft.setEnabled(true);draft.setText("");send.setEnabled(true);send.setText("➤");send.setContentDescription("Send message");discard.setVisibility(View.GONE);wipeChosen();attachmentBanner.setVisibility(View.GONE);replying=null;replyBanner.setVisibility(View.GONE);setThreadStatus("");renderThread(true,false);
        ((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(draft.getWindowToken(),0);schedule();
    }
    private void confirmDiscard(){
        if(pending==null||sending)return;
        new AlertDialog.Builder(activity).setTitle("Dismiss pending draft?").setMessage("A connection failure can happen after a message was saved. Refresh the conversation before sending a replacement.").setNegativeButton("Keep retry",null).setPositiveButton("Dismiss",(d,w)->{NativeChatApi.Pending discarded=pending;pending=null;if(discarded!=null)try{io.execute(()->chat.discard(discarded));}catch(Exception ignored){}wipeChosen();attachmentBanner.setVisibility(View.GONE);replying=null;replyBanner.setVisibility(View.GONE);draft.setEnabled(true);draft.setText("");send.setText("➤");send.setContentDescription("Send message");discard.setVisibility(View.GONE);setThreadStatus("");refreshThread(true);}).show();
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
        try{recordingFile=File.createTempFile("prangon_voice_",".m4a",activity.getCacheDir());MediaRecorder r=new MediaRecorder();recorder=r;r.setAudioSource(MediaRecorder.AudioSource.MIC);r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);r.setAudioEncodingBitRate(64000);r.setAudioSamplingRate(44100);r.setMaxDuration(60000);r.setMaxFileSize(NativeChatApi.MAX_ATTACHMENT);r.setOutputFile(recordingFile.getAbsolutePath());r.setOnInfoListener((mr,what,extra)->{if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED||what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)handler.post(()->stopRecord(true));});r.prepare();r.start();recordBtn.setText("■");recordBtn.setContentDescription("Stop recording");setThreadStatus("Recording voice… max 60 seconds.");}
        catch(Exception e){stopRecord(false);message("Couldn't start microphone.");}
    }
    private void stopRecord(boolean keep){
        MediaRecorder r=recorder;recorder=null;File file=recordingFile;recordingFile=null;boolean good=false;
        if(r!=null){try{r.stop();good=true;}catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}}
        if(recordBtn!=null){recordBtn.setText("●");recordBtn.setContentDescription("Record voice message");}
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
    static final class AvatarLoader {
        final Activity activity;final NativeDesign design;final Executor executor;final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(64);int epoch;
        AvatarLoader(Activity a,NativeDesign d,Executor e){activity=a;design=d;executor=e;}
        void clear(){epoch++;cache.evictAll();}
        View avatar(String name,String url,int size){
            FrameLayout frame=new FrameLayout(activity);frame.setBackground(design.shape(design.soft,100,0));frame.setClipToOutline(true);TextView fallback=new TextView(activity);fallback.setTypeface(NativeDesign.font(activity,true));fallback.setTextSize(size*.36f);fallback.setTextColor(design.ink);fallback.setGravity(Gravity.CENTER);fallback.setText(name==null||name.isEmpty()?"P":new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT));frame.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
            if(url==null||url.isEmpty())return frame;
            try{Uri u=Uri.parse(url);if(!"https".equals(u.getScheme())||!"tlknidtjixekowxmhacw.supabase.co".equals(u.getHost())||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||u.getPath()==null||!u.getPath().startsWith("/storage/v1/object/public/"))return frame;}catch(Exception e){return frame;}
            ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);frame.addView(image,new FrameLayout.LayoutParams(-1,-1));Bitmap hit=cache.get(url);if(hit!=null){image.setImageBitmap(hit);return frame;}final int e=epoch;
            try{executor.execute(()->{HttpsURLConnection connection=null;try{connection=(HttpsURLConnection)new URL(url).openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(5000);connection.setReadTimeout(7000);if(connection.getResponseCode()!=200)return;ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=connection.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>2*1024*1024)return;out.write(b,0,n);}}byte[] bytes=out.toByteArray();BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>320)sample*=2;o.inSampleSize=sample;o.inJustDecodeBounds=false;Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(bitmap!=null)activity.runOnUiThread(()->{if(e==epoch&&!activity.isFinishing()){cache.put(url,bitmap);image.setImageBitmap(bitmap);}});}catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}});}catch(RejectedExecutionException ignored){}
            return frame;
        }
    }
    static View glyph(Activity a,NativeDesign d,String k,int color){
        if(Arrays.asList("Phone","Video","Users","Settings2","Smile","Mic","Send","X","Info","Clock","Music","Lock","Globe","Check").contains(k))return new MessengerGlyph(a,k,color);
        return d.icon(k,color);
    }
    static final class MessengerGlyph extends View{
        final String key;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);MessengerGlyph(Context c,String k,int col){super(c);key=k;p.setColor(col);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.85f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        void line(Canvas c,float a,float b,float x,float y){c.drawLine(a,b,x,y,p);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);c.save();c.scale(getWidth()/24f,getHeight()/24f);Path x=new Path();switch(key){
            case "Phone":x.moveTo(5,3);x.lineTo(8,3);x.lineTo(10,8);x.lineTo(7,10);x.cubicTo(8,14,10,16,14,17);x.lineTo(16,14);x.lineTo(21,16);x.lineTo(21,19);x.quadTo(21,22,18,22);x.cubicTo(9,21,3,15,2,6);x.quadTo(2,3,5,3);x.close();c.drawPath(x,p);break;
            case "Video":c.drawRoundRect(3,6,15,18,2,2,p);x.moveTo(15,10);x.lineTo(21,6);x.lineTo(21,18);x.lineTo(15,14);c.drawPath(x,p);break;
            case "Users":c.drawCircle(9,7,3,p);x.moveTo(2,21);x.lineTo(2,18);x.cubicTo(2,13,16,13,16,18);x.lineTo(16,21);c.drawPath(x,p);x.reset();x.moveTo(16,4);x.cubicTo(20,5,20,9,16,10);x.moveTo(19,14);x.quadTo(22,15,22,19);c.drawPath(x,p);break;
            case "Settings2":line(c,4,7,20,7);line(c,4,17,20,17);c.drawCircle(9,7,2.9f,p);c.drawCircle(15,17,2.9f,p);break;
            case "Smile":c.drawCircle(12,12,9.5f,p);c.drawCircle(9,9,0.7f,p);c.drawCircle(15,9,0.7f,p);x.moveTo(8,14);x.quadTo(12,19,16,14);c.drawPath(x,p);break;
            case "Mic":c.drawRoundRect(9,2,15,15,3,3,p);x.moveTo(5,10);x.lineTo(5,12);x.cubicTo(5,21,19,21,19,12);x.lineTo(19,10);c.drawPath(x,p);line(c,12,19,12,22);break;
            case "Send":x.moveTo(3,3);x.lineTo(22,12);x.lineTo(3,21);x.lineTo(7,12);x.close();c.drawPath(x,p);line(c,7,12,22,12);break;
            case "X":line(c,6,6,18,18);line(c,18,6,6,18);break;
            case "Info":c.drawCircle(12,12,9,p);line(c,12,11,12,17);c.drawCircle(12,7.1f,.65f,p);break;
            case "Clock":c.drawCircle(12,12,9,p);line(c,12,6,12,12);line(c,12,12,16,14);break;
            case "Music":line(c,9,18,9,5);line(c,9,5,21,2);line(c,21,2,21,15);c.drawOval(3,16,9,21,p);c.drawOval(15,13,21,18,p);break;
            case "Lock":c.drawRoundRect(5,10,19,21,2,2,p);x.moveTo(8,10);x.lineTo(8,7);x.cubicTo(8,2,16,2,16,7);x.lineTo(16,10);c.drawPath(x,p);break;
            case "Globe":c.drawCircle(12,12,9,p);c.drawOval(8,3,16,21,p);line(c,3,12,21,12);break;
            case "Check":line(c,5,12,10,17);line(c,10,17,20,7);break;
        }c.restore();}
    }
}
