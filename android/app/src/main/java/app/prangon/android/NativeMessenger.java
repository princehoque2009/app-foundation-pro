package app.prangon.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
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
    private final Activity activity;
    private final NativeChatApi chat;
    private final Runnable exit,authExpired;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final LinearLayout root,header,main;
    private final int background,card,ink,secondary,soft,border,accent=0xffe83e58,accentSoft;
    private final boolean dark;
    private boolean closed,paused,started,loading,sending,contactsTab,hasOlder;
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
    void pause(){paused=true;handler.removeCallbacks(poll);}
    void resume(){if(closed)return;paused=false;if(started&&!loading&&!sending){if(selected==null)refreshList(false);else refreshThread(false);}schedule();}
    void close(){if(closed)return;closed=true;generation++;handler.removeCallbacksAndMessages(null);io.shutdownNow();chat.clear();messages.clear();conversations.clear();contacts.clear();pending=null;if(draft!=null)draft.setText("");root.removeAllViews();}
    boolean back(){
        if(selected==null)return false;
        if(sending||pending!=null){new AlertDialog.Builder(activity).setTitle("Leave this conversation?").setMessage("The last send may already have been saved. Return to the thread and refresh before sending it again.").setNegativeButton("Stay",null).setPositiveButton("Leave",(d,w)->leaveThread()).show();}
        else leaveThread();
        return true;
    }
    void openFriend(String userId){
        if(closed)return;started=true;if(sending||pending!=null){message("Finish or dismiss the pending message first.");return;}
        final int g=++generation;selected=null;loading=true;main.removeAllViews();setTitle("Messages",this::leaveThread,null);
        add(main,statusView("Opening conversation…"));
        run(g,()->{chat.validateAccount();return chat.openFriend(userId);},c->{loading=false;showThread(c);},e->{loading=false;showList();setListStatus(error(e));});schedule();
    }
    private void schedule(){handler.removeCallbacks(poll);if(!closed&&!paused&&started)handler.postDelayed(poll,15_000);}
    private void leaveThread(){generation++;loading=false;sending=false;pending=null;selected=null;messages.clear();oldest=null;hasOlder=false;showList();refreshList(false);}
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
        LinearLayout choices=row();TextView c=control("Conversations",!contactsTab,()->switchContacts(false)),f=control("Following",contactsTab,()->switchContacts(true));choices.addView(c,new LinearLayout.LayoutParams(0,dp(44),1));wide(choices,7);choices.addView(f,new LinearLayout.LayoutParams(0,dp(44),1));add(intro,choices);
        space(intro,8);TextView note=label("Text chat • web-only hidden and disappearing-message preferences do not sync to this device.",11,secondary,false);add(intro,note);add(main,intro);
        status=statusView("");status.setVisibility(View.GONE);add(main,status);
        ScrollView sv=new ScrollView(activity);sv.setFillViewport(false);list=column();list.setPadding(dp(14),dp(6),dp(14),dp(16));sv.addView(list,new ScrollView.LayoutParams(-1,-2));main.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){filter=s.toString();renderList();}public void afterTextChanged(Editable e){}});
        renderList();
    }
    private void switchContacts(boolean next){contactsTab=next;showList();if(contactsTab&&contacts.isEmpty()&&!loading)refreshList(true);}
    private void setListStatus(String text){if(status==null)return;status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);}
    private static final class Listing{final List<NativeChatApi.Conversation> conv;final List<NativeChatApi.Person> people;Listing(List<NativeChatApi.Conversation> a,List<NativeChatApi.Person> b){conv=a;people=b;}}
    private void refreshList(boolean showLoading){
        if(closed||selected!=null||loading)return;loading=true;final int g=generation;
        if(showLoading)setListStatus("Loading conversations…");
        run(g,()->{chat.validateAccount();return new Listing(chat.conversations(),chat.contacts());},result->{loading=false;conversations=result.conv;contacts=result.people;setListStatus("");renderList();},e->{loading=false;setListStatus(error(e)+" Tap Refresh to retry.");});
    }
    private boolean matches(NativeChatApi.Person p){String f=filter.trim().toLowerCase(Locale.ROOT);if(f.startsWith("@"))f=f.substring(1);return f.isEmpty()||p.name.toLowerCase(Locale.ROOT).contains(f)||p.username.toLowerCase(Locale.ROOT).contains(f);}
    private TextView initials(NativeChatApi.Person p){String name=p.name.trim();String ch=name.isEmpty()?"P":new String(Character.toChars(name.codePointAt(0))).toUpperCase(Locale.ROOT);TextView a=label(ch,19,accent,true);a.setGravity(Gravity.CENTER);a.setBackground(fill(accentSoft,40,0));return a;}
    private void renderList(){
        if(list==null||selected!=null)return;list.removeAllViews();int shown=0;
        if(contactsTab){for(NativeChatApi.Person p:contacts)if(matches(p)){shown++;list.addView(personRow(p,"Tap to open a direct conversation","",false,()->openFriend(p.id)));}}
        else{for(NativeChatApi.Conversation c:conversations)if(matches(c.person)){shown++;String sub=c.last==null?"Start a conversation":preview(c.last);list.addView(personRow(c.person,sub,shortTime(c.updated),c.unread,()->verifyOpen(c)));}}
        if(shown==0){LinearLayout empty=column();empty.setPadding(dp(18),dp(28),dp(18),dp(28));empty.setBackground(fill(card,18,border));add(empty,label(filter.trim().isEmpty()?(contactsTab?"No followed contacts":"No conversations yet"):"No matching people",17,ink,true));space(empty,8);add(empty,label(contactsTab?"Follow people in Prangon to start a chat.":"Find someone in Following to start a private conversation.",13,secondary,false));if(!contactsTab){space(empty,12);add(empty,control("Find a contact",true,()->switchContacts(true)));}add(list,empty);}
        else{space(list,6);TextView info=label("Up to 200 recent conversation memberships and followed people.",11,secondary,false);info.setGravity(Gravity.CENTER);add(list,info);}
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
        setTitle(c.person.name+(c.person.verified?" ✓":""),()->back(),()->refreshThread(true));
        LinearLayout banner=column();banner.setPadding(dp(14),dp(8),dp(14),dp(8));banner.setBackgroundColor(card);add(banner,label("Conversation encryption • no end-to-end key exchange",11,secondary,false));add(main,banner);
        status=statusView("Loading messages…");add(main,status);
        threadScroll=new ScrollView(activity);threadScroll.setFillViewport(true);threadScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);thread=column();thread.setPadding(dp(14),dp(9),dp(14),dp(12));threadScroll.addView(thread,new ScrollView.LayoutParams(-1,-2));main.addView(threadScroll,new LinearLayout.LayoutParams(-1,0,1));
        composer=column();composer.setPadding(dp(12),dp(9),dp(12),dp(12));composer.setBackgroundColor(card);
        discard=control("Dismiss pending draft",false,this::confirmDiscard);discard.setVisibility(View.GONE);add(composer,discard);
        LinearLayout r=row();r.setGravity(Gravity.BOTTOM);
        draft=new EditText(activity);draft.setTextColor(ink);draft.setHintTextColor(secondary);draft.setTextSize(15);draft.setHint("Message…");draft.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);draft.setMaxLines(4);draft.setMinLines(1);draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});draft.setPadding(dp(13),dp(10),dp(12),dp(10));draft.setBackground(fill(soft,18,border));draft.setContentDescription("Message text");if(android.os.Build.VERSION.SDK_INT>=26){draft.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);draft.setImeOptions(draft.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);}r.addView(draft,new LinearLayout.LayoutParams(0,-2,1));wide(r,8);
        send=control("Send",true,this::sendText);send.setContentDescription("Send message");r.addView(send,new LinearLayout.LayoutParams(dp(72),dp(46)));add(composer,r);add(main,composer);
        refreshThread(true);schedule();
    }
    private void setThreadStatus(String text){if(status==null)return;status.setText(text);status.setVisibility(text.isEmpty()?View.GONE:View.VISIBLE);}
    private void refreshThread(boolean initial){
        if(closed||selected==null||loading||sending)return;final int g=generation;final String id=selected.id;loading=true;
        run(g,()->chat.thread(id,null),page->{loading=false;
            boolean wasEmpty=messages.isEmpty();boolean near=nearBottom();for(NativeChatApi.Message m:page.rows)messages.put(m.id,m);
            if(wasEmpty){hasOlder=page.older;if(!page.rows.isEmpty())oldest=page.rows.get(0);}
            renderThread(initial||wasEmpty||near,false);if(pending==null)setThreadStatus("");
            markRead(g,id,page.rows);
            if(pending!=null){NativeChatApi.Message confirmed=messages.get(pending.id);if(confirmed!=null&&chat.actor().equals(confirmed.sender)&&pending.plain.equals(confirmed.text)&&!confirmed.undecryptable){finishSend(confirmed);}}
        },e->{loading=false;setThreadStatus(error(e)+" Tap Refresh to retry.");});
    }
    private void markRead(int g,String id,List<NativeChatApi.Message> rows){
        if(paused)return;
        run(g,()->{chat.markRead(id,rows);return true;},x->{},e->{}); // failure does not invalidate loaded history
    }
    private boolean nearBottom(){if(threadScroll==null||thread==null)return true;return thread.getHeight()-threadScroll.getHeight()-threadScroll.getScrollY()<dp(90);}
    private void loadOlder(){
        if(loading||selected==null||!hasOlder||oldest==null)return;
        final int g=generation;final String id=selected.id;final NativeChatApi.Message cursor=oldest;loading=true;setThreadStatus("Loading earlier messages…");
        run(g,()->chat.thread(id,cursor),page->{loading=false;hasOlder=page.older;if(!page.rows.isEmpty())oldest=page.rows.get(0);for(NativeChatApi.Message m:page.rows)if(!messages.containsKey(m.id))messages.put(m.id,m);setThreadStatus("");renderThread(false,true);markRead(g,id,page.rows);},e->{loading=false;setThreadStatus(error(e));});
    }
    private void renderThread(boolean toBottom,boolean preservePrepend){
        if(thread==null||threadScroll==null||selected==null)return;
        final int oldHeight=thread.getHeight(),oldY=threadScroll.getScrollY();
        thread.removeAllViews();
        if(hasOlder){TextView more=control("Load earlier messages",false,this::loadOlder);add(thread,more);space(thread,10);}
        List<NativeChatApi.Message> ordered=new ArrayList<>(messages.values());Collections.sort(ordered,(a,b)->{int c=a.created.compareTo(b.created);return c==0?a.id.compareTo(b.id):c;});
        if(ordered.isEmpty()){space(thread,16);add(thread,label("You're at the beginning of this conversation.",13,secondary,false));}
        String date="";
        for(NativeChatApi.Message m:ordered){String day=m.created.length()>=10?m.created.substring(0,10):"";if(!day.equals(date)){date=day;TextView d=label(day,11,secondary,true);d.setGravity(Gravity.CENTER);d.setPadding(0,dp(11),0,dp(9));add(thread,d);}add(thread,bubble(m));space(thread,7);}
        final ScrollView sv=threadScroll;final LinearLayout layout=thread;
        sv.post(()->{if(closed||sv!=threadScroll)return;if(toBottom)sv.scrollTo(0,Math.max(0,layout.getHeight()-sv.getHeight()));else if(preservePrepend)sv.scrollTo(0,Math.max(0,oldY+layout.getHeight()-oldHeight));else sv.scrollTo(0,oldY);});
    }
    private View bubble(NativeChatApi.Message m){
        boolean own=chat.actor().equals(m.sender);
        LinearLayout r=column();r.setGravity(own?Gravity.END:Gravity.START);
        LinearLayout bubble=column();bubble.setPadding(dp(12),dp(10),dp(12),dp(8));bubble.setBackground(fill(own?accentSoft:card,17,own?0:border));
        TextView text=label(m.text,15,m.undecryptable||m.deleted?secondary:ink,false);
        int screen=activity.getResources().getDisplayMetrics().widthPixels;text.setMaxWidth(Math.max(dp(150),(int)(screen*.70)));text.setTextIsSelectable(!m.deleted&&!m.undecryptable&&!m.call);bubble.addView(text,new LinearLayout.LayoutParams(-2,-2));
        if(m.legacy){space(bubble,4);bubble.addView(label("Legacy unencrypted",10,secondary,false),new LinearLayout.LayoutParams(-2,-2));}
        if(m.attachment&&!m.text.startsWith("Attachment")){space(bubble,5);bubble.addView(label("Attachment not available in native text chat",10,secondary,false),new LinearLayout.LayoutParams(-2,-2));}
        space(bubble,5);TextView time=label(shortTime(m.created)+(own?(m.read?" · Read":" · Sent"):""),10,secondary,false);time.setGravity(Gravity.END);bubble.addView(time,new LinearLayout.LayoutParams(-1,-2));r.addView(bubble,new LinearLayout.LayoutParams(-2,-2));return r;
    }
    private static String shortTime(String s){if(s==null||s.length()<16)return "";return s.substring(11,16)+" UTC";}
    private void sendText(){
        if(closed||selected==null||sending)return;final String plain=draft.getText().toString().trim();
        if(pending==null&&plain.isEmpty())return;
        final NativeChatApi.Conversation c=selected;final int g=generation;sending=true;draft.setEnabled(false);send.setEnabled(false);send.setText("Sending…");discard.setVisibility(View.GONE);setThreadStatus("");
        // Prepare once on the worker. The Pending object stays in memory after
        // timeout so retry uses exactly the same encrypted payload and UUID.
        final NativeChatApi.Pending old=pending;
        run(g,()->old==null?chat.prepare(c.id,plain):old,prepared->{
            pending=prepared;
            run(g,()->chat.send(prepared,c.person.id),this::finishSend,e->{sending=false;send.setEnabled(true);send.setText("Retry");discard.setVisibility(View.VISIBLE);setThreadStatus(error(e)+" Retry preserves the same message ID.");});
        },e->{sending=false;draft.setEnabled(true);send.setEnabled(true);send.setText("Send");setThreadStatus("Message encryption failed. Nothing was sent.");});
    }
    private void finishSend(NativeChatApi.Message m){
        if(closed||selected==null||!selected.id.equals(m.conversation))return;messages.put(m.id,m);pending=null;sending=false;draft.setEnabled(true);draft.setText("");send.setEnabled(true);send.setText("Send");discard.setVisibility(View.GONE);setThreadStatus("");renderThread(true,false);
        ((InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(draft.getWindowToken(),0);schedule();
    }
    private void confirmDiscard(){
        if(pending==null||sending)return;
        new AlertDialog.Builder(activity).setTitle("Dismiss pending draft?").setMessage("A connection failure can happen after a message was saved. Refresh the conversation before sending a replacement.").setNegativeButton("Keep retry",null).setPositiveButton("Dismiss",(d,w)->{pending=null;draft.setEnabled(true);draft.setText("");send.setText("Send");discard.setVisibility(View.GONE);setThreadStatus("");refreshThread(true);}).show();
    }
}
