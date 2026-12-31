package app.prangon.android;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Native profile, people, saved posts and account settings. Host owns
 * navigation to the shared native post/chat screens and session lifecycle. */
final class NativeProfileHub {
    interface Host {void openPost(String id);void openMessage(String id);void logout();default void openNotificationSettings(){}default View adminEntry(){return null;}default void openGlobalSearch(){}}
    static final int PHOTO_REQUEST=93;
    private final Activity activity;
    private final SupabaseApi api;
    private final NativeProfileApi data;
    private final ExecutorService io;
    private final ExecutorService images=Executors.newFixedThreadPool(2);
    private final Host host;
    private final boolean dark;
    private final NativeDesign design;
    private final int bg,card,text,muted,line,soft,accent=NativeDesign.ACCENT;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Dialog dialog;
    private LinearLayout body, embedded;
    private String embeddedId;
    private final android.util.LruCache<String,Bitmap> photoCache=new android.util.LruCache<String,Bitmap>(6*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}};
    private final ArrayList<AlertDialog> transientDialogs=new ArrayList<>();
    private ScrollView scroll;
    private int generation;
    private boolean closed,pickerCover;
    private String pickerUser;
    private Runnable searchWork;
    private interface Work<T>{T work()throws Exception;}
    private interface Done<T>{void done(T result)throws Exception;}

    NativeProfileHub(Activity a,SupabaseApi api,ExecutorService io,Host host){
        this.activity=a;this.api=api;this.io=io;this.host=host;this.data=new NativeProfileApi(api);this.design=new NativeDesign(a);
        dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=design.bg;card=design.card;text=design.ink;muted=design.muted;line=design.line;soft=design.soft;
    }
    private int dp(float d){return Math.round(d*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void add(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void gap(LinearLayout p,int d){View v=new View(activity);p.addView(v,new LinearLayout.LayoutParams(-1,dp(d)));}
    private void hgap(LinearLayout p,int d){View v=new View(activity);p.addView(v,new LinearLayout.LayoutParams(dp(d),1));}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(NativeDesign.font(activity,bold));t.setIncludeFontPadding(false);return t;}
    private GradientDrawable shape(int fill,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private void ripple(View v,int color,int radius,int stroke){v.setBackground(new RippleDrawable(ColorStateList.valueOf(dark?0x25ffffff:0x16000000),shape(color,radius,stroke),null));}
    private TextView button(String title,boolean primary,Runnable fn){TextView t=label(title,14,primary?Color.WHITE:text,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(13),dp(10),dp(13),dp(10));t.setMinHeight(dp(46));ripple(t,primary?accent:soft,22,primary?0:line);t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->fn.run());return t;}
    private TextView section(String s){TextView t=label(s,16,text,true);t.setPadding(dp(3),dp(14),dp(3),dp(10));return t;}
    private LinearLayout surface(LinearLayout p){LinearLayout s=col();s.setPadding(dp(14),dp(14),dp(14),dp(14));s.setBackground(shape(card,19,line));add(p,s);gap(p,10);return s;}
    private void separator(LinearLayout p){View s=new View(activity);s.setBackgroundColor(line);p.addView(s,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void toast(String s){Toast.makeText(activity,s==null?"Couldn't complete that action.":s,Toast.LENGTH_LONG).show();}
    private String value(JSONObject p,String k){return NativeProfileApi.string(p,k);}
    private String name(JSONObject p){String n=NativeProfileApi.name(p);return n.isEmpty()?"Prangon member":n;}
    private String date(JSONObject j){String raw=value(j,"created_at");return raw.length()>=10?raw.substring(0,10):raw;}
    private void empty(String title,String description){LinearLayout s=surface(body);add(s,label(title,17,text,true));gap(s,6);add(s,label(description,14,muted,false));}
    private void busy(){if(body==null)return;body.removeAllViews();ProgressBar p=new ProgressBar(activity);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(34),dp(34));lp.gravity=Gravity.CENTER_HORIZONTAL;lp.topMargin=dp(38);body.addView(p,lp);gap(body,12);TextView l=label("Loading…",14,muted,false);l.setGravity(Gravity.CENTER);add(body,l);}
    private boolean alive(int g,String user){return !closed&&!activity.isFinishing()&&g==generation&&api.signedIn()&&user.equals(api.userId())&&body!=null;}
    private <T> void run(Work<T> work,Done<T> done,Runnable onError){
        int g=generation;String user=api.userId();
        io.execute(()->{try{if(!user.equals(api.userId()))return;T result=work.work();activity.runOnUiThread(()->{if(alive(g,user))try{done.done(result);}catch(Exception e){toast(e.getMessage());}});}
            catch(Exception e){activity.runOnUiThread(()->{if(alive(g,user)){toast(e.getMessage());if(onError!=null)onError.run();}});}});
    }
    private void cancelSearch(){if(searchWork!=null)handler.removeCallbacks(searchWork);searchWork=null;}
    private void retry(Runnable r){if(body==null)return;body.removeAllViews();empty("Couldn't load this screen","Check your connection and try again.");add(body,button("Retry",false,r));}
    private void dismissDialog(){Dialog old=dialog;dialog=null;if(old!=null)old.dismiss();}
    void detachEmbedded(){if(embedded!=null){generation++;cancelSearch();embedded=null;embeddedId=null;if(dialog==null)body=null;}}
    void clear(){generation++;cancelSearch();pickerUser=null;dismissDialog();for(AlertDialog a:new ArrayList<>(transientDialogs))a.dismiss();transientDialogs.clear();photoCache.evictAll();body=null;embedded=null;embeddedId=null;scroll=null;}
    void close(){closed=true;clear();images.shutdownNow();}
    private void screen(String title,Runnable back){
        if(closed||activity.isFinishing()||!api.signedIn())return;
        generation++;cancelSearch();dismissDialog();
        Dialog next=new Dialog(activity,android.R.style.Theme_Material_NoActionBar);dialog=next;
        LinearLayout root=col();root.setBackground(design.page());
        LinearLayout toolbar=row();toolbar.setPadding(dp(13),dp(8),dp(13),dp(9));
        TextView backButton=button("‹",false,()->{if(back!=null)back.run();else closeScreen();});backButton.setContentDescription("Back");toolbar.addView(backButton,new LinearLayout.LayoutParams(dp(48),dp(46)));hgap(toolbar,12);
        TextView heading=label(title,27,text,true);toolbar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));add(root,toolbar);
        scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);body=col();body.setPadding(dp(14),dp(8),dp(14),dp(24));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        next.setContentView(root);next.setOnCancelListener(v->{if(dialog==next){closeScreen();}});
        next.setOnDismissListener(v->{if(dialog==next){dialog=null;generation++;cancelSearch();body=null;scroll=null;}});
        next.show();Window window=next.getWindow();if(window!=null){window.setLayout(-1,-1);window.setStatusBarColor(bg);window.setNavigationBarColor(bg);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if(Build.VERSION.SDK_INT>=30){window.setDecorFitsSystemWindows(false);WindowInsetsController c=window.getInsetsController();if(c!=null)c.setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();
            }else if(!dark)window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        }
    }
    private void closeScreen(){generation++;cancelSearch();dismissDialog();scroll=null;if(embedded!=null&&embedded.isAttachedToWindow()){body=embedded;loadProfile(embeddedId==null?api.userId():embeddedId,true);}else body=null;}
    void mountProfile(LinearLayout hostContent,String id){if(closed)return;generation++;cancelSearch();dismissDialog();embedded=hostContent;embeddedId=id;body=hostContent;scroll=null;loadProfile(id,true);}
    void showProfile(String id){screen("Profile",null);loadProfile(id,false);}
    private void loadProfile(String id,boolean inHost){
        busy();run(()->{JSONObject profile=data.profile(id);JSONArray posts=data.posts(id);return new Object[]{profile,posts,id.equals(api.userId())?"":data.followState(id)};},result->renderProfile((JSONObject)result[0],(JSONArray)result[1],(String)result[2],inHost),()->retry(()->loadProfile(id,inHost)));
    }

    private void renderProfile(JSONObject p,JSONArray posts,String following,boolean inHost)throws Exception{
        body.removeAllViews();String person=value(p,"id");boolean mine=person.equals(api.userId()),verified=p.optBoolean("is_verified");
        int theme=NativeProfileThemes.index(value(p,"profile_theme"),verified),themeAccent=NativeProfileThemes.accent(theme,dark);
        // Match ProfileHeader: wide cover, centered overlapping portrait,
        // followers/following flanking the portrait, centered profile copy.
        FrameLayout panel=new FrameLayout(activity);panel.setBackground(shape(card,25,line));panel.setClipToOutline(true);panel.setElevation(dp(2));add(body,panel);gap(body,18);
        LinearLayout main=col();panel.addView(main,new FrameLayout.LayoutParams(-1,-2));
        FrameLayout banner=new FrameLayout(activity);banner.setBackground(NativeProfileThemes.cover(theme,dark));main.addView(banner,new LinearLayout.LayoutParams(-1,dp(180)));String cover=value(p,"cover_photo_url");
        if(!cover.isEmpty()&&(!cover.toLowerCase(Locale.ROOT).contains(".gif")||theme==1)){ImageView iv=new ImageView(activity);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);banner.addView(iv,new FrameLayout.LayoutParams(-1,-1));loadImage(iv,cover,1400,theme==1);}
        if(mine){LinearLayout editCover=row();editCover.setGravity(Gravity.CENTER);editCover.setPadding(dp(11),0,dp(11),0);editCover.setBackground(shape(dark?0xc8333337:0xe8ffffff,99,line));editCover.addView(design.icon("Camera",text),new LinearLayout.LayoutParams(dp(15),dp(15)));hgap(editCover,5);editCover.addView(label("Edit",12,text,true));FrameLayout.LayoutParams b=new FrameLayout.LayoutParams(-2,dp(34),Gravity.END|Gravity.BOTTOM);b.rightMargin=dp(12);b.bottomMargin=dp(10);banner.addView(editCover,b);editCover.setOnClickListener(v->pick(true));editCover.setContentDescription("Edit cover photo");}
        LinearLayout stats=row();stats.setPadding(dp(12),dp(6),dp(12),0);stat(stats,String.valueOf(p.optInt("followers_count")),"Followers",()->showRelationships(person,true));View space=new View(activity);stats.addView(space,new LinearLayout.LayoutParams(dp(119),dp(58)));stat(stats,String.valueOf(p.optInt("following_count")),"Following",()->showRelationships(person,false));add(main,stats);
        FrameLayout portrait=new FrameLayout(activity);portrait.setBackground(shape(themeAccent,99,0));portrait.setPadding(dp(2),dp(2),dp(2),dp(2));FrameLayout portraitInside=new FrameLayout(activity);portraitInside.setBackground(shape(card,99,0));portraitInside.setPadding(dp(4),dp(4),dp(4),dp(4));portrait.addView(portraitInside,new FrameLayout.LayoutParams(-1,-1));portraitInside.addView(avatar(p,98,soft),new FrameLayout.LayoutParams(-1,-1));FrameLayout.LayoutParams portraitLp=new FrameLayout.LayoutParams(dp(112),dp(112),Gravity.TOP|Gravity.CENTER_HORIZONTAL);portraitLp.topMargin=dp(128);panel.addView(portrait,portraitLp);if(mine){portrait.setOnClickListener(v->pick(false));portrait.setContentDescription("Change profile photo");}
        LinearLayout copy=col();copy.setGravity(Gravity.CENTER_HORIZONTAL);copy.setPadding(dp(17),dp(5),dp(17),dp(16));TextView n=label(name(p)+(verified?"  ✓":""),21,theme==0?text:themeAccent,true);n.setGravity(Gravity.CENTER);add(copy,n);gap(copy,7);TextView handle=label("@"+value(p,"username"),14,muted,false);handle.setGravity(Gravity.CENTER);add(copy,handle);
        gap(copy,8);TextView tag=label(NativeProfileThemes.LABELS[theme],12,themeAccent,true);tag.setGravity(Gravity.CENTER);tag.setPadding(dp(12),dp(5),dp(12),dp(5));tag.setBackground(shape(soft,90,line));copy.addView(tag,new LinearLayout.LayoutParams(-2,-2));
        if(!value(p,"bio").isEmpty()){gap(copy,12);TextView bio=label(value(p,"bio"),14,text,false);bio.setGravity(Gravity.CENTER);add(copy,bio);}
        if(!value(p,"country").isEmpty()){gap(copy,9);TextView country=label(value(p,"country").toUpperCase(Locale.ROOT),11,muted,false);country.setLetterSpacing(.11f);country.setGravity(Gravity.CENTER);add(copy,country);}
        if("private".equals(value(p,"account_type"))){gap(copy,7);TextView privacy=label("Private account",12,muted,true);privacy.setGravity(Gravity.CENTER);add(copy,privacy);}
        gap(copy,13);TextView count=label((posts.length()>=60?"60+":String.valueOf(posts.length()))+" Posts",13,text,true);count.setGravity(Gravity.CENTER);add(copy,count);gap(copy,14);
        LinearLayout controls=row();controls.setGravity(Gravity.CENTER);if(mine){controls.addView(profileIconButton("Pen","Edit",()->editProfile(p)),new LinearLayout.LayoutParams(-2,dp(38)));hgap(controls,8);controls.addView(profileIconButton("Profile","",()->showAbout(p)),new LinearLayout.LayoutParams(dp(38),dp(38)));hgap(controls,8);controls.addView(profileIconButton("Bookmark","",this::showSaved),new LinearLayout.LayoutParams(dp(38),dp(38)));hgap(controls,8);controls.addView(profileIconButton("Share","",()->shareProfile(person)),new LinearLayout.LayoutParams(dp(38),dp(38)));}
        else{boolean enable="Follow".equals(following);controls.addView(button(following,enable,()->run(()->{data.follow(person,enable);return true;},ok->loadProfile(person,inHost),null)),new LinearLayout.LayoutParams(0,dp(42),1));hgap(controls,7);controls.addView(button("Message",false,()->{clear();host.openMessage(person);}),new LinearLayout.LayoutParams(0,dp(42),1));hgap(controls,7);controls.addView(profileIconButton("More","",()->report(null,person)),new LinearLayout.LayoutParams(dp(42),dp(42)));}
        add(copy,controls);add(main,copy);
        JSONObject links=p.optJSONObject("social_links");if(links!=null&&links.length()>0){LinearLayout linkRow=row();linkRow.setGravity(Gravity.CENTER);for(int i=0;i<NativeProfileApi.SOCIAL_IDS.length;i++){String raw=value(links,NativeProfileApi.SOCIAL_IDS[i]),url=NativeProfileApi.socialUrl(NativeProfileApi.SOCIAL_IDS[i],raw);if(!url.isEmpty()){TextView l=button(NativeProfileApi.SOCIAL_LABELS[i],false,()->openExternal(url));linkRow.addView(l,new LinearLayout.LayoutParams(-2,dp(38)));hgap(linkRow,5);}}HorizontalScrollView rail=new HorizontalScrollView(activity);rail.setHorizontalScrollBarEnabled(false);rail.addView(linkRow);add(copy,rail);}
        // Web profile content rail and equal-width media tiles (not oversized
        // management cards). Actual post links retain the host's authorized viewer.
        LinearLayout tabRow=row();String[] groups={"All","Media","Reels"};LinearLayout gallery=col();LinearLayout[] tabItems=new LinearLayout[3];final String[] selected={"All"};final boolean[] grid={true};
        Runnable redraw=()->renderProfileContent(gallery,posts,selected[0],grid[0]);
        for(int i=0;i<groups.length;i++){String filter=groups[i];LinearLayout item=col();TextView l=label(filter+("All".equals(filter)&&posts.length()>0?"  "+posts.length():""),14,"All".equals(filter)?text:muted,false);l.setGravity(Gravity.CENTER);item.addView(l,new LinearLayout.LayoutParams(-1,dp(40)));View underline=new View(activity);underline.setBackgroundColor("All".equals(filter)?accent:Color.TRANSPARENT);item.addView(underline,new LinearLayout.LayoutParams(-1,dp(2)));tabItems[i]=item;item.setOnClickListener(v->{selected[0]=filter;for(LinearLayout tab:tabItems)if(tab!=null){((TextView)tab.getChildAt(0)).setTextColor(tab==item?text:muted);tab.getChildAt(1).setBackgroundColor(tab==item?accent:Color.TRANSPARENT);}redraw.run();});tabRow.addView(item,new LinearLayout.LayoutParams(0,-2,1));}
        tabRow.addView(profileIconButton("Bookmark","",this::showSaved),new LinearLayout.LayoutParams(dp(40),dp(42)));tabRow.addView(profileIconButton("Menu","",()->{grid[0]=!grid[0];redraw.run();}),new LinearLayout.LayoutParams(dp(40),dp(42)));add(body,tabRow);add(body,gallery);redraw.run();
    }
    private View profileIconButton(String glyph,String title,Runnable click){LinearLayout r=row();r.setGravity(Gravity.CENTER);r.setPadding(dp(7),0,dp(7),0);ripple(r,card,99,line);r.addView(design.icon(glyph,text),new LinearLayout.LayoutParams(dp(17),dp(17)));if(!title.isEmpty()){hgap(r,5);r.addView(label(title,12,text,false));}r.setContentDescription(title.isEmpty()?glyph:title);r.setClickable(true);r.setOnClickListener(v->click.run());return r;}
    private void showAbout(JSONObject p){LinearLayout details=col();details.setPadding(dp(20),dp(12),dp(20),dp(14));for(String[] item:new String[][]{{"Name",name(p)},{"Username","@"+value(p,"username")},{"Bio",value(p,"bio")},{"Country",value(p,"country")},{"Joined",value(p,"created_at").length()>=10?value(p,"created_at").substring(0,10):""}}){if(item[1].isEmpty())continue;add(details,label(item[0],12,muted,true));gap(details,5);add(details,label(item[1],15,text,false));gap(details,13);}new AlertDialog.Builder(activity).setTitle("About profile").setView(details).setPositiveButton("Done",null).show();}
    private void shareProfile(String id){try{Intent intent=new Intent(Intent.ACTION_SEND);intent.setType("text/plain");intent.putExtra(Intent.EXTRA_TEXT,"https://prangon.lovable.app/profile/"+SupabaseApi.uuid(id));activity.startActivity(Intent.createChooser(intent,"Share profile"));}catch(Exception e){toast("Couldn't share profile.");}}
    private void renderProfileContent(LinearLayout into,JSONArray posts,String filter,boolean grid){into.removeAllViews();ArrayList<JSONObject> visible=new ArrayList<>();for(int i=0;i<posts.length();i++){JSONObject post=posts.optJSONObject(i);if(post==null)continue;String type=NativeProfileApi.postType(post);if("All".equals(filter)||"Media".equals(filter)&&!"Text".equals(type)||"Reels".equals(filter)&&"Reels".equals(type))visible.add(post);}
        if(visible.isEmpty()){TextView empty=label("No content yet",14,muted,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(25),0,dp(25));add(into,empty);return;}
        if(!grid){for(JSONObject post:visible)postRow(into,post,null);return;}
        int tile=Math.max(dp(90),(activity.getResources().getDisplayMetrics().widthPixels-dp(28))/3);LinearLayout row=null;for(int i=0;i<visible.size();i++){JSONObject post=visible.get(i);if(i%3==0){row=row();add(into,row);gap(into,3);}FrameLayout item=new FrameLayout(activity);item.setBackground(design.coralGradient(0));item.setClipToOutline(true);String image=value(post,"media_url"),type=NativeProfileApi.postType(post),caption=value(post,"caption");boolean privateMedia="close_friends".equals(value(post,"visibility"));if("Photos".equals(type)&&!image.isEmpty()&&!privateMedia){ImageView iv=new ImageView(activity);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);item.addView(iv,new FrameLayout.LayoutParams(-1,-1));loadImage(iv,image,400,false);}else{TextView label=label(privateMedia?"★ Close Friends":caption.isEmpty()?type:caption,12,Color.WHITE,true);label.setMaxLines(4);label.setEllipsize(TextUtils.TruncateAt.END);label.setPadding(dp(10),dp(10),dp(10),dp(10));label.setGravity(Gravity.CENTER_VERTICAL);item.addView(label,new FrameLayout.LayoutParams(-1,-1));}if("Reels".equals(type)||"Videos".equals(type)){View glyph=design.icon("Reels",Color.WHITE);FrameLayout.LayoutParams g=new FrameLayout.LayoutParams(dp(20),dp(20),Gravity.END|Gravity.TOP);g.topMargin=dp(6);g.rightMargin=dp(6);item.addView(glyph,g);}String id=value(post,"id");item.setContentDescription("Open post");item.setOnClickListener(v->{clear();host.openPost(id);});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,tile,1);if(i%3!=2)lp.rightMargin=dp(3);row.addView(item,lp);if(i==visible.size()-1&&i%3!=2)for(int remaining=i%3+1;remaining<3;remaining++)row.addView(new View(activity),new LinearLayout.LayoutParams(0,tile,1));}
    }
    private void stat(LinearLayout p,String count,String title,Runnable click){LinearLayout tile=col();tile.setGravity(Gravity.CENTER);TextView number=label(count,19,text,true);number.setGravity(Gravity.CENTER);add(tile,number);gap(tile,4);TextView caption=label(title,12,muted,false);caption.setGravity(Gravity.CENTER);add(tile,caption);tile.setPadding(dp(4),dp(8),dp(4),dp(8));tile.setMinimumHeight(dp(49));if(!"Posts".equals(title)){ripple(tile,card,12,0);tile.setClickable(true);tile.setFocusable(true);tile.setOnClickListener(v->click.run());}p.addView(tile,new LinearLayout.LayoutParams(0,-2,1));}
    private void menu(LinearLayout p,String title,String subtitle,Runnable fn){LinearLayout r=row();r.setPadding(dp(3),dp(12),dp(3),dp(12));LinearLayout words=col();add(words,label(title,15,text,true));if(!subtitle.isEmpty()){gap(words,4);add(words,label(subtitle,12,muted,false));}r.addView(words,new LinearLayout.LayoutParams(0,-2,1));hgap(r,10);r.addView(label("›",25,muted,false));ripple(r,card,10,0);r.setMinimumHeight(dp(52));r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->fn.run());add(p,r);}
    private View avatar(JSONObject p,int size,int ring){FrameLayout outer=new FrameLayout(activity);outer.setBackground(shape(ring,size,0));outer.setPadding(dp(3),dp(3),dp(3),dp(3));FrameLayout inside=new FrameLayout(activity);inside.setBackground(shape(soft,size,0));inside.setClipToOutline(true);outer.addView(inside,new FrameLayout.LayoutParams(-1,-1));String n=name(p);if(size>=76){inside.addView(design.icon("Profile",text),new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER));}else{TextView initial=label(n.substring(0,Math.min(1,n.length())).toUpperCase(Locale.ROOT),Math.max(16,size/3),muted,true);initial.setGravity(Gravity.CENTER);inside.addView(initial,new FrameLayout.LayoutParams(-1,-1));}String url=value(p,"avatar_url");if(!url.isEmpty()){ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);inside.addView(image,new FrameLayout.LayoutParams(-1,-1));loadImage(image,url,400,false);}return outer;}
    private void renderPostRows(LinearLayout into,JSONArray posts,String filter){into.removeAllViews();int visible=0;for(int i=0;i<posts.length();i++){JSONObject p=posts.optJSONObject(i);if(p==null||(!"All".equals(filter)&&!filter.equals(NativeProfileApi.postType(p))))continue;postRow(into,p,null);visible++;}if(visible==0){LinearLayout s=surface(into);add(s,label("No "+("All".equals(filter)?"posts":filter.toLowerCase(Locale.ROOT))+" to show.",14,muted,false));}}
    private void postRow(LinearLayout into,JSONObject post,String savedId){
        LinearLayout s=surface(into);LinearLayout r=row();LinearLayout words=col();String type=NativeProfileApi.postType(post);String privacy="close_friends".equals(value(post,"visibility"))?" · Close Friends":"";
        add(words,label(type+privacy+"  ·  "+date(post),12,muted,true));gap(words,7);
        TextView caption=label(NativeProfileApi.preview(post),15,text,false);caption.setMaxLines(3);caption.setEllipsize(TextUtils.TruncateAt.END);add(words,caption);
        JSONObject author=post.optJSONObject("profiles");if(author!=null){gap(words,5);add(words,label("@"+value(author,"username"),12,muted,false));}
        r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        String url=value(post,"media_url");if("Photos".equals(type)&&privacy.isEmpty()&&!url.isEmpty()){hgap(r,10);ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(shape(soft,12,0));image.setClipToOutline(true);r.addView(image,new LinearLayout.LayoutParams(dp(68),dp(68)));loadImage(image,url,400,false);}
        add(s,r);gap(s,7);LinearLayout controls=row();controls.addView(button("Open",false,()->{String pid=value(post,"id");if(!pid.isEmpty()){clear();host.openPost(pid);}}),new LinearLayout.LayoutParams(0,-2,1));
        if(savedId!=null){hgap(controls,7);controls.addView(button("Remove saved",false,()->new AlertDialog.Builder(activity).setMessage("Remove this post from your saved list?").setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->run(()->{data.removeSaved(savedId);return true;},ok->showSaved(),null)).show()),new LinearLayout.LayoutParams(0,-2,1));}add(s,controls);
    }

    private EditText field(String hint,String value,int limit,boolean multi){EditText e=new EditText(activity);e.setHint(hint);e.setText(value);e.setTextSize(15);e.setTextColor(text);e.setHintTextColor(muted);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});e.setSingleLine(!multi);if(multi){e.setMinLines(3);e.setGravity(Gravity.TOP);}e.setPadding(dp(13),dp(11),dp(13),dp(11));e.setMinimumHeight(dp(48));e.setBackground(shape(soft,12,0));return e;}
    private void editProfile(JSONObject p){
        screen("Edit profile",()->showProfile(api.userId()));LinearLayout form=surface(body);
        EditText display=field("Display name",value(p,"display_name"),60,false),username=field("Username",value(p,"username"),30,false),bio=field("Bio",value(p,"bio"),500,true),country=field("Country",value(p,"country"),80,false);
        String[] names={"Display name","Username","Bio","Country"};EditText[] fields={display,username,bio,country};for(int i=0;i<fields.length;i++){add(form,label(names[i],12,muted,true));gap(form,7);add(form,fields[i]);gap(form,13);}
        add(form,label("Profile appearance",15,text,true));gap(form,8);boolean verified=p.optBoolean("is_verified");int num=verified?8:6;String[] labels=Arrays.copyOf(NativeProfileThemes.LABELS,num);Spinner theme=new Spinner(activity);ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,labels);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);theme.setAdapter(adapter);theme.setSelection(NativeProfileThemes.index(value(p,"profile_theme"),verified));theme.setMinimumHeight(dp(48));add(form,theme);gap(form,8);View preview=new View(activity);form.addView(preview,new LinearLayout.LayoutParams(-1,dp(94)));
        theme.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> parent,View v,int position,long id){preview.setBackground(NativeProfileThemes.cover(position,dark));}public void onNothingSelected(AdapterView<?> p){}});
        gap(form,14);add(form,button("Save changes",true,()->{String n=display.getText().toString(),u=username.getText().toString(),b=bio.getText().toString(),c=country.getText().toString(),themeId=NativeProfileThemes.IDS[theme.getSelectedItemPosition()];run(()->data.updateProfile(SupabaseApi.json("display_name",n,"username",u,"bio",b,"country",c,"profile_theme",themeId)),ok->{toast("Profile updated");showProfile(api.userId());},null);}));
        gap(form,7);add(form,button("Remove cover photo",false,()->new AlertDialog.Builder(activity).setMessage("Remove your cover photo?").setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->run(()->data.updateProfile(SupabaseApi.json("cover_photo_url",null)),ok->showProfile(api.userId()),null)).show()));
    }
    private void editLinks(JSONObject p){
        screen("Social links",()->showProfile(api.userId()));LinearLayout form=surface(body);JSONObject links=p.optJSONObject("social_links");EditText[] inputs=new EditText[NativeProfileApi.SOCIAL_IDS.length];
        add(form,label("Add a username or full web link. Leave a field empty to remove it.",13,muted,false));gap(form,14);
        for(int i=0;i<inputs.length;i++){add(form,label(NativeProfileApi.SOCIAL_LABELS[i],13,text,true));gap(form,6);inputs[i]=field("Username or link",value(links,NativeProfileApi.SOCIAL_IDS[i]),250,false);add(form,inputs[i]);gap(form,12);}
        add(form,button("Save links",true,()->{try{JSONObject values=new JSONObject();for(int i=0;i<inputs.length;i++){String raw=inputs[i].getText().toString().trim();if(!raw.isEmpty()){if(NativeProfileApi.socialUrl(NativeProfileApi.SOCIAL_IDS[i],raw).isEmpty()){toast("Check the "+NativeProfileApi.SOCIAL_LABELS[i]+" link.");return;}values.put(NativeProfileApi.SOCIAL_IDS[i],raw);}}run(()->data.updateProfile(SupabaseApi.json("social_links",values)),ok->{toast("Links updated");showProfile(api.userId());},null);}catch(JSONException e){toast("Couldn't save links.");}}));
    }
    private void openExternal(String url){
        try{Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(url));activity.startActivity(intent);}catch(Exception e){toast("No browser is available.");}
    }
    private void pick(boolean cover){pickerUser=api.userId();pickerCover=cover;Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);pick.setType("image/*");pick.addCategory(Intent.CATEGORY_OPENABLE);try{activity.startActivityForResult(pick,PHOTO_REQUEST);}catch(Exception e){pickerUser=null;toast("No photo picker is available.");}}
    boolean handleActivityResult(int request,int result,Intent dataIntent){if(request!=PHOTO_REQUEST)return false;
        String user=pickerUser;boolean cover=pickerCover;pickerUser=null;if(result!=Activity.RESULT_OK||dataIntent==null||dataIntent.getData()==null||user==null||!user.equals(api.userId()))return true;
        Uri uri=dataIntent.getData();run(()->preparePhoto(uri,cover),photo->{ImageView v=new ImageView(activity);v.setAdjustViewBounds(true);v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setImageBitmap(photo.bitmap);
            AlertDialog review=new AlertDialog.Builder(activity).setTitle(cover?"Use this cover photo?":"Use this profile photo?").setView(v).setNegativeButton("Cancel",null).setPositiveButton("Use photo",(d,w)->{if(user.equals(api.userId()))run(()->data.uploadProfilePhoto(photo.jpeg,cover),ok->{toast("Photo updated");showProfile(api.userId());},null);}).show();
            transientDialogs.add(review);review.setOnDismissListener(d->transientDialogs.remove(review));
        },null);return true;
    }
    private static class Photo{final Bitmap bitmap;final byte[] jpeg;Photo(Bitmap b,byte[] a){bitmap=b;jpeg=a;}}
    private Photo preparePhoto(Uri uri,boolean cover)throws Exception{
        byte[] raw;try(InputStream in=activity.getContentResolver().openInputStream(uri)){raw=read(in,20*1024*1024);}
        BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,opt);if(opt.outWidth<=0||opt.outHeight<=0)throw new IOException("This image could not be decoded.");
        opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>2800)opt.inSampleSize*=2;opt.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length,opt);if(b==null)throw new IOException("This image could not be decoded.");
        if(Build.VERSION.SDK_INT>=24){try{android.media.ExifInterface exif=new android.media.ExifInterface(new ByteArrayInputStream(raw));int orientation=exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1);Matrix m=new Matrix();
            switch(orientation){case 2:m.setScale(-1,1);break;case 3:m.setRotate(180);break;case 4:m.setScale(1,-1);break;case 5:m.setRotate(90);m.postScale(-1,1);break;case 6:m.setRotate(90);break;case 7:m.setRotate(-90);m.postScale(-1,1);break;case 8:m.setRotate(-90);break;}if(!m.isIdentity())b=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);}catch(Exception ignored){}}
        int targetW=cover?1440:768,targetH=cover?600:768;float ratio=(float)targetW/targetH;int cw=b.getWidth(),ch=b.getHeight();if((float)cw/ch>ratio)cw=Math.max(1,Math.round(ch*ratio));else ch=Math.max(1,Math.round(cw/ratio));
        Bitmap cropped=Bitmap.createBitmap(b,(b.getWidth()-cw)/2,(b.getHeight()-ch)/2,cw,ch);float factor=Math.min(1f,Math.min((float)targetW/cw,(float)targetH/ch));Bitmap finalImage=Bitmap.createScaledBitmap(cropped,Math.max(1,Math.round(cw*factor)),Math.max(1,Math.round(ch*factor)),true);
        ByteArrayOutputStream out=new ByteArrayOutputStream();finalImage.compress(Bitmap.CompressFormat.JPEG,88,out);return new Photo(finalImage,out.toByteArray());
    }
    private static byte[] read(InputStream in,int max)throws IOException{if(in==null)throw new IOException("Unable to read file.");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];for(int n;(n=in.read(buffer))!=-1;){if(out.size()+n>max)throw new IOException("Image is too large.");out.write(buffer,0,n);}return out.toByteArray();}
    private void loadImage(ImageView image,String raw,int max,boolean animated){
        if(raw==null||raw.isEmpty()||raw.startsWith("close-friends-media/"))return;
        int g=generation;String user=api.userId();String cacheKey=user+"|"+max+"|"+raw;
        Bitmap cached=animated?null:photoCache.get(cacheKey);if(cached!=null){image.setImageBitmap(cached);return;}
        // Lists may contain hundreds of people. Start image work only when
        // each native row is actually visible; offscreen rows use initials.
        View.OnAttachStateChangeListener attach=new View.OnAttachStateChangeListener(){
            ViewTreeObserver.OnPreDrawListener pending;
            public void onViewAttachedToWindow(View v){if(pending!=null)return;pending=()->{
                if(!alive(g,user)){remove();return true;}
                Rect visible=new Rect();if(image.getGlobalVisibleRect(visible)&&visible.height()>0&&visible.width()>0){remove();image.removeOnAttachStateChangeListener(this);fetchImage(image,raw,max,animated,g,user,cacheKey);}return true;
            };image.getViewTreeObserver().addOnPreDrawListener(pending);}
            private void remove(){if(pending!=null&&image.getViewTreeObserver().isAlive())image.getViewTreeObserver().removeOnPreDrawListener(pending);pending=null;}
            public void onViewDetachedFromWindow(View v){remove();}
        };
        image.addOnAttachStateChangeListener(attach);if(image.isAttachedToWindow())attach.onViewAttachedToWindow(image);
    }
    private void fetchImage(ImageView image,String raw,int max,boolean animated,int g,String user,String cacheKey){
        if(!alive(g,user))return;images.execute(()->{try{
            URL u=new URL(raw),base=new URL(SupabaseApi.BASE);if(!"https".equals(u.getProtocol())||!(base.getHost().equals(u.getHost())||"res.cloudinary.com".equals(u.getHost())))return;
            // Only public storage on this host. Never follow redirects, attach
            // account auth, or expose a private signed URL to an external host.
            if(base.getHost().equals(u.getHost())&&(!u.getPath().startsWith("/storage/v1/object/public/")||u.getPath().contains("/close-friends-media/")))return;
            HttpURLConnection connection=(HttpURLConnection)u.openConnection();connection.setConnectTimeout(9000);connection.setReadTimeout(15000);connection.setInstanceFollowRedirects(false);
            byte[] bytes;try{if(connection.getResponseCode()!=200)return;try(InputStream in=connection.getInputStream()){bytes=read(in,12*1024*1024);}}finally{connection.disconnect();}
            if(animated&&Build.VERSION.SDK_INT>=28&&raw.toLowerCase(Locale.ROOT).contains(".gif")){
                Drawable drawable=ImageDecoder.decodeDrawable(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes)),(decoder,info,source)->{android.util.Size size=info.getSize();int sample=1;while(Math.max(size.getWidth(),size.getHeight())/sample>max*2)sample*=2;decoder.setTargetSampleSize(sample);});
                activity.runOnUiThread(()->{if(alive(g,user)&&image.isAttachedToWindow()){image.setImageDrawable(drawable);if(drawable instanceof AnimatedImageDrawable)((AnimatedImageDrawable)drawable).start();}});return;
            }
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(o.outWidth<=0||o.outHeight<=0)return;o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>max*2)o.inSampleSize*=2;o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            activity.runOnUiThread(()->{if(b!=null&&alive(g,user)&&image.isAttachedToWindow()){if(!animated)photoCache.put(cacheKey,b);image.setImageBitmap(b);}});
        }catch(Exception ignored){}});
    }

    private void personRow(LinearLayout list,JSONObject p,Runnable click,View action){
        LinearLayout r=row();r.setPadding(dp(5),dp(8),dp(5),dp(8));r.addView(avatar(p,44,soft),new LinearLayout.LayoutParams(dp(49),dp(49)));hgap(r,10);
        LinearLayout words=col();add(words,label(name(p)+(p.optBoolean("is_verified")?"  ✓":""),15,text,true));gap(words,4);add(words,label("@"+value(p,"username"),12,muted,false));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        View end=action!=null?action:label("›",23,muted,false);r.addView(end,new LinearLayout.LayoutParams(-2,-2));ripple(r,card,11,0);r.setClickable(true);r.setFocusable(true);r.setMinimumHeight(dp(64));r.setOnClickListener(v->click.run());add(list,r);separator(list);
    }
    private void watch(EditText input,Runnable change){input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){} public void onTextChanged(CharSequence s,int start,int before,int count){change.run();}public void afterTextChanged(Editable e){}});}
    private static boolean matches(JSONObject p,String q){String query=q.trim().toLowerCase(Locale.ROOT).replaceFirst("^@","");return query.isEmpty()||(NativeProfileApi.name(p)+" "+NativeProfileApi.string(p,"username")).toLowerCase(Locale.ROOT).contains(query);}
    void showPeople(){
        screen("People",()->showProfile(api.userId()));EditText search=field("Search by name or username","",80,false);add(body,search);gap(body,10);LinearLayout tools=row();tools.addView(button("Following",false,()->showRelationships(api.userId(),false)),new LinearLayout.LayoutParams(0,-2,1));hgap(tools,6);tools.addView(button("Followers",false,()->showRelationships(api.userId(),true)),new LinearLayout.LayoutParams(0,-2,1));hgap(tools,6);tools.addView(button("Requests",false,()->showRequests(true)),new LinearLayout.LayoutParams(0,-2,1));add(body,tools);gap(body,12);LinearLayout list=surface(body);final int[] sequence={0};
        Runnable refresh=()->{final int seq=++sequence[0];String query=search.getText().toString();list.removeAllViews();add(list,label("Searching…",13,muted,false));
            run(()->data.search(query),rows->{if(seq!=sequence[0])return;list.removeAllViews();if(rows.length()==0)add(list,label("No people match your search.",14,muted,false));for(int i=0;i<rows.length();i++){JSONObject person=rows.getJSONObject(i);personRow(list,person,()->showProfile(value(person,"id")),null);}},()->{if(seq==sequence[0]){list.removeAllViews();add(list,button("Retry search",false,this::showPeople));}});};
        watch(search,()->{sequence[0]++;cancelSearch();searchWork=refresh;handler.postDelayed(searchWork,260);});refresh.run();
    }
    private void showRelationships(String id,boolean followers){
        screen(followers?"Followers":"Following",()->showProfile(id));EditText search=field("Search people","",80,false);add(body,search);gap(body,10);LinearLayout list=surface(body);add(list,label("Loading…",14,muted,false));
        run(()->data.relationships(id,followers),rows->{Runnable render=()->{list.removeAllViews();int n=0;for(int i=0;i<rows.length();i++){JSONObject edge=rows.optJSONObject(i),p=edge==null?null:edge.optJSONObject("profiles");if(p==null||!matches(p,search.getText().toString()))continue;personRow(list,p,()->showProfile(value(p,"id")),null);n++;}if(n==0)add(list,label("No people to show.",14,muted,false));};watch(search,render);render.run();},()->retry(()->showRelationships(id,followers)));
    }
    private void showRequests(boolean incoming){
        screen("Follow requests",this::showPeople);LinearLayout tools=row();tools.addView(button("Received",incoming,()->showRequests(true)),new LinearLayout.LayoutParams(0,-2,1));hgap(tools,6);tools.addView(button("Sent",!incoming,()->showRequests(false)),new LinearLayout.LayoutParams(0,-2,1));add(body,tools);gap(body,10);LinearLayout list=surface(body);add(list,label("Loading requests…",14,muted,false));
        run(()->data.pendingRequests(incoming),rows->{list.removeAllViews();if(rows.length()==0)add(list,label("No pending requests.",15,muted,false));for(int i=0;i<rows.length();i++){JSONObject request=rows.getJSONObject(i),person=request.optJSONObject("profiles");if(person==null)continue;String req=value(request,"id");personRow(list,person,()->showProfile(value(person,"id")),null);LinearLayout controls=row();
            if(incoming){controls.addView(button("Accept",true,()->run(()->{data.resolveRequest(req,true);return true;},ok->showRequests(true),null)),new LinearLayout.LayoutParams(0,-2,1));hgap(controls,7);controls.addView(button("Decline",false,()->run(()->{data.resolveRequest(req,false);return true;},ok->showRequests(true),null)),new LinearLayout.LayoutParams(0,-2,1));}
            else controls.addView(button("Cancel request",false,()->run(()->{data.cancelRequest(req);return true;},ok->showRequests(false),null)),new LinearLayout.LayoutParams(0,-2,1));add(list,controls);gap(list,10);separator(list);
        }},()->retry(()->showRequests(incoming)));
    }
    void showCloseFriends(){
        screen("Close Friends",()->showProfile(api.userId()));add(body,label("Only you can see this list. People you add can see content shared to your Close Friends audience.",14,muted,false));gap(body,12);EditText search=field("Search people you follow","",80,false);add(body,search);gap(body,12);LinearLayout list=surface(body);add(list,label("Loading…",14,muted,false));
        run(()->new JSONArray[]{data.relationships(api.userId(),false),data.closeFriends()},rows->{
            LinkedHashMap<String,JSONObject> people=new LinkedHashMap<>();Set<String> selected=new HashSet<>();
            for(int i=0;i<rows[1].length();i++){JSONObject edge=rows[1].getJSONObject(i);String id=value(edge,"friend_id");selected.add(id);JSONObject p=edge.optJSONObject("profiles");if(p!=null)people.put(id,p);}
            for(int i=0;i<rows[0].length();i++){JSONObject edge=rows[0].getJSONObject(i);JSONObject p=edge.optJSONObject("profiles");if(p!=null)people.put(value(edge,"friend_id"),p);}
            Runnable render=()->{list.removeAllViews();TextView count=label(selected.size()+" close friends",14,text,true);add(list,count);gap(list,8);int n=0;for(Map.Entry<String,JSONObject> e:people.entrySet()){String id=e.getKey();JSONObject p=e.getValue();if(!matches(p,search.getText().toString()))continue;n++;
                TextView action=button(selected.contains(id)?"Remove":"Add",!selected.contains(id),()->{});action.setOnClickListener(v->{action.setEnabled(false);boolean add=!selected.contains(id);run(()->{data.setCloseFriend(id,add);return true;},ok->{if(add)selected.add(id);else selected.remove(id);action.setEnabled(true);action.setText(add?"Remove":"Add");action.setTextColor(add?text:Color.WHITE);ripple(action,add?soft:accent,15,0);count.setText(selected.size()+" close friends");},()->action.setEnabled(true));});
                personRow(list,p,()->showProfile(id),action);}
                if(n==0)add(list,label("Follow someone to add them to Close Friends.",14,muted,false));};
            watch(search,render);render.run();
        },()->retry(this::showCloseFriends));
    }
    void showSaved(){
        screen("Saved posts",()->showProfile(api.userId()));EditText search=field("Search saved posts","",120,false);add(body,search);gap(body,10);
        LinearLayout controls=row();Spinner filter=new Spinner(activity),sort=new Spinner(activity);String[] filters={"All","Photos","Videos","Reels","Text"};String[] sorts={"Newest saved","Oldest saved"};
        ArrayAdapter<String> fa=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,filters),sa=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,sorts);filter.setAdapter(fa);sort.setAdapter(sa);filter.setContentDescription("Saved post type");sort.setContentDescription("Saved post order");
        controls.addView(filter,new LinearLayout.LayoutParams(0,dp(46),1));hgap(controls,8);controls.addView(sort,new LinearLayout.LayoutParams(0,dp(46),1));add(body,controls);gap(body,10);LinearLayout list=col();add(body,list);add(list,label("Loading saved posts…",14,muted,false));
        run(()->data.saved(),rows->{Runnable render=()->{list.removeAllViews();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT),f=filters[filter.getSelectedItemPosition()];int found=0,unavailable=0;
            for(int j=0;j<rows.length();j++){int i=sort.getSelectedItemPosition()==0?j:rows.length()-1-j;JSONObject save=rows.optJSONObject(i);if(save==null)continue;JSONObject post=save.optJSONObject("posts");if(post==null){unavailable++;continue;}
                String hay=(value(post,"caption")+" "+name(post.optJSONObject("profiles"))+" "+value(post.optJSONObject("profiles"),"username")).toLowerCase(Locale.ROOT);if(!hay.contains(q)||(!"All".equals(f)&&!f.equals(NativeProfileApi.postType(post))))continue;
                postRow(list,post,value(save,"post_id"));found++;}
            if(found==0)add(list,label("No saved posts match your search.",14,muted,false));if(unavailable>0){gap(list,10);add(list,label(unavailable+" saved posts are currently unavailable.",12,muted,false));}
        };watch(search,render);AdapterView.OnItemSelectedListener changes=new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){render.run();}public void onNothingSelected(AdapterView<?> p){}};filter.setOnItemSelectedListener(changes);sort.setOnItemSelectedListener(changes);render.run();},()->retry(this::showSaved));
    }
    void showSettings(){
        screen("Settings",()->showProfile(api.userId()));LinearLayout identity=surface(body);add(identity,label("Account",17,text,true));gap(identity,7);add(identity,label(api.email(),14,muted,false));gap(identity,5);menu(identity,"Edit profile","Name, bio, username and appearance",()->run(()->data.profile(api.userId()),this::editProfile,null));separator(identity);menu(identity,"Notifications","Account preferences and inbox",this::showInboxSettings);separator(identity);menu(identity,"Close Friends","Your private list",this::showCloseFriends);separator(identity);menu(identity,"Saved posts","Find your favourites",this::showSaved);separator(identity);menu(identity,"Search Prangon","Search people and authorized posts",host::openGlobalSearch);
        View admin=host.adminEntry();if(admin!=null){gap(body,8);add(body,admin);}LinearLayout help=surface(body);menu(help,"Open-source licenses","Bundled fonts and third-party notices",this::showLicenses);separator(help);menu(help,"Help & support","Report something or view report status",this::showHelp);separator(help);menu(help,"My reports","Your submitted reports",this::showReports);
        gap(body,8);add(body,button("Sign out",false,()->new AlertDialog.Builder(activity).setTitle("Sign out of Prangon?").setMessage("You can sign in again at any time.").setNegativeButton("Cancel",null).setPositiveButton("Sign out",(d,w)->{clear();host.logout();}).show()));
    }
    private void showLicenses(){screen("Open-source licenses",this::showSettings);LinearLayout list=surface(body);try{String[] names=activity.getAssets().list("licenses");if(names==null||names.length==0){add(list,label("No bundled notices available.",14,muted,false));return;}for(String name:names){if(!name.matches("[A-Za-z0-9_.-]+"))continue;menu(list,name,"Read bundled notice",()->{screen("License notice",this::showLicenses);run(()->{try(InputStream in=activity.getAssets().open("licenses/"+name)){return new String(read(in,1024*1024),java.nio.charset.StandardCharsets.UTF_8);}},value->{TextView content=label(value,12,text,false);content.setTextIsSelectable(true);add(body,content);},null);});separator(list);}}catch(IOException e){add(list,label("Bundled notices unavailable.",14,muted,false));}}
    void showInboxSettings(){
        screen("Notifications",this::showSettings);LinearLayout info=surface(body);add(info,label("Account preferences",17,text,true));gap(info,6);add(info,label("These preferences also apply to your web account. Native device delivery requires the dedicated notification setup. Notifications remain available in Inbox.",14,muted,false));gap(info,10);LinearLayout switches=col();add(info,switches);add(switches,label("Loading preferences…",14,muted,false));
        run(()->data.settings(),settings->{switches.removeAllViews();preference(switches,"Notifications on registered devices","notifications_enabled",settings.optBoolean("notifications_enabled",true));separator(switches);preference(switches,"Email notifications preference","email_notifications",settings.optBoolean("email_notifications",true));},()->retry(this::showInboxSettings));
        LinearLayout inbox=surface(body);add(inbox,button("Native device notifications",false,host::openNotificationSettings));gap(inbox,10);add(inbox,label("Inbox",17,text,true));gap(inbox,6);add(inbox,label("Clear unread badges for your current account.",14,muted,false));gap(inbox,10);add(inbox,button("Mark all notifications as read",false,()->run(()->{api.markAllRead();return true;},ok->toast("Notifications marked as read"),null)));
    }
    private void preference(LinearLayout into,String title,String key,boolean checked){LinearLayout r=row();TextView t=label(title,14,text,true);r.addView(t,new LinearLayout.LayoutParams(0,-2,1));hgap(r,10);Switch sw=new Switch(activity);sw.setChecked(checked);sw.setContentDescription(title);r.addView(sw,new LinearLayout.LayoutParams(-2,dp(52)));add(into,r);sw.setOnCheckedChangeListener((button,value)->{sw.setEnabled(false);run(()->{data.setting(key,value);return true;},ok->{sw.setEnabled(true);toast("Preference saved");},()->{sw.setOnCheckedChangeListener(null);sw.setChecked(!value);showInboxSettings();});});}
    void showHelp(){screen("Help & support",this::showSettings);LinearLayout box=surface(body);menu(box,"Report an issue","Submit a report to the moderation team",()->report(null,null));separator(box);menu(box,"My reports","Check the status of reports you've submitted",this::showReports);gap(body,12);empty("Safety & privacy","Avoid sharing passwords, verification codes or payment details in a report. If a specific post or profile is the issue, use its Report action.");}
    void reportPost(String post){report(post,null);}
    private void report(String post,String person){
        screen(post!=null?"Report post":person!=null?"Report profile":"Report an issue",this::showHelp);LinearLayout form=surface(body);add(form,label("Choose a reason",16,text,true));gap(form,9);
        Spinner reason=new Spinner(activity);ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,NativeProfileApi.CATEGORY_LABELS);reason.setAdapter(adapter);reason.setContentDescription("Report category");reason.setMinimumHeight(dp(46));add(form,reason);gap(form,12);EditText description=field("Additional details (optional)","",5000,true);add(form,description);gap(form,11);add(form,label("Reports are reviewed by the moderation team. You can check your own report status in My reports.",13,muted,false));gap(form,12);
        TextView submit=button("Submit report",true,()->{});submit.setOnClickListener(v->{int i=reason.getSelectedItemPosition();String desc=description.getText().toString();submit.setEnabled(false);run(()->{data.report(NativeProfileApi.CATEGORIES[i],desc,post,person);return true;},result->{toast("Report submitted");showReports();},()->submit.setEnabled(true));});add(form,submit);
    }
    void showReports(){
        screen("My reports",this::showHelp);add(body,label("Only your own report receipts are shown here.",14,muted,false));gap(body,10);add(body,button("Refresh statuses",false,this::showReports));gap(body,12);LinearLayout list=col();add(body,list);add(list,label("Loading reports…",14,muted,false));
        run(()->data.receipts(),receipts->{list.removeAllViews();if(receipts.length()==0){LinearLayout s=surface(list);add(s,label("No reports submitted",17,text,true));gap(s,7);add(s,label("Reports you submit will appear here.",14,muted,false));}for(int i=0;i<receipts.length();i++){JSONObject receipt=receipts.getJSONObject(i);LinearLayout s=surface(list);add(s,label(NativeProfileApi.category(value(receipt,"report_type")),16,text,true));gap(s,7);String status=value(receipt,"status");String pretty=status.isEmpty()?"Status unavailable":status.substring(0,1).toUpperCase(Locale.ROOT)+status.substring(1);add(s,label(pretty,14,"pending".equals(status)?accent:muted,true));gap(s,6);String updated=value(receipt,"updated_at");add(s,label("Submitted "+date(receipt)+(updated.length()>=10?"  ·  Updated "+updated.substring(0,10):""),12,muted,false));}},()->retry(this::showReports));
    }
}
