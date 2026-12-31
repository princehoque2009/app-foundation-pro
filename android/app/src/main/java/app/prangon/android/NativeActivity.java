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
    private NativeMessenger messenger;
    private NativeMedia media;
    private NativeSocialExtrasDialog extras;
    private LinearLayout root,header,nav,content;
    private FrameLayout body;
    private ScrollView scroll;
    private int bg,card,text,secondary,border,soft,accent=Color.rgb(237,62,83),accentSoft;
    private boolean dark;
    private String tab="Home", detailTitle=null, composeCircle=null;
    private int generation=0;
    private Uri selectedPhoto;
    private String selectedMime;
    private EditText composeText;
    private ImageView photoPreview;
    private TextView photoLabel;
    private boolean publishing;
    private static final int PHOTO_REQUEST=80;
    private interface Work<T>{T run()throws Exception;}
    private interface Result<T>{void accept(T value)throws Exception;}

    private String startupStage="activity";
    private boolean opened;
    @Override public void onCreate(Bundle state){
        // Never restore old WebView/TWA activity state into this native UI.
        super.onCreate(null);
        try{startNative();}catch(RuntimeException|LinkageError ex){startupFailed(ex);}
    }
    private void startNative(){
        opened=false;startupStage="palette";
        dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:Color.WHITE;text=dark?0xfff2f1f1:0xff252226;
        secondary=dark?0xffa5a3ae:0xff756e75;border=dark?0xff343239:0xffe8e3e2;soft=dark?0xff29272d:0xfff0eded;
        accentSoft=dark?0xff42242d:0xffffe7ea;
        startupStage="window";
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        startupStage="root";
        root=column();root.setBackgroundColor(bg);setContentView(root);
        configureInsets();
        startupStage="account";
        // Optional media/chat classes are intentionally loaded only when used.
        // A bad keystore or restored session cannot prevent the login UI.
        api=new SupabaseApi(new SecureSessionStore(this));
        startupStage="sign-in";
        if(api.signedIn())validateAndOpen();else loginScreen();
        opened=true;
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
        opened=false;generation++;
        String code="1.2.1 · Android API "+Build.VERSION.SDK_INT+" · "+startupStage+" · "+error.getClass().getSimpleName();
        android.util.Log.e("PrangonStartup",code);
        // Don't expose tokens, exception messages or arbitrary device details.
        try{
            closeMessenger();if(media!=null){media.close();media=null;}if(extras!=null){extras.clear();extras=null;}
        }catch(RuntimeException|LinkageError ignored){}
        ScrollView safe=new ScrollView(this);safe.setFillViewport(true);LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(32,48,32,32);box.setGravity(Gravity.CENTER_VERTICAL);safe.addView(box);setContentView(safe);
        TextView title=new TextView(this);title.setText("Prangon couldn't start");title.setTextSize(24);box.addView(title);
        TextView description=new TextView(this);description.setText("Try again. If this keeps happening, reset only the saved sign-in on this device. Your account and posts are not deleted.");description.setPadding(0,16,0,16);box.addView(description);
        TextView diagnostic=new TextView(this);diagnostic.setText(code);diagnostic.setTextIsSelectable(true);box.addView(diagnostic);
        Button retry=new Button(this);retry.setText("Try again");retry.setOnClickListener(v->{try{startNative();}catch(RuntimeException|LinkageError e){startupFailed(e);}});box.addView(retry);
        Button reset=new Button(this);reset.setText("Reset local sign-in");reset.setOnClickListener(v->{try{if(api!=null)api.clear();else getSharedPreferences("native-auth-v1",MODE_PRIVATE).edit().clear().commit();startNative();}catch(RuntimeException|LinkageError e){startupFailed(e);}});box.addView(reset);
    }
    private NativeMedia media(){if(media==null)media=new NativeMedia(this,api,io);return media;}
    private NativeSocialExtrasDialog extras(){if(extras==null)extras=new NativeSocialExtrasDialog(this,api,io);return extras;}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private GradientDrawable bg(int color,int radius,int line){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(line!=0)d.setStroke(dp(1),line);return d;}
    private TextView label(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(dp(2),1);return t;}
    private void gap(LinearLayout to,int size){View v=new View(this);to.addView(v,new LinearLayout.LayoutParams(1,dp(size)));}
    private void hgap(LinearLayout to,int size){View v=new View(this);to.addView(v,new LinearLayout.LayoutParams(dp(size),1));}
    private void add(LinearLayout to,View v){to.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private TextView button(String s,boolean primary,Runnable action){
        TextView b=label(s,14,primary?Color.WHITE:accent,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(46));b.setPadding(dp(13),dp(10),dp(13),dp(10));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(dark?0x33ffffff:0x20ff4f5a),bg(primary?accent:accentSoft,14,0),null));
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
        generation++;root.removeAllViews();content=null;
        LinearLayout panel=column();panel.setGravity(Gravity.CENTER);panel.setPadding(dp(24),dp(24),dp(24),dp(24));root.addView(panel,new LinearLayout.LayoutParams(-1,-1));
        ProgressBar progress=new ProgressBar(this);progress.setIndeterminateTintList(ColorStateList.valueOf(accent));panel.addView(progress,new LinearLayout.LayoutParams(dp(34),dp(34)));gap(panel,15);add(panel,label("Checking your account…",15,secondary,false));
        int g=generation;io.execute(()->{try{api.validateActiveAccount();runOnUiThread(()->{if(g==generation&&!isFinishing())try{startupStage="home";showTab("Home");}catch(RuntimeException|LinkageError e){startupFailed(e);}});}
            catch(Exception ex){runOnUiThread(()->{if(g!=generation||isFinishing())return;
                if(ex instanceof SupabaseApi.ApiError&&(((SupabaseApi.ApiError)ex).status==403||((SupabaseApi.ApiError)ex).status==401)){api.clear();loginScreen();message(ex.getMessage());}
                else{panel.removeAllViews();add(panel,label("Couldn't verify your account",22,text,true));gap(panel,12);add(panel,label("Check your connection and try again.",14,secondary,false));gap(panel,14);add(panel,button("Retry",true,this::validateAndOpen));gap(panel,8);add(panel,button("Back to sign in",false,()->{api.clear();loginScreen();}));}
            });}});
    }
    private void closeMessenger(){if(messenger!=null){messenger.close();messenger=null;}}
    private void loginScreen(){
        closeMessenger();if(media!=null)media.clear();if(extras!=null)extras.clear();imageCache.clear();
        generation++;root.removeAllViews();ScrollView sv=new ScrollView(this);sv.setFillViewport(true);sv.setVerticalScrollBarEnabled(false);
        LinearLayout box=column();box.setPadding(dp(26),dp(48),dp(26),dp(24));box.setGravity(Gravity.CENTER_VERTICAL);sv.addView(box,new ScrollView.LayoutParams(-1,-2));root.addView(sv,new LinearLayout.LayoutParams(-1,-1));
        TextView mark=label("P",40,Color.WHITE,true);mark.setGravity(Gravity.CENTER);mark.setBackground(bg(accent,24,0));box.addView(mark,new LinearLayout.LayoutParams(dp(70),dp(70)));
        gap(box,23);add(box,label("Prangon",34,text,true));gap(box,6);add(box,label("Your people. Your place.",17,secondary,false));gap(box,30);
        add(box,label("Welcome back",23,text,true));gap(box,8);add(box,label("Sign in with your existing Prangon account.",14,secondary,false));gap(box,20);
        EditText email=input("Email address",false);email.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);add(box,email);gap(box,11);
        EditText pass=input("Password",true);add(box,pass);gap(box,16);
        TextView login=button("Sign in",true,()->{String e=email.getText().toString().trim(),p=pass.getText().toString();if(e.isEmpty()||p.isEmpty()){message("Enter your email and password.");return;}((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(pass.getWindowToken(),0);task(()->{api.login(e,p);return true;},v->validateAndOpen(),null);});
        add(box,login);gap(box,20);add(box,label("Native preview • use your existing account. Google sign-in and account recovery are not yet available inside this preview.",12,secondary,false));
        content=null;
    }
    private void showTab(String t){
        closeMessenger();tab=t;detailTitle=null;composeCircle=null;generation++;root.removeAllViews();
        header=row();header.setPadding(dp(18),dp(13),dp(15),dp(11));TextView mark=label("P",21,Color.WHITE,true);mark.setGravity(Gravity.CENTER);mark.setBackground(bg(accent,11,0));header.addView(mark,new LinearLayout.LayoutParams(dp(37),dp(37)));hgap(header,11);
        TextView title=label(t.equals("Home")?"Prangon":t,23,text,true);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView refresh=button("Refresh",false,()->showTab(tab));header.addView(refresh,new LinearLayout.LayoutParams(-2,dp(42)));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        body=new FrameLayout(this);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        nav=row();nav.setPadding(dp(10),dp(6),dp(10),dp(8));nav.setBackground(bg(card,0,border));
        for(String name:new String[]{"Home","Circles","Chats","Inbox","Profile"}){
            LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setMinimumHeight(dp(57));item.setPadding(dp(4),dp(5),dp(4),dp(3));
            boolean selected=name.equals(t);
            Glyph glyph=new Glyph(name,selected?accent:secondary);item.addView(glyph,new LinearLayout.LayoutParams(dp(24),dp(24)));gap(item,4);TextView l=label(name,10,selected?accent:secondary,true);l.setGravity(Gravity.CENTER);add(item,l);
            if(selected)item.setBackground(bg(accentSoft,17,0));item.setOnClickListener(v->showTab(name));item.setContentDescription(name);item.setClickable(true);item.setFocusable(true);
            nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        if("Chats".equals(t)){header.setVisibility(View.GONE);content=null;scroll=null;messenger=new NativeMessenger(this,api,()->showTab("Home"),()->{api.clear();loginScreen();message("Please sign in again.");});body.addView(messenger.view(),new FrameLayout.LayoutParams(-1,-1));messenger.start();return;}
        newScroll();
        switch(t){case "Home":home(null);break;case "Circles":circles();break;case "Create":compose(null);break;case "Inbox":inbox();break;default:profile(api.userId());}
    }
    private void newScroll(){
        body.removeAllViews();scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);scroll.setScrollbarFadingEnabled(true);scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        content=column();content.setPadding(dp(14),dp(8),dp(14),dp(20));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));body.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
    }
    private void detail(String title){generation++;detailTitle=title;header.removeAllViews();TextView back=button("‹ Back",false,()->showTab(tab));header.addView(back,new LinearLayout.LayoutParams(-2,dp(44)));hgap(header,12);header.addView(label(title,21,text,true),new LinearLayout.LayoutParams(0,-2,1));newScroll();}

    private void home(String cursor){
        if(cursor==null){loading();}
        task(()->api.feed(cursor),posts->{
            if(cursor==null){content.removeAllViews();try{add(content,media().entryRow());gap(content,11);}catch(RuntimeException|LinkageError unavailable){android.util.Log.w("PrangonStartup","Media entry unavailable: "+unavailable.getClass().getSimpleName());}LinearLayout composer=surface(content);add(composer,label("Share something new",17,text,true));gap(composer,10);LinearLayout actions=row();actions.addView(button("Create a post",true,()->{detail("Create post");compose(null);}),new LinearLayout.LayoutParams(0,dp(46),1));hgap(actions,8);actions.addView(button("Notes",false,()->extras().openNotes()),new LinearLayout.LayoutParams(0,dp(46),1));add(composer,actions);gap(content,2);add(content,label("Latest posts",18,text,true));gap(content,12);}
            if(posts.length()==0&&cursor==null)empty("You're all caught up","New public posts will appear here.");
            for(int i=0;i<posts.length();i++)postCard(posts.getJSONObject(i),true);
            if(posts.length()==20){String next=str(posts.getJSONObject(posts.length()-1),"created_at");TextView more=button("Load more",false,()->{View last=content.getChildAt(content.getChildCount()-1);content.removeView(last);home(next);});add(content,more);}
        },()->home(null));
    }
    private void postCard(JSONObject post,boolean interactive)throws Exception{
        LinearLayout c=surface(content);JSONObject author=post.optJSONObject("profiles");String authorId=str(post,"user_id");
        LinearLayout who=row();View av=avatarView(display(author),str(author,"avatar_url"));who.addView(av,new LinearLayout.LayoutParams(dp(42),dp(42)));hgap(who,10);
        LinearLayout names=column();add(names,label(display(author)+(author!=null&&author.optBoolean("is_verified")?"  ✓":""),15,text,true));gap(names,4);add(names,label(date(post),12,secondary,false));who.addView(names,new LinearLayout.LayoutParams(0,-2,1));add(c,who);
        if(authorId.matches("[a-fA-F0-9-]{36}"))who.setOnClickListener(v->{detail("Profile");profile(authorId);});
        String caption=str(post,"caption");if(!caption.isEmpty()){gap(c,13);TextView cap=label(caption,15,text,false);cap.setTextIsSelectable(true);add(c,cap);}
        String media=str(post,"media_url"),kind=str(post,"media_type");
        if("image".equals(kind)&&media.startsWith("https://")){gap(c,12);ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.CENTER_CROP);im.setAdjustViewBounds(false);im.setBackground(bg(soft,12,0));im.setClipToOutline(true);c.addView(im,new LinearLayout.LayoutParams(-1,dp(228)));image(im,media);}
        else if("video".equals(kind)){gap(c,10);add(c,label("Video • playback coming to native app",12,secondary,false));}
        if(interactive){gap(c,14);LinearLayout actions=row();TextView like=button("♡ "+post.optInt("likes_count",0),false,()->{});
            final int[] count={post.optInt("likes_count",0)};like.setOnClickListener(view->{
                like.setEnabled(false);final int g=generation;
                io.execute(()->{try{boolean liked=api.toggleLike(str(post,"id"));runOnUiThread(()->{if(g!=generation)return;count[0]=Math.max(0,count[0]+(liked?1:-1));like.setText((liked?"♥ ":"♡ ")+count[0]);like.setEnabled(true);});}
                catch(Exception e){runOnUiThread(()->{if(g==generation){like.setEnabled(true);failure(e,null);}});}});
            });actions.addView(like,new LinearLayout.LayoutParams(0,dp(44),1));hgap(actions,8);TextView comment=button("Comment "+post.optInt("comments_count",0),false,()->openComments(str(post,"id")));actions.addView(comment,new LinearLayout.LayoutParams(0,dp(44),1));add(c,actions);}
    }
    private TextView avatar(String name){String letter=name.isEmpty()?"P":name.substring(0,1).toUpperCase(Locale.US);TextView v=label(letter,19,accent,true);v.setGravity(Gravity.CENTER);v.setBackground(bg(accentSoft,100,0));return v;}
    private View avatarView(String name,String url){
        FrameLayout f=new FrameLayout(this);f.setBackground(bg(accentSoft,100,0));f.setClipToOutline(true);
        f.addView(avatar(name),new FrameLayout.LayoutParams(-1,-1));
        if(url!=null&&!url.isEmpty()){
            ImageView photo=new ImageView(this);photo.setScaleType(ImageView.ScaleType.CENTER_CROP);f.addView(photo,new FrameLayout.LayoutParams(-1,-1));image(photo,url);
        }return f;
    }
    private void image(ImageView target,String url){
        try{Uri u=Uri.parse(url);if(!"https".equals(u.getScheme())||!"tlknidtjixekowxmhacw.supabase.co".equals(u.getHost()))return;}catch(Exception ignored){return;}
        Bitmap existing=imageCache.get(url);if(existing!=null){target.setImageBitmap(existing);return;}
        imageIo.execute(()->{try{
            java.net.URLConnection c=new URL(url).openConnection();c.setConnectTimeout(7000);c.setReadTimeout(10000);ByteArrayOutputStream o=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(o.size()+n>8*1024*1024)return;o.write(b,0,n);}}
            byte[] data=o.toByteArray();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);int sample=1;while(Math.max(opts.outHeight,opts.outWidth)/sample>1250)sample*=2;opts.inJustDecodeBounds=false;opts.inSampleSize=sample;
            Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(bitmap!=null){imageCache.put(url,bitmap);runOnUiThread(()->{if(!isFinishing()&&target.isAttachedToWindow())target.setImageBitmap(bitmap);});}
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
    private void circles(){loading();task(()->{JSONArray groups=api.circles(),members=api.memberships();Set<String> ids=new HashSet<>();for(int i=0;i<members.length();i++)ids.add(str(members.getJSONObject(i),"group_id"));return new Object[]{groups,ids};},result->{content.removeAllViews();JSONArray groups=(JSONArray)result[0];Set<String> ids=(Set<String>)result[1];add(content,label("Your communities",21,text,true));gap(content,4);add(content,label("Browse circles and open their posts.",14,secondary,false));gap(content,14);for(int i=0;i<groups.length();i++){
        JSONObject g=groups.getJSONObject(i);LinearLayout c=surface(content);LinearLayout top=row();top.addView(avatar(str(g,"name")),new LinearLayout.LayoutParams(dp(45),dp(45)));hgap(top,12);LinearLayout n=column();add(n,label(str(g,"name"),16,text,true));gap(n,5);add(n,label((ids.contains(str(g,"id"))?"Member · ":"")+str(g,"privacy")+" · "+g.optInt("members_count",0)+" members",12,secondary,false));top.addView(n,new LinearLayout.LayoutParams(0,-2,1));add(c,top);String d=str(g,"description");if(!d.isEmpty()){gap(c,10);add(c,label(d,14,secondary,false));}gap(c,12);add(c,button("Open circle",false,()->openCircle(g,ids.contains(str(g,"id")))));
        }if(groups.length()==0)empty("No circles available","Check again later.");},()->circles());}
    private void openCircle(JSONObject g,boolean member){String cid=str(g,"id");detail(str(g,"name"));loading();task(()->api.circlePosts(cid),posts->{content.removeAllViews();LinearLayout hero=surface(content);add(hero,label(str(g,"name"),22,text,true));gap(hero,8);add(hero,label(str(g,"description"),14,secondary,false));gap(hero,12);
        if(member)add(hero,button("Write a circle post",true,()->{detail("New circle post");compose(cid);}));
        else if(!"private".equals(str(g,"privacy")))add(hero,button("Join circle",true,()->task(()->{api.joinCircle(cid);return true;},ok->openCircle(g,true),null)));
        for(int i=0;i<posts.length();i++)postCard(posts.getJSONObject(i),false);if(posts.length()==0)empty("No posts yet","New circle updates will appear here.");},()->openCircle(g,member));}
    private void compose(String circle){composeCircle=circle;content.removeAllViews();selectedPhoto=null;selectedMime=null;
        LinearLayout c=surface(content);add(c,label(circle==null?"Create a public post":"Create a circle post",21,text,true));gap(c,6);add(c,label("Text and photo posts are supported in the native preview.",13,secondary,false));gap(c,15);
        composeText=input("What's on your mind?",false);composeText.setSingleLine(false);composeText.setMinLines(5);composeText.setGravity(Gravity.TOP|Gravity.START);composeText.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);composeText.setHorizontallyScrolling(false);add(c,composeText);gap(c,12);
        photoPreview=new ImageView(this);photoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);photoPreview.setVisibility(View.GONE);c.addView(photoPreview,new LinearLayout.LayoutParams(-1,dp(190)));photoLabel=label("",12,secondary,false);add(c,photoLabel);gap(c,10);
        add(c,button("Choose photo",false,()->{Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");try{startActivityForResult(picker,PHOTO_REQUEST);}catch(ActivityNotFoundException ex){message("No photo picker available.");}}));gap(c,14);
        TextView publish=button("Publish",true,()->{});add(c,publish);
        publish.setOnClickListener(v->{
            if(publishing)return;
            String caption=composeText.getText().toString().trim();Uri photo=selectedPhoto;String mime=selectedMime;
            if(caption.isEmpty()&&photo==null){message("Write something or add a photo.");return;}
            if(caption.length()>5000){message("Caption exceeds 5,000 characters.");return;}
            publishing=true;publish.setEnabled(false);publish.setText("Publishing…");
            ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(composeText.getWindowToken(),0);
            final int g=generation;
            io.execute(()->{try{api.createPost(caption,photo==null?null:readPhoto(photo),mime,circle);runOnUiThread(()->{publishing=false;message("Post published");if(g==generation)showTab(circle==null?"Home":"Circles");});}
            catch(Exception e){runOnUiThread(()->{publishing=false;if(g==generation){publish.setEnabled(true);publish.setText("Publish");failure(e,null);}else message("Post could not be published.");});}});
        });
    }
    private byte[] readPhoto(Uri uri)throws Exception{try(InputStream in=getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException("Photo unavailable");byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>20*1024*1024)throw new IOException("Photo exceeds 20 MB");out.write(b,0,n);}return out.toByteArray();}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(media!=null&&media.handleActivityResult(request,result,data))return;if(request==PHOTO_REQUEST&&result==RESULT_OK&&data!=null&&data.getData()!=null&&photoPreview!=null){Uri photo=data.getData();String mime=getContentResolver().getType(photo);if(!Arrays.asList("image/jpeg","image/png","image/webp","image/gif").contains(mime)){message("Choose JPG, PNG, WebP or GIF.");return;}selectedPhoto=photo;selectedMime=mime;photoLabel.setText("Photo selected · ready to publish");photoPreview.setVisibility(View.VISIBLE);imageIo.execute(()->{try{byte[] b=readPhoto(photo);BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/800);o.inJustDecodeBounds=false;Bitmap bm=BitmapFactory.decodeByteArray(b,0,b.length,o);runOnUiThread(()->{if(photo.equals(selectedPhoto)&&photoPreview!=null)photoPreview.setImageBitmap(bm);});}catch(Exception ex){runOnUiThread(()->message("Couldn't preview photo"));}});}}
    private void inbox(){loading();task(()->api.notifications(),rows->{content.removeAllViews();LinearLayout head=row();head.addView(label("Notifications",20,text,true),new LinearLayout.LayoutParams(0,-2,1));head.addView(button("Mark all read",false,()->task(()->{api.markAllRead();return true;},ok->inbox(),null)),new LinearLayout.LayoutParams(-2,-2));add(content,head);gap(content,12);
        for(int i=0;i<rows.length();i++){JSONObject n=rows.getJSONObject(i);LinearLayout c=surface(content);add(c,label(str(n,"title"),15,text,true));gap(c,5);JSONObject actor=n.optJSONObject("from_user");add(c,label((actor!=null?display(actor)+" · ":"")+str(n,"message"),14,secondary,false));gap(c,6);add(c,label((n.optBoolean("is_read")?"":"New · ")+date(n),11,n.optBoolean("is_read")?secondary:accent,true));c.setOnClickListener(v->{task(()->{api.markRead(str(n,"id"));return true;},ok->openAlert(n),null);});}if(rows.length()==0)empty("You're all caught up","New activity will appear here.");},()->inbox());}
    private void openAlert(JSONObject notification){String url=str(notification,"action_url");try{Uri u=Uri.parse(url);if(u.getScheme()!=null||u.getAuthority()!=null)throw new Exception();List<String> path=u.getPathSegments();if(path.size()==2&&path.get(0).equals("post")){String id=SupabaseApi.uuid(path.get(1));detail("Post");loading();task(()->api.postDetail(id),p->{content.removeAllViews();postCard(p,true);},null);return;}if(path.size()==2&&path.get(0).equals("profile")){String id=SupabaseApi.uuid(path.get(1));detail("Profile");profile(id);return;}if(path.size()==1&&path.get(0).equals("messages")){String friend=u.getQueryParameter("friend");if(u.getQueryParameter("call")!=null){message("Native voice and video calls are not supported yet.");return;}showTab("Chats");if(friend!=null)messenger.openFriend(SupabaseApi.uuid(friend));return;}if(path.size()==1&&path.get(0).equals("circles")){String id=u.getQueryParameter("circle");if(id!=null){task(()->api.circleDetail(id),g->openCircle(g,false),null);return;}showTab("Circles");return;}}catch(Exception ignored){}
        new AlertDialog.Builder(this).setTitle(str(notification,"title")).setMessage(str(notification,"message")+"\n\nThis alert has been marked read. Its detailed screen is not part of the native preview yet.").setPositiveButton("OK",null).show();}
    private void profile(String id){loading();task(()->new Object[]{api.profile(id),api.profilePosts(id)},data->{content.removeAllViews();JSONObject p=(JSONObject)data[0];JSONArray posts=(JSONArray)data[1];LinearLayout hero=surface(content);LinearLayout who=row();View a=avatarView(display(p),str(p,"avatar_url"));who.addView(a,new LinearLayout.LayoutParams(dp(72),dp(72)));hgap(who,14);LinearLayout name=column();add(name,label(display(p),22,text,true));gap(name,6);add(name,label("@"+str(p,"username"),14,secondary,false));who.addView(name,new LinearLayout.LayoutParams(0,-2,1));add(hero,who);gap(hero,12);if(!str(p,"bio").isEmpty())add(hero,label(str(p,"bio"),14,text,false));gap(hero,13);add(hero,label(p.optInt("followers_count",0)+" followers   ·   "+p.optInt("following_count",0)+" following",13,secondary,true));
        if(id.equals(api.userId())){gap(hero,14);add(hero,button("Edit profile",false,()->editProfile(p)));gap(hero,8);add(hero,button("Close Friends",false,()->extras().openCloseFriends()));gap(hero,8);add(hero,button("My notes",false,()->extras().openNotes()));gap(hero,8);add(hero,button("Sign out",false,()->new AlertDialog.Builder(this).setTitle("Sign out?").setNegativeButton("Cancel",null).setPositiveButton("Sign out",(d,w)->{task(()->{api.logout();return true;},ok->{imageCache.clear();loginScreen();},null);}).show()));}
        gap(hero,12);add(hero,label("Native preview • 1.2.1\nVoice/video calls, chat attachments, private media, account themes and closed-app push are not yet supported here.",12,secondary,false));add(content,label("Public posts",18,text,true));gap(content,10);for(int i=0;i<posts.length();i++)postCard(posts.getJSONObject(i),true);if(posts.length()==0)empty("No public posts","Posts appear here once shared.");},()->profile(id));}
    private void editProfile(JSONObject p){LinearLayout fields=column();fields.setPadding(dp(20),dp(8),dp(20),dp(10));EditText name=input("Display name",false);name.setText(str(p,"display_name"));add(fields,name);gap(fields,10);EditText bio=input("Bio",false);bio.setText(str(p,"bio"));bio.setSingleLine(false);bio.setMinLines(3);add(fields,bio);AlertDialog d=new AlertDialog.Builder(this).setTitle("Edit profile").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String n=name.getText().toString().trim(),b=bio.getText().toString();if(n.isEmpty()||n.length()>60||b.length()>500){message("Enter a name and shorter bio.");return;}task(()->{api.patch("profiles",SupabaseApi.json("display_name",n,"bio",b),"id","eq."+SupabaseApi.uuid(api.userId()));return true;},ok->{d.dismiss();profile(api.userId());},null);});}
    @Override protected void onResume(){
        super.onResume();
        if(messenger!=null)messenger.resume();
        if(opened&&api!=null&&api.signedIn()&&body!=null&&body.isAttachedToWindow()){
            final int g=generation;
            io.execute(()->{try{api.validateActiveAccount();}catch(SupabaseApi.ApiError ex){if(ex.status==401||ex.status==403)runOnUiThread(()->{if(g==generation&&!isFinishing()){api.clear();loginScreen();message(ex.getMessage());}});}catch(Exception ignored){}});
        }
    }
    @Override protected void onPause(){if(messenger!=null)messenger.pause();if(media!=null)media.pause();super.onPause();}
    @Override public void onBackPressed(){if(!opened){super.onBackPressed();return;}if(messenger!=null&&messenger.back())return;if(detailTitle!=null)showTab(tab);else if(!"Home".equals(tab)&&api.signedIn())showTab("Home");else super.onBackPressed();}
    @Override protected void onDestroy(){closeMessenger();if(media!=null)media.close();if(extras!=null)extras.clear();io.shutdownNow();imageIo.shutdownNow();imageCache.clear();super.onDestroy();}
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
