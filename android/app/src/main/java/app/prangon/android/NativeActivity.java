package app.prangon.android;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Genuine native Android UI. No WebView or website-loaded screens. */
public final class NativeActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService imageIo=Executors.newFixedThreadPool(3);
    private final Map<String,android.graphics.Bitmap> imageCache=Collections.synchronizedMap(new LinkedHashMap<String,Bitmap>(32,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Bitmap> e){return size()>35;}});
    private SupabaseApi api;
    private NativeDesign design;
    private NativeAuthScreen authScreen;
    private NativePushController push;
    private NativeProfileHub profiles;
    private NativeAdminWorkspace adminWorkspace;
    private NativeGlobalSearch search;
    private NativeCircles nativeCircles;
    private NativeCalls calls;
    private String pendingNotification,pendingNotificationRecipient;
    private NativeMessenger messenger;
    private NativeMedia media;
    private NativeSocialExtrasDialog extras;
    private LinearLayout root,header,nav,content;
    private FrameLayout body,shell;
    private FrameLayout navAvatar;private TextView unreadBadge;private LinearLayout feedPosts;private String feedMode="latest";private final Handler barsHandler=new Handler(Looper.getMainLooper());private Runnable revealBars;private boolean barsHidden;private JSONObject ownProfile;
    private ScrollView scroll;
    private int bg,card,text,secondary,border,soft,accent=Color.rgb(237,62,83),accentSoft;
    private boolean dark;
    private String tab="Home", detailTitle=null;
    private int generation=0;
    private interface Work<T>{T run()throws Exception;}
    private interface Result<T>{void accept(T value)throws Exception;}

    private String startupStage="activity";
    private boolean opened,accountValidated;
    @Override public void onCreate(Bundle state){
        // Never restore old WebView/TWA activity state into this native UI.
        int appTheme=getResources().getIdentifier("PrangonTheme","style",getPackageName());if(appTheme!=0)setTheme(appTheme);
        super.onCreate(null);
        try{startNative();}catch(RuntimeException|LinkageError ex){startupFailed(ex);}
    }
    private void startNative(){
        opened=false;accountValidated=false;startupStage="palette";design=new NativeDesign(this);
        dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=design.bg;card=design.card;text=design.ink;secondary=design.muted;border=design.line;soft=design.soft;accentSoft=design.accentSoft;accent=NativeDesign.ACCENT;
        startupStage="window";
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        startupStage="root";
        root=column();root.setBackground(design.page());setContentView(root);
        configureInsets();
        startupStage="account";
        // Optional media/chat classes are intentionally loaded only when used.
        // A bad keystore or restored session cannot prevent the login UI.
        api=NativeSession.get(this);push=new NativePushController(this,api,io);rememberPushIntent(getIntent());
        startupStage="sign-in";
        if(api.signedIn()&&!api.recoverySession())validateAndOpen();else loginScreen();
        opened=true;
        if(getIntent()!=null&&getIntent().getData()!=null&&authScreen!=null)authScreen.acceptCallback(getIntent().getData());
    }
    private void configureInsets(){
        if(Build.VERSION.SDK_INT>=35){
            // Android 15 enforces edge-to-edge. Isolate newer APIs from
            // the launch verifier on Android 6–10 and avoid window metrics.
            try{Api30Insets.apply(root,getWindow(),dark);}catch(RuntimeException|LinkageError e){
                android.util.Log.w("PrangonStartup","Modern insets unavailable: "+e.getClass().getSimpleName());root.setFitsSystemWindows(true);
            }
        }else root.setFitsSystemWindows(true);
    }
    private static final class Api30Insets {
        static void apply(View root,Window window,boolean dark){
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController c=window.getInsetsController();
            if(c!=null)c.setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            root.setOnApplyWindowInsetsListener((v,insets)->{
                try{
                    android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                    android.graphics.Insets keyboard=insets.getInsets(WindowInsets.Type.ime());
                    // adjustResize and Android 15 edge-to-edge: use the
                    // consumed IME inset only once, never subtract window size.
                    v.setPadding(safe.left,safe.top,safe.right,Math.max(safe.bottom,keyboard.bottom));
                }catch(RuntimeException|LinkageError ignored){v.setFitsSystemWindows(true);}
                return WindowInsets.CONSUMED;
            });
            root.requestApplyInsets();
        }
    }
    private void startupFailed(Throwable error){
        opened=false;accountValidated=false;generation++;
        String code="1.2.1 · Android API "+Build.VERSION.SDK_INT+" · "+startupStage+" · "+error.getClass().getSimpleName();
        android.util.Log.e("PrangonStartup",code);
        // Don't expose tokens, exception messages or arbitrary device details.
        try{
            if(authScreen!=null){authScreen.close();authScreen=null;}closeCalls();closeMessenger();if(adminWorkspace!=null){adminWorkspace.close();adminWorkspace=null;}if(search!=null){search.close();search=null;}if(profiles!=null){profiles.close();profiles=null;}if(nativeCircles!=null){nativeCircles.close();nativeCircles=null;}if(media!=null){media.close();media=null;}if(extras!=null){extras.clear();extras=null;}
        }catch(RuntimeException|LinkageError ignored){}
        ScrollView safe=new ScrollView(this);safe.setFillViewport(true);LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(32,48,32,32);box.setGravity(Gravity.CENTER_VERTICAL);safe.addView(box);setContentView(safe);
        TextView title=new TextView(this);title.setText("Prangon couldn't start");title.setTextSize(24);box.addView(title);
        TextView description=new TextView(this);description.setText("Try again. If this keeps happening, reset only the saved sign-in on this device. Your account and posts are not deleted.");description.setPadding(0,16,0,16);box.addView(description);
        TextView diagnostic=new TextView(this);diagnostic.setText(code);diagnostic.setTextIsSelectable(true);box.addView(diagnostic);
        Button retry=new Button(this);retry.setText("Try again");retry.setOnClickListener(v->{try{startNative();}catch(RuntimeException|LinkageError e){startupFailed(e);}});box.addView(retry);
        Button reset=new Button(this);reset.setText("Reset local sign-in");reset.setOnClickListener(v->{try{if(api!=null)api.clear();else getSharedPreferences("native-auth-v1",MODE_PRIVATE).edit().clear().commit();startNative();}catch(RuntimeException|LinkageError e){startupFailed(e);}});box.addView(reset);
    }
    private NativeMedia media(){if(media==null){media=new NativeMedia(this,api,io);media.setOnShared(()->{if("Home".equals(tab)&&api.signedIn())showTab("Home");});}return media;}
    private NativeSocialExtrasDialog extras(){if(extras==null)extras=new NativeSocialExtrasDialog(this,api,io);return extras;}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private GradientDrawable bg(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(NativeDesign.font(this,bold));t.setLineSpacing(dp(2),1);return t;}
    private void gap(LinearLayout to,int size){View v=new View(this);to.addView(v,new LinearLayout.LayoutParams(1,dp(size)));}
    private void hgap(LinearLayout to,int size){View v=new View(this);to.addView(v,new LinearLayout.LayoutParams(dp(size),1));}
    private void add(LinearLayout to,View v){to.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private TextView button(String s,boolean primary,Runnable action){
        TextView b=label(s,14,primary?Color.WHITE:text,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(44));b.setPadding(dp(13),dp(8),dp(13),dp(8));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(dark?0x33ffffff:0x20ff4f5a),bg(primary?accent:soft,22,primary?0:border),null));
        b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());return b;
    }
    private EditText input(String hint,boolean password){EditText e=new EditText(this);e.setTextColor(text);e.setHintTextColor(secondary);e.setHint(hint);e.setTextSize(15);e.setSingleLine(true);e.setPadding(dp(14),dp(13),dp(14),dp(13));e.setBackground(bg(card,14,border));
        e.setInputType(password?android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD:android.text.InputType.TYPE_CLASS_TEXT);return e;}
    private LinearLayout surface(LinearLayout parent){LinearLayout c=column();c.setPadding(dp(15),dp(15),dp(15),dp(15));c.setBackground(bg(card,18,border));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,0,0,dp(11));parent.addView(c,lp);return c;}
    private static String str(JSONObject j,String key){return j==null||j.isNull(key)?"":j.optString(key,"");}
    private static String display(JSONObject j){String d=str(j,"display_name");if(d.isEmpty())d=str(j,"username");return d.isEmpty()?"Prangon member":d;}
    private String date(JSONObject j){String s=str(j,"created_at");return s.length()>=10?s.substring(0,10):"";}
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private <T> void task(Work<T> work,Result<T> result,Runnable retry){
        final int g=generation;io.execute(()->{try{T data=work.run();runOnUiThread(()->{if(g!=generation||isFinishing())return;try{result.accept(data);}catch(Exception e){failure(e,retry);}catch(LinkageError e){startupStage="screen";startupFailed(e);}});}catch(Exception ex){runOnUiThread(()->{if(g==generation&&!isFinishing())failure(ex,retry);});}});
    }
    private void failure(Exception e,Runnable retry){
        if(e instanceof SupabaseApi.ApiError&&((SupabaseApi.ApiError)e).status==401){api.clear();loginScreen();message("Please sign in again.");return;}
        String m=e.getMessage()==null?"Couldn't connect. Please try again.":e.getMessage();message(m);
        if(retry!=null&&content!=null){LinearLayout c=surface(content);add(c,label("Couldn't load this section",16,text,true));gap(c,8);add(c,label(m,13,secondary,false));gap(c,12);add(c,button("Try again",false,retry));}
    }
    private void loading(){content.removeAllViews();LinearLayout wrap=column();wrap.setGravity(Gravity.CENTER);wrap.setPadding(0,dp(55),0,dp(55));ProgressBar p=new ProgressBar(this);p.setIndeterminateTintList(ColorStateList.valueOf(accent));wrap.addView(p,new LinearLayout.LayoutParams(dp(30),dp(30)));gap(wrap,13);add(wrap,label("Loading…",13,secondary,false));add(content,wrap);}
    private void empty(String title,String subtitle){LinearLayout c=surface(content);c.setGravity(Gravity.CENTER);c.setPadding(dp(18),dp(30),dp(18),dp(30));add(c,label(title,17,text,true));gap(c,8);add(c,label(subtitle,14,secondary,false));}
    
    private void validateAndOpen(){
        accountValidated=false;
        if(api.recoverySession()){loginScreen();return;}
        if(authScreen!=null){authScreen.close();authScreen=null;}
        generation++;root.removeAllViews();content=null;
        LinearLayout panel=column();panel.setGravity(Gravity.CENTER);panel.setPadding(dp(24),dp(24),dp(24),dp(24));root.addView(panel,new LinearLayout.LayoutParams(-1,-1));
        panel.addView(design.logo(70),new LinearLayout.LayoutParams(dp(70),dp(70)));gap(panel,15);add(panel,label("Prangon",29,text,true));gap(panel,23);ProgressBar progress=new ProgressBar(this);progress.setIndeterminateTintList(ColorStateList.valueOf(accent));panel.addView(progress,new LinearLayout.LayoutParams(dp(34),dp(34)));gap(panel,15);add(panel,label("Checking your account…",15,secondary,false));
        int g=generation;io.execute(()->{try{api.validateActiveAccount();runOnUiThread(()->{if(g==generation&&!isFinishing())try{startupStage="home";accountValidated=true;showTab("Home");ensureCalls();openPendingNotification();if(push!=null){push.resume();push.maybeOffer();}}catch(RuntimeException|LinkageError e){startupFailed(e);}});}
            catch(Exception ex){runOnUiThread(()->{if(g!=generation||isFinishing())return;
                if(ex instanceof SupabaseApi.ApiError&&(((SupabaseApi.ApiError)ex).status==403||((SupabaseApi.ApiError)ex).status==401)){api.clear();loginScreen();message(ex.getMessage());}
                else{panel.removeAllViews();add(panel,label("Couldn't verify your account",22,text,true));gap(panel,12);add(panel,label("Check your connection and try again.",14,secondary,false));gap(panel,14);add(panel,button("Retry",true,this::validateAndOpen));gap(panel,8);add(panel,button("Back to sign in",false,()->{api.clear();loginScreen();}));}
            });}});
    }
    private void closeMessenger(){if(messenger!=null){messenger.close();messenger=null;}}
    private void closeCalls(){if(calls!=null){calls.close();calls=null;}}
    private void ensureCalls(){if(accountValidated&&NativeFeatures.FOREGROUND_CALLS_READY&&calls==null&&api.signedIn()&&!api.recoverySession()){
        try{calls=new NativeCalls(this,api,()->{api.clear();loginScreen();message("Please sign in again.");});calls.start();}
        catch(RuntimeException|LinkageError unavailable){calls=null;android.util.Log.w("PrangonStartup","Call module unavailable: "+unavailable.getClass().getSimpleName());}
    }}
    private NativeCircles circlesUi(){if(nativeCircles==null)nativeCircles=new NativeCircles(this,api,io);return nativeCircles;}
    private NativeAdminWorkspace adminUi(){if(adminWorkspace==null)adminWorkspace=new NativeAdminWorkspace(this,api,io);return adminWorkspace;}
    private NativeGlobalSearch searchUi(){if(search==null)search=new NativeGlobalSearch(this,api,io,new NativeGlobalSearch.Host(){public void openProfile(String id){profileUi().showProfile(id);}public void openPost(String id){media().showPost(id);}});return search;}
    private NativeProfileHub profileUi(){if(profiles==null)profiles=new NativeProfileHub(this,api,io,new NativeProfileHub.Host(){
        public void openPost(String id){media().showPost(id);}
        public void openMessage(String id){showTab("Chats");if(messenger!=null)messenger.openFriend(id);}
        public void logout(){signOut();}
        public void openNotificationSettings(){if(push!=null)push.settings();}
        public View adminEntry(){return adminUi().entryButton();}
        public void openGlobalSearch(){searchUi().open();}
    });return profiles;}
    private void signOut(){
        accountValidated=false;ownProfile=null;feedMode="latest";generation++;root.removeAllViews();content=null;body=null;LinearLayout leaving=column();leaving.setGravity(Gravity.CENTER);root.addView(leaving,new LinearLayout.LayoutParams(-1,-1));add(leaving,label("Signing out…",17,secondary,true));
        closeCalls();closeMessenger();if(adminWorkspace!=null)adminWorkspace.clear();if(search!=null)search.clear();if(nativeCircles!=null)nativeCircles.clear();if(profiles!=null)profiles.clear();if(media!=null)media.clear();if(extras!=null)extras.clear();
        task(()->{if(push!=null)push.disable();api.logout();return true;},ok->{imageCache.clear();loginScreen();},null);
    }
    private void loginScreen(){
        accountValidated=false;ownProfile=null;feedMode="latest";
        closeCalls();closeMessenger();if(adminWorkspace!=null)adminWorkspace.clear();if(search!=null)search.clear();if(nativeCircles!=null)nativeCircles.clear();if(profiles!=null)profiles.clear();if(media!=null)media.clear();if(extras!=null)extras.clear();imageCache.clear();if(push!=null&&!api.signedIn())push.clearLocal();
        if(authScreen!=null)authScreen.close();
        generation++;root.removeAllViews();content=null;body=null;
        authScreen=new NativeAuthScreen(this,root,api,io,this::validateAndOpen);authScreen.show();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);rememberPushIntent(intent);
        if(authScreen!=null)authScreen.acceptCallback(intent.getData());else openPendingNotification();
    }
    private void rememberPushIntent(Intent intent){
        String id=intent==null?null:intent.getStringExtra("prangon_notification_id");if(id!=null)try{pendingNotification=SupabaseApi.uuid(id);String recipient=intent.getStringExtra("prangon_notification_recipient");pendingNotificationRecipient=recipient==null?null:SupabaseApi.uuid(recipient);}catch(Exception ignored){pendingNotification=null;pendingNotificationRecipient=null;}
    }
    private void openPendingNotification(){
        if(pendingNotification==null||!accountValidated||api==null||!api.signedIn()||api.recoverySession()||body==null)return;
        String id=pendingNotification,recipient=pendingNotificationRecipient;pendingNotification=null;pendingNotificationRecipient=null;if(recipient!=null&&!recipient.equals(api.userId()))return;showTab("Inbox");
        task(()->api.notification(id),n->{apiSafeMarkRead(id,n);},null);
    }
    private void apiSafeMarkRead(String id,JSONObject n){task(()->{api.markRead(id);return true;},ok->openAlert(n),null);}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(calls!=null&&calls.handleRequestPermissionsResult(request,permissions,results))return;if(messenger!=null&&messenger.handleRequestPermissionsResult(request,permissions,results))return;if(push!=null)push.permissionResult(request,results);}
    private void showTab(String t){
        if(!accountValidated||!api.signedIn()||api.recoverySession())return;
        if(profiles!=null)profiles.detachEmbedded();if(nativeCircles!=null)nativeCircles.detachEmbedded();closeMessenger();tab=t;detailTitle=null;generation++;root.removeAllViews();barsHandler.removeCallbacksAndMessages(null);barsHidden=false;
        shell=new FrameLayout(this);root.addView(shell,new LinearLayout.LayoutParams(-1,0,1));body=new FrameLayout(this);shell.addView(body,new FrameLayout.LayoutParams(-1,-1));
        header=row();header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(13),dp(5),dp(7),dp(5));header.setBackground(design.headerGlass());header.setElevation(dp(5));header.setClipToOutline(false);
        if("Menu".equals(t)){header.setBackgroundColor(card);header.setElevation(0);header.addView(iconControl("Back",text,"Back",()->showTab("Home")),new LinearLayout.LayoutParams(dp(44),dp(44)));header.addView(label("Menu",25,text,true),new LinearLayout.LayoutParams(0,-2,1));FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-1,dp(56),Gravity.TOP);shell.addView(header,hp);}
        else{
            if(!"Home".equals(t)&&!"Chats".equals(t)){header.addView(iconControl("Back",text,"Back",()->showTab("Home")),new LinearLayout.LayoutParams(dp(30),dp(44)));}
            LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);View mark=design.wordmark();brand.addView(mark,new LinearLayout.LayoutParams(dp(75),dp(23)));brand.setOnClickListener(v->showTab("Home"));brand.setContentDescription("Prangon Home");header.addView(brand,new LinearLayout.LayoutParams(0,dp(44),1));
            header.addView(iconControl("Search",text,"Search",()->searchUi().open()),new LinearLayout.LayoutParams(dp(44),dp(44)));
            header.addView(iconControl("Chats",text,"Messages",()->showTab("Chats")),new LinearLayout.LayoutParams(dp(44),dp(44)));
            FrameLayout alert=iconControl("Inbox",text,"Notifications",()->showTab("Inbox"));unreadBadge=label("",9,Color.WHITE,true);unreadBadge.setGravity(Gravity.CENTER);unreadBadge.setBackground(bg(accent,15,0));unreadBadge.setMinWidth(dp(16));unreadBadge.setVisibility(View.GONE);FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(-2,dp(16),Gravity.END|Gravity.TOP);badge.topMargin=dp(2);badge.rightMargin=dp(1);alert.addView(unreadBadge,badge);header.addView(alert,new LinearLayout.LayoutParams(dp(44),dp(44)));
            header.addView(iconControl("Menu",text,"Menu",()->showTab("Menu")),new LinearLayout.LayoutParams(dp(44),dp(44)));
            FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(-1,dp(60),Gravity.TOP);hp.setMargins(dp(12),dp(10),dp(12),0);shell.addView(header,hp);
        }
        nav=row();nav.setPadding(dp(5),dp(5),dp(5),dp(5));nav.setBackground(design.lens(false));nav.setElevation(dp(9));nav.setClipToOutline(false);
        for(String name:new String[]{"Home","Reels","Create","Circles","Profile"}){
            LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(dp(3),dp(4),dp(3),dp(3));item.setMinimumHeight(dp(62));boolean selected=name.equals(t);if(selected){item.setBackground(design.lens(true));item.setElevation(dp(2));}else item.setBackground(design.ripple(Color.TRANSPARENT,99));
            FrameLayout well=new FrameLayout(this);if("Create".equals(name)){well.setBackground(design.coralGradient(99));well.setElevation(dp(3));well.addView(design.icon("Plus",Color.WHITE),new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));}
            else if("Profile".equals(name)){navAvatar=well;well.setBackground(bg(soft,99,selected?accent:0));well.setClipToOutline(true);if(ownProfile!=null)well.addView(avatarView(display(ownProfile),str(ownProfile,"avatar_url")),new FrameLayout.LayoutParams(-1,-1));else{TextView initial=label("?",12,text,true);initial.setGravity(Gravity.CENTER);well.addView(initial,new FrameLayout.LayoutParams(-1,-1));}}
            else well.addView(design.icon(name,selected?accent:text),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));
            item.addView(well,new LinearLayout.LayoutParams(dp("Profile".equals(name)?27:34),dp("Profile".equals(name)?27:31)));gap(item,3);TextView l=label(name,11,text,true);l.setGravity(Gravity.CENTER);add(item,l);item.setContentDescription(name);item.setClickable(true);item.setFocusable(true);
            item.setOnClickListener(v->{if("Reels".equals(name)){media().showReels();return;}if("Create".equals(name)){media().showCreator("post");return;}if(!name.equals(tab)||detailTitle!=null)showTab(name);});nav.addView(item,new LinearLayout.LayoutParams(0,dp(62),1));
        }
        FrameLayout.LayoutParams np=new FrameLayout.LayoutParams(-1,dp(74),Gravity.BOTTOM);np.setMargins(dp(12),0,dp(12),dp(12));shell.addView(nav,np);
        if("Chats".equals(t)){header.setVisibility(View.GONE);nav.setVisibility(View.GONE);content=null;scroll=null;messenger=new NativeMessenger(this,api,()->showTab("Home"),()->{api.clear();loginScreen();message("Please sign in again.");});body.addView(messenger.view(),new FrameLayout.LayoutParams(-1,-1));messenger.setHostActions(()->showTab("Profile"),()->media().showCreator("story"),()->{if(push!=null)push.settings();else showTab("Inbox");},()->profileUi().showHelp());if(calls!=null)messenger.setCallLauncher((friend,conv,video,name)->calls.startOutgoing(friend,conv,video,name));messenger.start();return;}
        if("Menu".equals(t)){nav.setVisibility(View.GONE);}
        newScroll();
        if(!"Menu".equals(t))task(()->new Object[]{api.profile(api.userId()),api.notifications()},data->{ownProfile=(JSONObject)data[0];if(navAvatar!=null){navAvatar.removeAllViews();navAvatar.addView(avatarView(display(ownProfile),str(ownProfile,"avatar_url")),new FrameLayout.LayoutParams(-1,-1));}int n=0;JSONArray notifications=(JSONArray)data[1];for(int i=0;i<notifications.length();i++)if(!notifications.getJSONObject(i).optBoolean("is_read"))n++;if(unreadBadge!=null){unreadBadge.setText(n>=60?"60+":String.valueOf(n));unreadBadge.setVisibility(n>0?View.VISIBLE:View.GONE);}},null);
        switch(t){case "Home":home(null);break;case "Circles":circles();break;case "Inbox":inbox();break;case "Menu":menu();break;default:profileUi().mountProfile(content,api.userId());}
    }
    private FrameLayout iconControl(String glyph,int color,String description,Runnable click){FrameLayout f=new FrameLayout(this);View i=design.icon(glyph,color);f.addView(i,new FrameLayout.LayoutParams(dp(18),dp(18),Gravity.CENTER));f.setBackground(design.ripple(Color.TRANSPARENT,16));f.setContentDescription(description);f.setClickable(true);f.setFocusable(true);f.setOnClickListener(v->click.run());return f;}
    private void showBars(boolean show){
        if(header==null||nav==null||"Chats".equals(tab)||"Menu".equals(tab))return;if(show==!barsHidden)return;barsHidden=!show;
        for(View v:new View[]{header,nav}){v.animate().cancel();if(show){v.setVisibility(View.VISIBLE);v.setAlpha(0f);v.animate().alpha(1).translationY(0).setDuration(190).start();}else{float direction=v==header?-dp(78):dp(90);v.animate().alpha(0).translationY(direction).setDuration(150).withEndAction(()->{if(barsHidden)v.setVisibility(View.INVISIBLE);}).start();}}
    }
    private void newScroll(){
        body.removeAllViews();scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.setClipToPadding(false);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        content=column();int side="Home".equals(tab)?10:12;content.setPadding(dp(side),dp("Menu".equals(tab)?66:82),dp(side),dp("Menu".equals(tab)?20:96));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{if(Math.abs(y-oldY)<dp(2))return;showBars(false);if(revealBars!=null)barsHandler.removeCallbacks(revealBars);revealBars=()->showBars(true);barsHandler.postDelayed(revealBars,230);});
    }
    private void detail(String title){generation++;detailTitle=title;header.removeAllViews();header.addView(iconControl("Back",text,"Back",()->showTab(tab)),new LinearLayout.LayoutParams(dp(44),dp(44)));header.addView(label(title,21,text,true),new LinearLayout.LayoutParams(0,-2,1));newScroll();}
    private void home(String cursor){
        final String mode=feedMode;
        if(cursor==null){content.removeAllViews();LinearLayout tabs=row();String[] keys={"foryou","friends","latest"},names={"For you","Friends","Latest"};
            for(int i=0;i<keys.length;i++){String key=keys[i];LinearLayout item=column();TextView l=label(names[i],14,key.equals(mode)?text:secondary,key.equals(mode));l.setGravity(Gravity.CENTER);item.addView(l,new LinearLayout.LayoutParams(-1,dp(40)));View line=new View(this);line.setBackground(bg(key.equals(mode)?accent:Color.TRANSPARENT,2,0));LinearLayout.LayoutParams lineLp=new LinearLayout.LayoutParams(dp(32),dp(2));lineLp.gravity=Gravity.CENTER_HORIZONTAL;item.addView(line,lineLp);item.setOnClickListener(v->{if(!key.equals(feedMode)){feedMode=key;generation++;home(null);}});item.setContentDescription(names[i]);tabs.addView(item,new LinearLayout.LayoutParams(0,dp(43),1));}add(content,tabs);divider(content);
            HorizontalScrollView horizontal=new HorizontalScrollView(this);horizontal.setHorizontalScrollBarEnabled(false);horizontal.setOverScrollMode(View.OVER_SCROLL_NEVER);LinearLayout rail=row();rail.setGravity(Gravity.TOP);rail.setPadding(dp(14),dp(12),dp(14),dp(10));horizontal.addView(rail,new HorizontalScrollView.LayoutParams(-2,-2));add(content,horizontal);storyRail(rail,Collections.emptyList(),new HashMap<>());
            task(()->{List<NativeMedia.MediaItem> stories=NativeMedia.fetchStories(api);LinkedHashSet<String> ids=new LinkedHashSet<>();ids.add(api.userId());for(NativeMedia.MediaItem i:stories)ids.add(i.owner);StringBuilder filter=new StringBuilder("in.(");for(String u:ids){if(filter.length()>4)filter.append(',');filter.append(SupabaseApi.uuid(u));}filter.append(')');JSONArray people=api.list("profiles","select","id,username,display_name,avatar_url","id",filter.toString(),"limit","100");Map<String,JSONObject> map=new HashMap<>();for(int i=0;i<people.length();i++){JSONObject p=people.getJSONObject(i);map.put(str(p,"id"),p);}return new Object[]{stories,map};},data->storyRail(rail,(List<NativeMedia.MediaItem>)data[0],(Map<String,JSONObject>)data[1]),null);
            LinearLayout composer=row();composer.setBackground(bg(card,15,border));composer.setPadding(dp(13),0,dp(10),0);composer.addView(design.icon("Pen",secondary),new LinearLayout.LayoutParams(dp(20),dp(20)));hgap(composer,11);TextView hint=label("What's on your mind?",14,secondary,false);composer.addView(hint,new LinearLayout.LayoutParams(0,-2,1));composer.addView(iconControl("Image",accent,"Add photo",()->media().showCreator("post")),new LinearLayout.LayoutParams(dp(36),dp(44)));composer.setOnClickListener(v->media().showCreator("post"));LinearLayout.LayoutParams comp=new LinearLayout.LayoutParams(-1,dp(46));comp.setMargins(dp(3),0,dp(3),dp(11));content.addView(composer,comp);divider(content);newYear(content);
            feedPosts=column();add(content,feedPosts);gap(content,8);LinearLayout skeleton=column();skeleton.setGravity(Gravity.CENTER);skeleton.setPadding(0,dp(20),0,dp(20));ProgressBar progress=new ProgressBar(this);progress.setIndeterminateTintList(ColorStateList.valueOf(accent));skeleton.addView(progress,new LinearLayout.LayoutParams(dp(25),dp(25)));add(feedPosts,skeleton);
        }
        final LinearLayout target=feedPosts;task(()->NativeFeedParity.load(api,mode,cursor),page->{if(target!=feedPosts||!mode.equals(feedMode))return;if(cursor==null)target.removeAllViews();if(page.posts.length()==0&&cursor==null){LinearLayout empty=column();empty.setGravity(Gravity.CENTER);empty.setPadding(dp(15),dp(30),dp(15),dp(30));empty.addView(design.icon("Camera",secondary),new LinearLayout.LayoutParams(dp(27),dp(27)));gap(empty,8);add(empty,label("No posts yet",16,text,true));gap(empty,5);add(empty,label("Follow people to see their posts here.",13,secondary,false));gap(empty,10);add(empty,button("Discover people",false,()->profileUi().showPeople()));add(target,empty);}
            for(int i=0;i<page.posts.length();i++)postCard(target,page.posts.getJSONObject(i),true);
            if(page.next!=null){TextView more=button("Load more",false,()->{target.removeView(morePlaceholder(target));home(page.next);});add(target,more);}
        },()->home(null));
    }
    private View morePlaceholder(LinearLayout target){return target.getChildAt(target.getChildCount()-1);}
    private void divider(LinearLayout parent){View v=new View(this);v.setBackgroundColor(border);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void storyRail(LinearLayout rail,List<NativeMedia.MediaItem> stories,Map<String,JSONObject> people){
        rail.removeAllViews();Set<String> seen=new HashSet<>();boolean own=false;for(NativeMedia.MediaItem story:stories)if(story.owner.equals(api.userId()))own=true;
        JSONObject me=people.containsKey(api.userId())?people.get(api.userId()):ownProfile;storyBubble(rail,me,"Your Story",true,own,false,own?()->media().showStoryFor(api.userId()):()->media().showCreator("story"));
        seen.add(api.userId());for(NativeMedia.MediaItem story:stories){if(!seen.add(story.owner))continue;JSONObject p=people.get(story.owner);if(p==null)p=story.row.optJSONObject("profiles");String name=story.name.split(" ")[0];storyBubble(rail,p,name,false,true,story.restricted,()->media().showStoryFor(story.owner));if(seen.size()>=16)break;}
    }
    private void storyBubble(LinearLayout rail,JSONObject profile,String name,boolean mine,boolean active,boolean close,Runnable click){
        LinearLayout item=column();item.setGravity(Gravity.CENTER_HORIZONTAL);FrameLayout outer=new FrameLayout(this);outer.setBackground(active?bg(close?0xff10b981:accent,99,0):bg(border,99,0));outer.setPadding(dp(active?3:2),dp(active?3:2),dp(active?3:2),dp(active?3:2));FrameLayout inner=new FrameLayout(this);inner.setBackground(bg(bg,99,0));inner.setPadding(dp(2),dp(2),dp(2),dp(2));outer.addView(inner,new FrameLayout.LayoutParams(-1,-1));FrameLayout icon=new FrameLayout(this);icon.setBackground(bg(soft,99,0));icon.setClipToOutline(true);inner.addView(icon,new FrameLayout.LayoutParams(-1,-1));icon.addView(design.icon("Profile",secondary),new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));String url=str(profile,"avatar_url");if(!url.isEmpty()){ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);icon.addView(photo,new FrameLayout.LayoutParams(-1,-1));image(photo,url);}
        FrameLayout wrap=new FrameLayout(this);wrap.addView(outer,new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.TOP|Gravity.START));outer.setOnClickListener(v->click.run());outer.setContentDescription(mine?"Your story":"View "+name+" story");
        if(mine){FrameLayout plus=new FrameLayout(this);plus.setBackground(bg(accent,99,card));plus.addView(design.icon("Plus",Color.WHITE),new FrameLayout.LayoutParams(dp(13),dp(13),Gravity.CENTER));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(21),dp(21),Gravity.END|Gravity.BOTTOM);wrap.addView(plus,lp);plus.setOnClickListener(v->media().showCreator("story"));plus.setContentDescription("Add story");}
        item.addView(wrap,new LinearLayout.LayoutParams(dp(59),dp(59)));gap(item,4);TextView l=label(name,11,text,mine);l.setGravity(Gravity.CENTER);l.setSingleLine(true);l.setEllipsize(android.text.TextUtils.TruncateAt.END);item.addView(l,new LinearLayout.LayoutParams(dp(62),-2));rail.addView(item,new LinearLayout.LayoutParams(dp(66),-2));hgap(rail,11);
    }
    private void newYear(LinearLayout parent){long now=System.currentTimeMillis();if(now>=1799604000000L||now<1798653600000L)return;gap(parent,8);LinearLayout card=row();card.setPadding(dp(11),dp(8),dp(8),dp(8));card.setBackground(bg(dark?0xff271f17:0xfffffaf2,13,dark?0xff66523b:0xffe9c99b));TextView star=label("✧",27,0xffe9a64f,false);star.setGravity(Gravity.CENTER);star.setBackground(bg(dark?0xff3d2b19:0xfffff0db,11,0));card.addView(star,new LinearLayout.LayoutParams(dp(42),dp(42)));hgap(card,10);LinearLayout words=column();boolean eve=now<1798740000000L;add(words,label(eve?"2027 begins in":"Happy New Year 2027",13,text,true));TextView time=label("",18,0xff994f13,true);if(eve){LinearLayout clock=row();clock.addView(time,new LinearLayout.LayoutParams(-2,-2));hgap(clock,7);clock.addView(label("Dhaka time",11,secondary,false));add(words,clock);Runnable ticker=new Runnable(){public void run(){if(!time.isAttachedToWindow())return;long remaining=Math.max(0,(1798740000000L-System.currentTimeMillis())/1000);time.setText(String.format(Locale.US,"%02d:%02d:%02d",remaining/3600,(remaining%3600)/60,remaining%60));time.postDelayed(this,1000);}};time.post(ticker);}else{add(words,label("Wishing you a wonderful year",12,secondary,false));}card.addView(words,new LinearLayout.LayoutParams(0,-2,1));TextView close=label("×",20,secondary,false);close.setGravity(Gravity.CENTER);card.addView(close,new LinearLayout.LayoutParams(dp(38),dp(42)));close.setOnClickListener(v->{parent.removeView(card);getPreferences(MODE_PRIVATE).edit().putBoolean("newyear_dismissed",true).apply();});if(!getPreferences(MODE_PRIVATE).getBoolean("newyear_dismissed",false))add(parent,card);gap(parent,8);}
    private String relativeDate(JSONObject post){String raw=str(post,"created_at");try{String input=raw.replaceFirst(" ","T").replaceFirst("\\.[0-9]+(?=Z|[+-]|$)","");if(input.endsWith("Z"))input=input.substring(0,input.length()-1)+"+0000";input=input.replaceFirst("([+-][0-9]{2}):([0-9]{2})$","$1$2");if(input.matches(".*[+-][0-9]{2}$"))input+="00";java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);long min=Math.max(0,(System.currentTimeMillis()-f.parse(input).getTime())/60000);return min<1?"less than a minute ago":min<60?min+" min ago":min<1440?min/60+" hr ago":min/1440+" d ago";}catch(Exception e){return date(post);}}
    private LinearLayout postAction(String glyph,String title,String count,Runnable action){LinearLayout r=row();r.setGravity(Gravity.CENTER);r.setPadding(dp(5),0,dp(5),0);r.setBackground(bg(dark?0x7727272a:0x77efedeb,99,dark?0xff343437:0xffe9e5e2));r.addView(design.icon(glyph,secondary),new LinearLayout.LayoutParams(dp(20),dp(20)));if(!count.isEmpty()){hgap(r,6);TextView t=label(count,13,text,true);t.setTag("count");r.addView(t,new LinearLayout.LayoutParams(-2,-2));}r.setContentDescription(title);r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->action.run());return r;}
    private void postCard(JSONObject post,boolean interactive)throws Exception{postCard(content,post,interactive);}
    private void postCard(LinearLayout parent,JSONObject post,boolean interactive)throws Exception{
        LinearLayout c=column();c.setPadding(0,dp(10),0,dp(5));c.setBackground(bg(card,12,dark?0xff343437:0xffeeebe8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,0,0,dp(8));parent.addView(c,lp);
        JSONObject author=post.optJSONObject("profiles");String authorId=str(post,"user_id"),id=str(post,"id");String visibility=NativeContentApi.normalizeVisibility(str(post,"visibility"));
        LinearLayout who=row();who.setPadding(dp(12),0,dp(10),0);View av=avatarView(display(author),str(author,"avatar_url"));who.addView(av,new LinearLayout.LayoutParams(dp(40),dp(40)));hgap(who,10);
        LinearLayout names=column();add(names,label(display(author)+(author!=null&&author.optBoolean("is_verified")?"  ✓":""),15,text,true));gap(names,5);String meta="@"+str(author,"username")+"  ·  "+relativeDate(post);add(names,label(meta,11,secondary,false));if("close_friends".equals(visibility)){gap(names,3);add(names,label("★ Close Friends",11,0xff0e8767,true));}who.addView(names,new LinearLayout.LayoutParams(0,-2,1));if(authorId.matches("[a-fA-F0-9-]{36}")){av.setOnClickListener(v->profileUi().showProfile(authorId));names.setOnClickListener(v->profileUi().showProfile(authorId));}
        FrameLayout more=iconControl("More",text,"Post options",()->postOptions(id,authorId,post));who.addView(more,new LinearLayout.LayoutParams(dp(40),dp(40)));add(c,who);
        String caption=str(post,"caption");if(!caption.isEmpty()){gap(c,14);LinearLayout copy=column();copy.setPadding(dp(12),0,dp(12),0);TextView cap=label(caption,15,text,false);cap.setLineSpacing(dp(6),1);cap.setMaxLines(4);cap.setEllipsize(android.text.TextUtils.TruncateAt.END);add(copy,cap);if(caption.length()>200){TextView expand=label("Read more",13,accent,true);expand.setPadding(0,dp(5),0,dp(6));expand.setOnClickListener(v->{cap.setMaxLines(Integer.MAX_VALUE);expand.setVisibility(View.GONE);});add(copy,expand);}add(c,copy);}
        List<JSONObject> assets=NativeContentApi.postAssets(post);if(!assets.isEmpty()){gap(c,20);NativeFeedGallery gallery=new NativeFeedGallery(this,design,assets,(target,m,ready)->loadFeedImage(target,m,authorId,id,visibility,ready),()->media().showPost(id));LinearLayout.LayoutParams mediaLp=new LinearLayout.LayoutParams(-1,dp(230));mediaLp.setMargins(dp(9),0,dp(9),0);c.addView(gallery,mediaLp);}
        if(interactive){gap(c,10);final int[] count={post.optInt("likes_count",0)};TextView countPill=label(String.valueOf(count[0]),12,text,true);countPill.setGravity(Gravity.CENTER);countPill.setPadding(dp(14),dp(5),dp(14),dp(5));countPill.setBackground(bg(soft,99,border));LinearLayout.LayoutParams pillLp=new LinearLayout.LayoutParams(-2,dp(30));pillLp.setMargins(dp(16),dp(2),0,dp(5));c.addView(countPill,pillLp);countPill.setVisibility(count[0]>0?View.VISIBLE:View.GONE);
            LinearLayout actions=row();actions.setPadding(dp(8),0,dp(8),0);final LinearLayout[] like={null};like[0]=postAction("Heart","Like",String.valueOf(count[0]),()->{like[0].setEnabled(false);task(()->api.toggleLike(id),liked->{count[0]=Math.max(0,count[0]+(liked?1:-1));((NativeDesign.Icon)like[0].getChildAt(0)).setGlyph(liked?"HeartFill":"Heart",liked?accent:secondary);TextView value=like[0].findViewWithTag("count");value.setText(String.valueOf(count[0]));countPill.setText(String.valueOf(count[0]));countPill.setVisibility(count[0]>0?View.VISIBLE:View.GONE);like[0].setEnabled(true);},()->like[0].setEnabled(true));});actions.addView(like[0],new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,5);
            actions.addView(postAction("Comment","Comments",post.optInt("comments_count")>0?String.valueOf(post.optInt("comments_count")):"",()->openComments(id)),new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,5);actions.addView(postAction("Share","Share post","",()->sharePost(id)),new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,5);
            final LinearLayout[] save={null};save[0]=postAction("Bookmark","Save post","",()->task(()->NativeContentApi.toggleSaved(api,api.userId(),id),saved->{((NativeDesign.Icon)save[0].getChildAt(0)).setGlyph(saved?"BookmarkFill":"Bookmark",saved?accent:secondary);message(saved?"Saved":"Removed from saved");},null));actions.addView(save[0],new LinearLayout.LayoutParams(0,dp(44),1));add(c,actions);
        }
    }
    private void sharePost(String id){try{SupabaseApi.uuid(id);Intent share=new Intent(Intent.ACTION_SEND);share.setType("text/plain");share.putExtra(Intent.EXTRA_TEXT,"https://prangon.lovable.app/post/"+id);startActivity(Intent.createChooser(share,"Share post"));}catch(Exception ignored){message("Post unavailable");}}
    private void postOptions(String id,String owner,JSONObject post){String[] choices={"Open post","Share","Save or remove saved","Report"};new AlertDialog.Builder(this).setTitle("Post options").setItems(choices,(d,i)->{if(i==0)media().showPost(id);else if(i==1)sharePost(id);else if(i==2)task(()->NativeContentApi.toggleSaved(api,api.userId(),id),saved->message(saved?"Saved":"Removed from saved"),null);else profileUi().reportPost(id);}).setNegativeButton("Cancel",null).show();}
    private void menu(){content.removeAllViews();LinearLayout profile=surface(content);LinearLayout r=row();r.addView(avatarView(ownProfile==null?"?":display(ownProfile),str(ownProfile,"avatar_url")),new LinearLayout.LayoutParams(dp(50),dp(50)));hgap(r,11);LinearLayout words=column();add(words,label(ownProfile==null?"Your profile":display(ownProfile),17,text,true));add(words,label("@"+str(ownProfile,"username"),13,secondary,false));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.addView(design.icon("ChevronRight",secondary),new LinearLayout.LayoutParams(dp(20),dp(20)));add(profile,r);profile.setOnClickListener(v->showTab("Profile"));gap(content,6);menuRow(content,"Close Friends","Choose who sees your Close Friends posts, stories and notes","Circles",()->profileUi().showCloseFriends());gap(content,13);add(content,label("FEATURES",11,secondary,true));gap(content,8);
      LinearLayout group=surface(content);menuRow(group,"Messages","Your conversations","Chats",()->showTab("Chats"));divider(group);menuRow(group,"Notifications","Manage your alerts","Inbox",()->showTab("Inbox"));divider(group);menuRow(group,"Followers","Find people","Circles",()->profileUi().showPeople());divider(group);menuRow(group,"Reels","Watch short videos","Reels",()->media().showReels());divider(group);menuRow(group,"Notes","Share a 24-hour note","Pen",()->extras().openNotes());divider(group);menuRow(group,"Saved posts","Your favourites","Bookmark",()->profileUi().showSaved());divider(group);menuRow(group,"Settings","Account preferences","Menu",()->profileUi().showSettings());View admin=adminUi().entryButton();add(content,admin);}
    private void menuRow(LinearLayout parent,String title,String sub,String glyph,Runnable action){LinearLayout r=row();r.setPadding(dp(7),dp(10),dp(7),dp(10));FrameLayout ic=new FrameLayout(this);ic.setBackground(bg(soft,13,0));ic.addView(design.icon(glyph,text),new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));r.addView(ic,new LinearLayout.LayoutParams(dp(42),dp(42)));hgap(r,11);LinearLayout words=column();add(words,label(title,15,text,true));gap(words,3);add(words,label(sub,12,secondary,false));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.addView(design.icon("ChevronRight",secondary),new LinearLayout.LayoutParams(dp(18),dp(18)));r.setOnClickListener(v->action.run());add(parent,r);}
    private TextView avatar(String name){String letter=name.isEmpty()?"P":name.substring(0,1).toUpperCase(Locale.US);TextView v=label(letter,15,secondary,true);v.setGravity(Gravity.CENTER);v.setBackground(bg(soft,100,0));return v;}
    private View avatarView(String name,String url){
        FrameLayout f=new FrameLayout(this);f.setBackground(bg(soft,100,0));f.setClipToOutline(true);
        f.addView(avatar(name),new FrameLayout.LayoutParams(-1,-1));
        if(url!=null&&!url.isEmpty()){
            ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);f.addView(photo,new FrameLayout.LayoutParams(-1,-1));image(photo,url);
        }return f;
    }
    private void image(ImageView target,String url){fetchImage(target,url,false,()->{});}
    private void loadFeedImage(ImageView target,JSONObject item,String owner,String post,String visibility,Runnable ready){
        String mediaUrl=str(item,"media_url"),viewer=api.userId();int g=generation;
        boolean privateMedia="close_friends".equals(visibility);
        if(!privateMedia&&NativeContentApi.publicUrl(mediaUrl,"post-media",owner)&&imageCache.containsKey(viewer+"|"+mediaUrl)){fetchImage(target,mediaUrl,false,ready);return;}
        Runnable request=()->{if(g!=generation||!viewer.equals(api.userId())||!target.isAttachedToWindow())return;if(privateMedia){io.execute(()->{try{String signed=NativeContentApi.resolve(api,viewer,mediaUrl,visibility,owner,"post",post);runOnUiThread(()->{if(g==generation&&viewer.equals(api.userId())&&target.isAttachedToWindow())fetchImage(target,signed,true,ready);});}catch(Exception ignored){}});}
            else if(NativeContentApi.publicUrl(mediaUrl,"post-media",owner))fetchImage(target,mediaUrl,false,ready);};
        View gallery=target;while(gallery.getParent() instanceof View&&!(gallery instanceof NativeFeedGallery))gallery=(View)gallery.getParent();final View visibleGallery=gallery;
        ViewTreeObserver.OnPreDrawListener watcher=new ViewTreeObserver.OnPreDrawListener(){public boolean onPreDraw(){Rect rect=new Rect();if(g!=generation||!target.isAttachedToWindow()||visibleGallery.getGlobalVisibleRect(rect)){if(visibleGallery.getViewTreeObserver().isAlive())visibleGallery.getViewTreeObserver().removeOnPreDrawListener(this);if(g==generation&&target.isAttachedToWindow())request.run();}return true;}};
        Rect rect=new Rect();if(target.isAttachedToWindow()&&visibleGallery.getGlobalVisibleRect(rect))request.run();else if(visibleGallery.getViewTreeObserver().isAlive())visibleGallery.getViewTreeObserver().addOnPreDrawListener(watcher);
    }
    private void fetchImage(ImageView target,String url,boolean restricted,Runnable ready){
        String viewer=api.userId();final int g=generation;try{Uri u=Uri.parse(url);String host=u.getHost(),path=u.getPath();if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getFragment()!=null||path==null)return;
            if(restricted){if(!"tlknidtjixekowxmhacw.supabase.co".equals(host)||!path.startsWith("/storage/v1/object/sign/close-friends-media/")||u.getQuery()==null)return;}
            else if(!("tlknidtjixekowxmhacw.supabase.co".equals(host)&&path.startsWith("/storage/v1/object/public/")&&!path.contains("/close-friends-media/")&&u.getQuery()==null||"res.cloudinary.com".equals(host)))return;
        }catch(Exception ignored){return;}
        String cacheKey=viewer+"|"+url;if(!restricted){Bitmap existing=imageCache.get(cacheKey);if(existing!=null){target.setImageBitmap(existing);ready.run();return;}}
        imageIo.execute(()->{try{if(g!=generation||!viewer.equals(api.userId()))return;javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)new URL(url).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(10000);byte[] data;
            try{if(c.getResponseCode()!=200)return;ByteArrayOutputStream o=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(o.size()+n>12*1024*1024)return;o.write(b,0,n);}}data=o.toByteArray();}finally{c.disconnect();}
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);int sample=1;while(Math.max(opts.outHeight,opts.outWidth)/sample>1400)sample*=2;opts.inJustDecodeBounds=false;opts.inSampleSize=sample;Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(bitmap!=null)runOnUiThread(()->{if(g==generation&&!isFinishing()&&viewer.equals(api.userId())&&target.isAttachedToWindow()){if(!restricted)imageCache.put(cacheKey,bitmap);target.setImageBitmap(bitmap);ready.run();}});
        }catch(Exception ignored){}});
    }
    private void openComments(String id){
        task(()->api.comments(id),rows->{LinearLayout panel=column();panel.setPadding(dp(18),dp(8),dp(18),dp(10));ScrollView sv=new ScrollView(this);LinearLayout list=column();
            if(rows.length()==0)add(list,label("No comments yet.",14,secondary,false));
            for(int i=0;i<rows.length();i++){JSONObject c=rows.getJSONObject(i);add(list,label(display(c.optJSONObject("profiles")),13,text,true));gap(list,4);add(list,label(str(c,"content"),14,text,false));gap(list,13);}
            sv.addView(list);panel.addView(sv,new LinearLayout.LayoutParams(-1,dp(210)));EditText answer=input("Write a comment",false);add(panel,answer);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Comments").setView(panel).setNegativeButton("Close",null).setPositiveButton("Send",null).create();dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String s=answer.getText().toString().trim();if(s.isEmpty())return;task(()->{api.comment(id,s);return true;},done->{dialog.dismiss();message("Comment posted");openComments(id);},null);});
        },null);
    }
    private void circles(){content.removeAllViews();circlesUi().mountDirectory(content);}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(nativeCircles!=null&&nativeCircles.handleActivityResult(request,result,data))return;
        if(profiles!=null&&profiles.handleActivityResult(request,result,data))return;
        if(messenger!=null&&messenger.handleActivityResult(request,result,data))return;
        if(media!=null&&media.handleActivityResult(request,result,data))return;
    }
    private void inbox(){loading();task(()->api.notifications(),rows->{content.removeAllViews();LinearLayout head=row();head.addView(label("Notifications",20,text,true),new LinearLayout.LayoutParams(0,-2,1));head.addView(button("Mark all read",false,()->task(()->{api.markAllRead();return true;},ok->inbox(),null)),new LinearLayout.LayoutParams(-2,-2));add(content,head);gap(content,12);if(push!=null){add(content,button("Native notification settings",false,push::settings));gap(content,10);}
        for(int i=0;i<rows.length();i++){JSONObject n=rows.getJSONObject(i);LinearLayout c=surface(content);add(c,label(str(n,"title"),15,text,true));gap(c,5);JSONObject actor=n.optJSONObject("from_user");add(c,label((actor!=null?display(actor)+" · ":"")+str(n,"message"),14,secondary,false));gap(c,6);add(c,label((n.optBoolean("is_read")?"":"New · ")+date(n),11,n.optBoolean("is_read")?secondary:accent,true));c.setOnClickListener(v->{task(()->{api.markRead(str(n,"id"));return true;},ok->openAlert(n),null);});}if(rows.length()==0)empty("You're all caught up","New activity will appear here.");},()->inbox());}
    private void openAlert(JSONObject notification){
        String url=str(notification,"action_url");
        try{
            Uri u=Uri.parse(url);if(u.getScheme()!=null||u.getAuthority()!=null)throw new Exception();List<String> path=u.getPathSegments();
            if(path.size()==2&&path.get(0).equals("post")){media().showPost(SupabaseApi.uuid(path.get(1)));return;}
            if(path.size()==2&&path.get(0).equals("profile")){profileUi().showProfile(SupabaseApi.uuid(path.get(1)));return;}
            if(path.size()==2&&path.get(0).equals("groups")){
                if(!NativeFeatures.PRIVATE_CHAT_MIGRATION_READY){message("Group messages require the staged server update.");return;}
                String id=SupabaseApi.uuid(path.get(1));showTab("Chats");messenger.openGroup(id);return;
            }
            if(path.size()==1&&path.get(0).equals("messages")){
                String call=u.getQueryParameter("call"),friend=u.getQueryParameter("friend"),group=u.getQueryParameter("group"),conversation=u.getQueryParameter("conversation");
                if(call!=null){ensureCalls();if(calls!=null)calls.openInvite(SupabaseApi.uuid(call));else message("Calls unavailable on this device.");return;}
                showTab("Chats");if(group!=null){if(NativeFeatures.PRIVATE_CHAT_MIGRATION_READY)messenger.openGroup(SupabaseApi.uuid(group));else message("Group messages require the staged server update.");}else if(conversation!=null)messenger.openConversation(SupabaseApi.uuid(conversation));else if(friend!=null)messenger.openFriend(SupabaseApi.uuid(friend));return;
            }
            if(path.size()==1&&path.get(0).equals("circles")){String id=u.getQueryParameter("circle");if(id!=null){circlesUi().openCircle(SupabaseApi.uuid(id));return;}showTab("Circles");return;}
        }catch(Exception ignored){}
        new AlertDialog.Builder(this).setTitle(str(notification,"title")).setMessage(str(notification,"message")+"\n\nThis alert has been marked read.").setPositiveButton("OK",null).show();
    }
    @Override protected void onResume(){
        super.onResume();
        if(push!=null&&opened)push.resume();
        if(calls!=null)calls.resume();if(messenger!=null)messenger.resume();
        if(opened&&api!=null&&api.signedIn()&&body!=null&&body.isAttachedToWindow()){
            final int g=generation;
            io.execute(()->{try{api.validateActiveAccount();}catch(SupabaseApi.ApiError ex){if(ex.status==401||ex.status==403)runOnUiThread(()->{if(g==generation&&!isFinishing()){api.clear();loginScreen();message(ex.getMessage());}});}catch(Exception ignored){}});
        }
    }
    @Override protected void onPause(){if(extras!=null)extras.pause();if(calls!=null)calls.pause();if(messenger!=null)messenger.pause();if(media!=null)media.pause();super.onPause();}
    @Override public void onBackPressed(){if(!opened){super.onBackPressed();return;}if(authScreen!=null){if(authScreen.back())return;super.onBackPressed();return;}if(!accountValidated)return;if(calls!=null&&calls.back())return;if(messenger!=null&&messenger.back())return;if(detailTitle!=null)showTab(tab);else if(!"Home".equals(tab)&&api.signedIn())showTab("Home");else super.onBackPressed();}
    @Override protected void onDestroy(){if(push!=null)push.close();if(authScreen!=null)authScreen.close();closeCalls();closeMessenger();if(adminWorkspace!=null)adminWorkspace.close();if(search!=null)search.close();if(profiles!=null)profiles.close();if(nativeCircles!=null)nativeCircles.close();if(media!=null)media.close();if(extras!=null)extras.clear();io.shutdownNow();imageIo.shutdownNow();imageCache.clear();super.onDestroy();}
    /** Native vector nav icons (Canvas strokes, no web fonts/images). */
    private final class Glyph extends View {
        private final String name;private final Paint p=new Paint(3);
        Glyph(String n,int c){super(NativeActivity.this);name=n;p.setColor(c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.9f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);
            Path x=new Path();
            switch(name){
                case "Home":x.moveTo(3,11);x.lineTo(12,3);x.lineTo(21,11);x.moveTo(5,10);x.lineTo(5,21);x.lineTo(10,21);x.lineTo(10,15);x.lineTo(14,15);x.lineTo(14,21);x.lineTo(19,21);x.lineTo(19,10);canvas.drawPath(x,p);break;
                case "Circles":canvas.drawCircle(9,8,3,p);canvas.drawCircle(17,9,2.5f,p);canvas.drawRoundRect(3,13,15,21,4,4,p);x.moveTo(16,14);x.cubicTo(22,14,22,17,22,20);canvas.drawPath(x,p);break;
                case "Chats":canvas.drawRoundRect(3,3,21,17,6,6,p);x.moveTo(7,17);x.lineTo(7,21);x.lineTo(12,17);canvas.drawPath(x,p);canvas.drawLine(7,9,17,9,p);canvas.drawLine(7,12,14,12,p);break;
                case "Create":canvas.drawRoundRect(3,3,21,21,6,6,p);canvas.drawLine(12,7,12,17,p);canvas.drawLine(7,12,17,12,p);break;
                case "Inbox":x.moveTo(5,16);x.lineTo(6,14);x.lineTo(6,10);x.cubicTo(6,3,18,3,18,10);x.lineTo(18,14);x.lineTo(19,16);x.close();canvas.drawPath(x,p);canvas.drawLine(10,20,14,20,p);break;
                default:canvas.drawCircle(12,8,4,p);canvas.drawRoundRect(4,14,20,22,5,5,p);
            }canvas.restore();}
    }
}
