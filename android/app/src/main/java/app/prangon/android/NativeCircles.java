package app.prangon.android;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Standalone native Android Circle browser; uses Android controls, no web surface.
 * Host: new NativeCircles(activity,api,io), showDirectory/openCircle, forward picker
 * results, clear on signout, close on destruction. */
final class NativeCircles {
    static final int PICKER=3471;
    private final Activity a;private final SupabaseApi api;private final NativeCircleApi service;private final Executor io;
    private final ExecutorService mediaIo=Executors.newFixedThreadPool(2);
    private final boolean dark;private final int bg,card,text,secondary,line,tint,soft,control,edge,glass;private final Typeface regular,semibold,bold;
    private Dialog dialog;private LinearLayout root,toolbar,body,embeddedHost,directoryHost;private String viewer;private volatile int generation;
    private boolean closed,busy,showFilters;private Runnable back,refresh;
    private String selectedCircle,mode="Discover",search="",category="All",privacy="All",sort="Most active";
    private List<JSONObject> directory=new ArrayList<>();private Map<String,String> roles=new HashMap<>();private Set<String> bookmarks=new HashSet<>();
    private JSONArray invites=new JSONArray();private String pendingPick,photoUser;private int pickerGeneration;
    private NativeCircleApi.Photo logo,cover,postPhoto;private TextView logoLabel,coverLabel,postPhotoLabel;private ImageView logoPreview,coverPreview,postPreview;private AlertDialog imageDialog;
    private interface Consumer<T>{void accept(T t);}private interface Work<T>{T run()throws Exception;}private interface Result<T>{void done(T result)throws Exception;}
    NativeCircles(Activity activity,SupabaseApi api,Executor executor){
        a=activity;this.api=api;service=new NativeCircleApi(api);io=executor;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff131316:0xfff9f7f6;card=dark?0xff222225:0xffffffff;text=dark?0xfff6f1ef:0xff25201d;
        secondary=dark?0xffa9a9b1:0xff6b615b;line=dark?0xff38383c:0xffeae5e2;tint=0xffff4d5b;soft=dark?0xff42252c:0xffffe8eb;control=dark?0xff2a2a2e:0xffefedeb;edge=dark?0xff3e3e42:0xffe4e0dd;glass=dark?0xff2b2b2b:0xfffcfaf9;
        Typeface r,b;try{r=Typeface.createFromAsset(a.getAssets(),"fonts/inter_regular.ttf");b=Typeface.createFromAsset(a.getAssets(),"fonts/inter_bold.ttf");}catch(RuntimeException missing){r=Typeface.create("sans-serif",Typeface.NORMAL);b=Typeface.create("sans-serif",Typeface.BOLD);}regular=r;bold=b;semibold=Build.VERSION.SDK_INT>=28?Typeface.create(b,650,false):b;
    }
    /** Normal tab entry: native directory remains within the host glass navigation. */
    void mountDirectory(LinearLayout host){
        if(closed||a.isFinishing()||!api.signedIn()||host==null)return;
        dismiss();directoryHost=host;embeddedHost=host;viewer=api.userId();host.removeAllViews();
        root=col();root.setBackgroundColor(Color.TRANSPARENT);toolbar=row();toolbar.setVisibility(View.GONE);
        body=col();root.addView(body,new LinearLayout.LayoutParams(-1,-2));host.addView(root,new LinearLayout.LayoutParams(-1,-2));
        resetDirectory();loadDirectory();
    }
    void detachEmbedded(){directoryHost=null;if(embeddedHost!=null||dialog!=null)dismiss();}
    private void resetDirectory(){mode="Discover";search="";category="All";privacy="All";sort="Most active";showFilters=false;}
    void showDirectory(){directoryHost=null;if(!start())return;resetDirectory();loadDirectory();}
    void openCircle(String id){directoryHost=null;if(!start())return;inside(NativeCircleApi.id(id));}
    private void openFromDirectory(String id){if(embeddedHost!=null){LinearLayout target=embeddedHost;if(!start())return;directoryHost=target;}inside(id);}
    private void openCreate(){if(embeddedHost!=null){LinearLayout target=embeddedHost;if(!start())return;directoryHost=target;}newCircle();}
    private void backToDirectory(){LinearLayout destination=directoryHost;if(destination!=null&&destination.isAttachedToWindow()){mountDirectory(destination);}else{directoryHost=null;loadDirectory();}}
    boolean start(){
        if(closed||a.isFinishing()||!api.signedIn())return false;
        dismiss();viewer=api.userId();android.content.Context themed=new android.view.ContextThemeWrapper(a,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        dialog=new Dialog(themed){
            @Override public void onBackPressed(){if(!busy){if(back!=null)back.run();else dismiss();}}
        };
        root=col();root.setBackgroundColor(bg);toolbar=row();toolbar.setPadding(dp(14),dp(2),dp(14),dp(2));toolbar.setBackgroundColor(bg);root.addView(toolbar);
        body=col();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(root);
        dialog.setOnDismissListener(d->{if(d==dialog){generation++;dialog=null;viewer=null;root=null;toolbar=null;body=null;busy=false;clearPhotos();directory.clear();roles.clear();bookmarks.clear();invites=new JSONArray();LinearLayout destination=directoryHost;if(destination!=null&&destination.isAttachedToWindow())mountDirectory(destination);}});
        dialog.show();Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));w.getDecorView().setPadding(0,0,0,0);w.setLayout(-1,-1);w.setStatusBarColor(bg);w.setNavigationBarColor(bg);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);if(Build.VERSION.SDK_INT>=30){w.setDecorFitsSystemWindows(false);WindowInsetsController bars=w.getInsetsController();if(bars!=null)bars.setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);root.setOnApplyWindowInsetsListener((v,i)->{Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(in.left,in.top,in.right,in.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();}else if(!dark){w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));}}
        return true;
    }
    private void dismiss(){generation++;if(imageDialog!=null){imageDialog.dismiss();imageDialog=null;}Dialog d=dialog;dialog=null;if(d!=null)d.dismiss();if(embeddedHost!=null&&root!=null&&root.getParent()==embeddedHost)embeddedHost.removeView(root);embeddedHost=null;viewer=null;root=null;toolbar=null;body=null;busy=false;clearPhotos();}
    private void clearPhotos(){logo=null;cover=null;postPhoto=null;pendingPick=null;photoUser=null;logoLabel=null;coverLabel=null;postPhotoLabel=null;logoPreview=null;coverPreview=null;postPreview=null;}
    void clear(){directoryHost=null;dismiss();directory.clear();roles.clear();bookmarks.clear();invites=new JSONArray();}
    void close(){closed=true;clear();mediaIo.shutdownNow();}
    private int dp(int v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(bold?semibold:regular);return t;}
    private TextView heading(String s,int size){TextView t=label(s,size,text,true);t.setTypeface(bold);t.setLetterSpacing(-.04f);return t;}
    private GradientDrawable shape(int color,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private RippleDrawable ripple(int color,int radius,int stroke){return new RippleDrawable(ColorStateList.valueOf(dark?0x22ffffff:0x14000000),shape(color,radius,stroke),shape(Color.WHITE,radius,0));}
    private void pad(LinearLayout l,int x,int y){l.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private void gap(LinearLayout l,int h){View v=new View(a);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void hgap(LinearLayout l,int w){View v=new View(a);l.addView(v,new LinearLayout.LayoutParams(dp(w),1));}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private void click(View v,Runnable fn){v.setClickable(true);v.setFocusable(true);v.setOnClickListener(w->{if(!busy)fn.run();});}
    private LinearLayout surface(LinearLayout p,int radius,int x,int y){LinearLayout c=col();pad(c,x,y);c.setBackground(shape(card,radius,edge));add(p,c);return c;}
    private LinearLayout inset(LinearLayout p){LinearLayout c=surface(p,18,13,11);gap(p,9);return c;}
    private TextView button(String s,boolean primary,Runnable fn){TextView b=label(s,13,primary?Color.WHITE:text,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(44));b.setPadding(dp(13),dp(8),dp(13),dp(8));b.setBackground(ripple(primary?tint:soft,24,0));click(b,fn);return b;}
    private LinearLayout pill(String icon,String s,boolean primary,Runnable action){LinearLayout b=row();b.setGravity(Gravity.CENTER);pad(b,12,0);b.setMinimumHeight(dp(44));b.setBackground(ripple(primary?tint:soft,24,0));if(icon!=null){b.addView(new Glyph(icon,primary?Color.WHITE:text),new LinearLayout.LayoutParams(dp(17),dp(17)));hgap(b,6);}b.addView(label(s,13,primary?Color.WHITE:text,true));b.setContentDescription(s);click(b,action);return b;}
    private LinearLayout iconButton(String icon,String desc,int color,Runnable action){LinearLayout b=row();b.setGravity(Gravity.CENTER);b.setMinimumWidth(dp(44));b.setMinimumHeight(dp(44));b.setBackground(ripple(glass,24,edge));b.addView(new Glyph(icon,color),new LinearLayout.LayoutParams(dp(18),dp(18)));b.setContentDescription(desc);click(b,action);return b;}
    private void actions(LinearLayout p,String left,Runnable l,String right,Runnable r){LinearLayout bar=row();weight(bar,button(left,false,l));hgap(bar,8);weight(bar,button(right,true,r));add(p,bar);}
    private void sep(LinearLayout c){View v=new View(a);v.setBackgroundColor(line);c.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void lineInset(LinearLayout c,int margin){View v=new View(a);v.setBackgroundColor(line);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.leftMargin=dp(margin);c.addView(v,lp);}
    private void backBar(String textLabel,Runnable previous){toolbar.removeAllViews();if(previous==null){toolbar.setVisibility(View.GONE);return;}toolbar.setVisibility(View.VISIBLE);LinearLayout backButton=row();backButton.setMinimumHeight(dp(44));backButton.addView(new Glyph("back",tint),new LinearLayout.LayoutParams(dp(19),dp(19)));hgap(backButton,8);backButton.addView(label(textLabel,15,text,true));backButton.setContentDescription(textLabel);click(backButton,previous);toolbar.addView(backButton);View spacer=new View(a);toolbar.addView(spacer,new LinearLayout.LayoutParams(0,1,1));}
    private LinearLayout layout(String title,Runnable previous,Runnable reload){generation++;back=previous;refresh=reload;body.removeAllViews();
        if(embeddedHost!=null){toolbar.setVisibility(View.GONE);LinearLayout c=col();c.setPadding(0,dp(2),0,dp(12));body.addView(c,new LinearLayout.LayoutParams(-1,-2));if(!title.isEmpty()){add(c,heading(title,24));gap(c,10);}return c;}
        if(dialog!=null&&dialog.getWindow()!=null){Window win=dialog.getWindow();win.setGravity(Gravity.CENTER);win.setLayout(-1,-1);win.setDimAmount(0f);}backBar(previous==null?"Close":"Back",previous==null?this::dismiss:previous);if(reload!=null)toolbar.addView(iconButton("refresh","Refresh",secondary,reload),new LinearLayout.LayoutParams(dp(44),dp(44)));
        ScrollView sv=new ScrollView(a);sv.setFillViewport(false);sv.setVerticalScrollBarEnabled(false);sv.setClipToPadding(false);LinearLayout c=col();c.setPadding(dp(14),dp(4),dp(14),dp(20));sv.addView(c,new ScrollView.LayoutParams(-1,-2));body.addView(sv,new LinearLayout.LayoutParams(-1,-1));if(!title.isEmpty()){add(c,heading(title,24));gap(c,10);}return c;}
    private boolean mounted(){return embeddedHost!=null&&root!=null&&root.getParent()==embeddedHost&&embeddedHost.isAttachedToWindow();}
    private boolean active(int g,String u){return !closed&&(mounted()||dialog!=null&&dialog.isShowing())&&!a.isFinishing()&&generation==g&&u!=null&&u.equals(viewer)&&u.equals(api.userId());}
    private void sessionLost(int g,String u){if(generation==g&&(dialog!=null||embeddedHost!=null)&&u!=null&&u.equals(viewer)&&!u.equals(api.userId())){clear();toast("Please sign in again.");}}
    private void error(Exception e){String s=e.getMessage();new AlertDialog.Builder(a).setTitle("Couldn't complete action").setMessage(s==null?"Please try again.":s).setPositiveButton("OK",null).show();}
    private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private <T> void run(Work<T> work,Result<T> done,boolean lock){int g=generation;String u=viewer;if(lock){if(busy)return;busy=true;}
        try{io.execute(()->{try{if(u==null||!u.equals(api.userId())){a.runOnUiThread(()->sessionLost(g,u));return;}T v=work.run();a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)){if(lock)busy=false;try{done.done(v);}catch(Exception e){error(e);}}});}catch(Exception e){a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)){if(lock)busy=false;error(e);}});}});}catch(RejectedExecutionException e){if(lock)busy=false;}
    }
    private void confirm(String title,String message,Runnable action){new AlertDialog.Builder(a).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,i)->action.run()).show();}
    private void empty(LinearLayout p,String title,String message){empty(p,title,message,null,null);}
    private void empty(LinearLayout p,String title,String message,String action,Runnable fn){LinearLayout c=surface(p,18,14,27);c.setGravity(Gravity.CENTER_HORIZONTAL);TextView t=label(title,15,text,true);t.setGravity(Gravity.CENTER);add(c,t);gap(c,8);TextView detail=label(message,13,secondary,false);detail.setGravity(Gravity.CENTER);detail.setLineSpacing(dp(2),1);add(c,detail);if(action!=null&&fn!=null){gap(c,10);c.addView(button(action,false,fn));}gap(p,7);}
    private void loading(String title,Runnable prev,Runnable retry){LinearLayout p=layout(title.equals("Circle")?"":title,prev,retry);LinearLayout c=surface(p,18,14,28);c.setGravity(Gravity.CENTER);ProgressBar pb=new ProgressBar(a);pb.setIndeterminateTintList(ColorStateList.valueOf(tint));c.addView(pb,new LinearLayout.LayoutParams(dp(28),dp(28)));gap(c,8);c.addView(label("Loading…",13,secondary,false));}
    private EditText field(String hint,String initial,int max,boolean multi){EditText e=new EditText(a);e.setTextColor(text);e.setHintTextColor(secondary);e.setHint(hint);e.setText(initial);e.setTextSize(14);e.setTypeface(regular);e.setIncludeFontPadding(false);e.setPadding(dp(10),dp(10),dp(10),dp(10));e.setBackground(shape(glass,12,edge));e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});if(multi){e.setMinLines(3);e.setGravity(Gravity.TOP);}else{e.setSingleLine(true);e.setMinHeight(dp(44));}return e;}
    private EditText searchField(LinearLayout p,String hint,String value){LinearLayout shell=row();shell.setPadding(dp(12),0,dp(5),0);shell.setMinimumHeight(dp(44));shell.setBackground(shape(glass,13,edge));shell.setElevation(dp(1));shell.addView(new Glyph("search",secondary),new LinearLayout.LayoutParams(dp(19),dp(19)));hgap(shell,9);EditText e=field(hint,value,100,false);e.setTextSize(15);e.setPadding(0,0,0,0);e.setBackgroundColor(Color.TRANSPARENT);shell.addView(e,new LinearLayout.LayoutParams(0,dp(44),1));LinearLayout clear=row();clear.setGravity(Gravity.CENTER);clear.setContentDescription("Clear search");clear.addView(new Glyph("x",secondary),new LinearLayout.LayoutParams(dp(17),dp(17)));shell.addView(clear,new LinearLayout.LayoutParams(dp(40),dp(44)));clear.setVisibility(value.isEmpty()?View.GONE:View.VISIBLE);click(clear,()->e.setText(""));watch(e,v->clear.setVisibility(v.isEmpty()?View.GONE:View.VISIBLE));add(p,shell);return e;}
    private void watch(EditText e,Consumer<String> c){e.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int n,int f){}public void onTextChanged(CharSequence s,int st,int b,int n){c.accept(s.toString());}public void afterTextChanged(Editable s){}});}
    private Spinner choice(String[] options,String current,Consumer<String> changed){Spinner s=new Spinner(a,Spinner.MODE_DROPDOWN);ArrayAdapter<String> x=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,options){
        @Override public View getView(int position,View convert,ViewGroup group){TextView v=label(getItem(position),13,text,false);v.setGravity(Gravity.CENTER_VERTICAL);v.setPadding(dp(6),0,dp(5),0);v.setMinHeight(dp(44));v.setSingleLine(true);v.setEllipsize(TextUtils.TruncateAt.END);return v;}
        @Override public View getDropDownView(int position,View convert,ViewGroup group){TextView v=label(getItem(position),14,text,false);v.setGravity(Gravity.CENTER_VERTICAL);v.setBackgroundColor(card);v.setPadding(dp(16),0,dp(16),0);v.setMinHeight(dp(48));return v;}
        };s.setAdapter(x);s.setSelection(Math.max(0,Arrays.asList(options).indexOf(current)));s.setMinimumHeight(dp(44));s.setPopupBackgroundDrawable(shape(card,12,edge));s.setBackgroundTintList(ColorStateList.valueOf(secondary));s.setContentDescription("Filter: "+current);s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long l){changed.accept(options[i]);}public void onNothingSelected(AdapterView<?> p){}});return s;}
    private LinearLayout segments(String[] items,String selected,Consumer<String> action){LinearLayout r=row();r.setPadding(dp(4),dp(3),dp(4),dp(3));r.setBackground(shape(glass,14,edge));r.setElevation(dp(1));for(String item:items){boolean on=item.equals(selected);TextView b=label(item,12,on?text:secondary,true);b.setGravity(Gravity.CENTER);b.setSingleLine();b.setMinHeight(dp(44));b.setSelected(on);if(on)b.setBackground(ripple(dark?0xff484848:Color.WHITE,10,edge));else b.setBackground(ripple(Color.TRANSPARENT,10,0));click(b,()->action.accept(item));weight(r,b);}return r;}
    private LinearLayout chips(String[] items,String selected,Consumer<String> action){LinearLayout r=row();for(String item:items){TextView b=label(item,11,item.equals(selected)?text:secondary,item.equals(selected));b.setMinHeight(dp(44));b.setGravity(Gravity.CENTER);b.setPadding(dp(7),0,dp(7),0);b.setSelected(item.equals(selected));b.setBackground(ripple(item.equals(selected)?control:Color.TRANSPARENT,24,0));click(b,()->action.accept(item));r.addView(b);}return r;}
    private String str(JSONObject j,String k){return NativeCircleApi.str(j,k);}
    private String cid(JSONObject g){return str(g,"id");}
    private String person(JSONObject p){String n=str(p,"display_name");return n.isEmpty()?(str(p,"username").isEmpty()?"Prangon member":"@"+str(p,"username")):n;}
    private String groupName(String id){for(JSONObject g:directory)if(cid(g).equals(id))return str(g,"name");return "Circle";}
    private boolean isMember(JSONObject g){return NativeCircleApi.member(g,viewer,roles);}
    private boolean owner(JSONObject g){return NativeCircleApi.owner(g,viewer);}
    private boolean match(String q,String... s){q=q.toLowerCase(Locale.ROOT).trim();if(q.isEmpty())return true;for(String t:s)if(t!=null&&t.toLowerCase(Locale.ROOT).contains(q))return true;return false;}
    private void loadDirectory(){
        selectedCircle=null;loading("Circles",null,this::loadDirectory);
        run(()->{Map<String,String> rr=service.roles();return new Object[]{rr,service.directory(rr),service.bookmarks(),service.invitations()};},v->{roles=(Map<String,String>)v[0];directory=(List<JSONObject>)v[1];bookmarks=(Set<String>)v[2];invites=(JSONArray)v[3];showDirectoryLoaded();},false);
    }
    private boolean browsing(){return mode.equals("Discover")||mode.equals("Your circles");}
    private void changeMode(String value){mode=value;search="";category="All";privacy="All";showFilters=false;showDirectoryLoaded();}
    private void showDirectoryLoaded(){
        LinearLayout p=layout("",null,this::loadDirectory);
        if(embeddedHost==null)toolbar.setVisibility(View.GONE);
        LinearLayout header=row();header.setMinimumHeight(dp(56));TextView title=heading("Circles",34);weight(header,title);header.addView(pill("plus","New circle",true,this::openCreate),new LinearLayout.LayoutParams(-2,dp(44)));add(p,header);gap(p,8);
        EditText input=searchField(p,browsing()?"Search circles":"Search posts",search);gap(p,9);
        add(p,segments(new String[]{"Discover","Your circles","Updates","Saved"},mode,this::changeMode));gap(p,12);
        if(invites.length()>0){LinearLayout n=inset(p);LinearLayout head=row();head.addView(new Glyph("mail",tint),new LinearLayout.LayoutParams(dp(17),dp(17)));hgap(head,7);head.addView(label("Invitations",15,text,true));hgap(head,6);head.addView(label(String.valueOf(invites.length()),12,secondary,false));add(n,head);gap(n,5);
            for(int i=0;i<invites.length();i++){JSONObject inv=invites.optJSONObject(i);String iid=str(inv,"id"),g=str(inv,"circle_id");LinearLayout r=row();r.setMinimumHeight(dp(52));String name=!str(inv,"circle_name").isEmpty()?str(inv,"circle_name"):groupName(g).equals("Circle")?"Private circle invitation":groupName(g);
                r.addView(icon(name,"",false,"General",38),new LinearLayout.LayoutParams(dp(38),dp(38)));hgap(r,8);LinearLayout txt=col();add(txt,label(name,13,text,true));gap(txt,3);add(txt,label("Invitation pending",11,secondary,false));weight(r,txt);
                r.addView(button("Accept",true,()->run(()->{if(!NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED)throw new SupabaseApi.ApiError(403,"Invitation acceptance requires the staged membership update.");service.respond(iid,true);return true;},v->loadDirectory(),true)));hgap(r,4);
                r.addView(iconButton("x","Decline invitation",secondary,()->confirm("Decline invitation?","This invitation will be marked declined.",()->run(()->{service.respond(iid,false);return true;},v->loadDirectory(),true))),new LinearLayout.LayoutParams(dp(44),dp(44)));add(n,r);if(i<invites.length()-1)sep(n);
            }
        }
        LinearLayout list=col();
        if(browsing()){
            LinearLayout section=row();section.setMinimumHeight(dp(44));LinearLayout copy=col();TextView label=heading(mode.equals("Your circles")?"Your circles":search.trim().isEmpty()?"Explore circles":"Search results",17),count=label("",12,secondary,false);add(copy,label);gap(copy,3);add(copy,count);weight(section,copy);
            LinearLayout filterToggle=pill("filter","Filter",false,()->{showFilters=!showFilters;showDirectoryLoaded();});filterToggle.setBackground(ripple(showFilters?soft:glass,24,edge));filterToggle.setContentDescription("Filter circles");section.addView(filterToggle,new LinearLayout.LayoutParams(-2,dp(44)));add(p,section);gap(p,7);
            Runnable render=()->{int n=renderDirectory(list);label.setText(mode.equals("Your circles")?"Your circles":search.trim().isEmpty()?"Explore circles":"Search results");count.setText(n+" "+(n==1?"circle":"circles")+(category.equals("All")?"":" · "+category));};
            if(showFilters){
                LinearLayout filters=surface(p,16,12,2);filters.setBackground(shape(glass,16,edge));filters.setElevation(dp(1));
                ArrayList<String> cats=new ArrayList<>();cats.add("All categories");cats.addAll(Arrays.asList(NativeCircleApi.CATEGORIES));
                filterRow(filters,"Category",choice(cats.toArray(new String[0]),category.equals("All")?"All categories":category,s->{category=s.equals("All categories")?"All":s;render.run();}));sep(filters);
                filterRow(filters,"Visibility",choice(new String[]{"All circles","Public","Private"},privacy.equals("All")?"All circles":privacy,s->{privacy=s.equals("All circles")?"All":s;render.run();}));sep(filters);
                filterRow(filters,"Sort by",choice(new String[]{"Most active","Most members","Newest","A–Z"},sort,s->{sort=s;render.run();}));
                if(!category.equals("All")||!privacy.equals("All")||!sort.equals("Most active")){sep(filters);TextView reset=button("Reset filters",false,()->{category="All";privacy="All";sort="Most active";showDirectoryLoaded();});reset.setBackground(ripple(Color.TRANSPARENT,9,0));add(filters,reset);}gap(p,9);
            }
            add(p,list);watch(input,s->{search=s;render.run();});render.run();
        }else{
            add(p,heading(mode.equals("Saved")?"Saved posts":"Updates",17));gap(p,7);add(p,list);empty(list,"Loading posts…","");
            boolean saved=mode.equals("Saved");Set<String> ids=new LinkedHashSet<>();if(saved)ids.addAll(bookmarks);else for(JSONObject g:directory)if(isMember(g))ids.add(cid(g));
            run(()->service.feed(ids,saved),posts->{Runnable render=()->renderFeed(list,posts);watch(input,s->{search=s;render.run();});render.run();},false);
        }
    }
    private void filterRow(LinearLayout parent,String title,Spinner spinner){LinearLayout r=row();r.setMinimumHeight(dp(51));TextView l=label(title,12,secondary,false);r.addView(l,new LinearLayout.LayoutParams(dp(88),-2));r.addView(spinner,new LinearLayout.LayoutParams(0,dp(44),1));add(parent,r);}
    private int renderDirectory(LinearLayout list){
        list.removeAllViews();ArrayList<JSONObject> filtered=new ArrayList<>();
        for(JSONObject g:directory){if(mode.equals("Your circles")&&!isMember(g))continue;if(!category.equals("All")&&!category.equals(str(g,"category")))continue;if(!privacy.equals("All")&&!privacy.equalsIgnoreCase(str(g,"privacy")))continue;if(!match(search,str(g,"name"),str(g,"description"),str(g,"category")))continue;filtered.add(g);}
        if(sort.equals("Most members"))Collections.sort(filtered,(x,y)->Integer.compare(y.optInt("members_count"),x.optInt("members_count")));else if(sort.equals("A–Z"))Collections.sort(filtered,(x,y)->str(x,"name").compareToIgnoreCase(str(y,"name")));else if(sort.equals("Most active"))Collections.sort(filtered,(x,y)->{int n=Integer.compare(y.optInt("posts_count"),x.optInt("posts_count"));return n!=0?n:Integer.compare(y.optInt("members_count"),x.optInt("members_count"));});
        if(filtered.isEmpty()){boolean mine=mode.equals("Your circles");empty(list,"No circles found",mine?"Join a circle to see it here.":"Try another search or category.",mine?"Discover circles":"Clear filters",()->{search="";category="All";privacy="All";if(mine)mode="Discover";showDirectoryLoaded();});return 0;}
        LinearLayout table=surface(list,20,0,0);table.setClipToOutline(true);
        for(int i=0;i<filtered.size();i++){
            JSONObject g=filtered.get(i);LinearLayout r=row();r.setPadding(dp(10),0,dp(10),0);r.setMinimumHeight(dp(78));r.setBackground(ripple(Color.TRANSPARENT,0,0));
            String url=str(g,"logo_url");if(url.isEmpty())url=str(g,"banner_url");r.addView(icon(str(g,"name"),url,!NativeCircleApi.isPrivate(g),str(g,"category"),49),new LinearLayout.LayoutParams(dp(49),dp(49)));hgap(r,10);
            LinearLayout details=col();LinearLayout nameRow=row();TextView title=label(str(g,"name"),15,text,true);title.setMaxLines(1);title.setEllipsize(TextUtils.TruncateAt.END);nameRow.addView(title,new LinearLayout.LayoutParams(-2,-2));if(NativeCircleApi.isPrivate(g)){hgap(nameRow,4);nameRow.addView(new Glyph("lock",secondary),new LinearLayout.LayoutParams(dp(12),dp(12)));}add(details,nameRow);gap(details,3);
            int count=g.optInt("members_count");String cat=str(g,"category");TextView meta=label(formatCount(count)+" "+(count==1?"member":"members")+(cat.isEmpty()?"":" · "+cat),11,secondary,false);meta.setSingleLine();meta.setEllipsize(TextUtils.TruncateAt.END);add(details,meta);
            if(!str(g,"description").isEmpty()){gap(details,3);TextView d=label(str(g,"description"),11,secondary,false);d.setSingleLine();d.setEllipsize(TextUtils.TruncateAt.END);add(details,d);}
            weight(r,details);hgap(r,7);
            if(!isMember(g)&&!NativeCircleApi.isPrivate(g)){TextView join=button("Join",false,()->run(()->{service.join(cid(g));return true;},v->loadDirectory(),true));join.setMinWidth(dp(58));r.addView(join,new LinearLayout.LayoutParams(-2,dp(44)));join.setContentDescription("Join "+str(g,"name"));}
            else{if(isMember(g)){r.addView(label("Joined",11,secondary,false));hgap(r,3);}r.addView(new Glyph("chevron",secondary),new LinearLayout.LayoutParams(dp(15),dp(15)));}
            click(r,()->openFromDirectory(cid(g)));r.setContentDescription("Open "+str(g,"name"));add(table,r);if(i<filtered.size()-1)lineInset(table,69);
        }
        return filtered.size();
    }
    private String formatCount(int n){return n>=10000?String.format(Locale.US,"%.0fK",n/1000f):n>=1000?String.format(Locale.US,"%.1fK",n/1000f):String.valueOf(n);}
    private int[] categoryTone(String category){String c=category.toLowerCase(Locale.ROOT);int type=Arrays.asList("technology","science","education").contains(c)?1:Arrays.asList("gaming","music").contains(c)?2:Arrays.asList("art","lifestyle").contains(c)?3:Arrays.asList("sports","health").contains(c)?4:Arrays.asList("travel","business").contains(c)?5:0;
        int[][] light={{0xffe9eaed,0xff53565f},{0xffe1edfc,0xff336ba9},{0xffede5f9,0xff8050b2},{0xfff7e2e7,0xffb34c68},{0xffdfefe5,0xff3a8660},{0xfff6e8d2,0xffaf7426}};int[][] night={{0xff323337,0xffd1d3d8},{0xff263952,0xffa1c9ff},{0xff3b2c51,0xffd7b7ff},{0xff482e3b,0xfff6b1c5},{0xff253e33,0xff96d8b1},{0xff443727,0xfff0c786}};return (dark?night:light)[type];}
    private View icon(String name,String url,boolean publicMedia,String category,int size){
        int[] color=categoryTone(category);int radius=size<=40?size/2:size<=49?13:16;FrameLayout frame=new FrameLayout(a);frame.setBackground(shape(color[0],radius,0));frame.setClipToOutline(true);TextView fallback=label(name.isEmpty()?"C":name.substring(0,1).toUpperCase(Locale.ROOT),size>=59?28:size>=49?22:15,color[1],true);fallback.setGravity(Gravity.CENTER);frame.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
        if(publicMedia&&!url.isEmpty()){ImageView im=new ImageView(a);im.setScaleType(ImageView.ScaleType.CENTER_CROP);frame.addView(im,new FrameLayout.LayoutParams(-1,-1));loadImage(im,url);}return frame;
    }
    private void loadImage(ImageView im,String url){
        int g=generation;String u=viewer;try{mediaIo.execute(()->{try{
            URL target=new URL(url),base=new URL(SupabaseApi.BASE);if(!"https".equals(target.getProtocol())||!target.getHost().equals(base.getHost())||!target.getPath().startsWith("/storage/v1/object/public/"))return;
            HttpURLConnection c=(HttpURLConnection)target.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(8000);
            byte[] bytes;try{if(c.getResponseCode()!=200)return;try(InputStream in=c.getInputStream()){bytes=read(in,10*1024*1024);}}finally{c.disconnect();}
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);if(o.outWidth<=0||o.outHeight<=0)return;o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/800);o.inJustDecodeBounds=false;Bitmap bm=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);a.runOnUiThread(()->{if(active(g,u)&&bm!=null)im.setImageBitmap(bm);});
        }catch(Exception ignored){}});}catch(Exception ignored){}
    }
    private void loadPrivateImage(ImageView im,JSONObject post){
        int g=generation;String u=viewer;try{mediaIo.execute(()->{try{
            if(u==null||!u.equals(api.userId()))return;
            String signed=service.signedMedia(post);
            if(!u.equals(api.userId()))return;
            HttpURLConnection c=(HttpURLConnection)new URL(signed).openConnection();c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-store");c.setConnectTimeout(6000);c.setReadTimeout(10000);
            byte[] bytes;try{if(c.getResponseCode()!=200)throw new IOException("Private attachment unavailable");try(InputStream in=c.getInputStream()){bytes=read(in,15*1024*1024);}}finally{c.disconnect();}
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>50000000L)throw new IOException("Attachment too large or invalid");
            o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/800);o.inJustDecodeBounds=false;Bitmap bm=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)&&bm!=null)im.setImageBitmap(bm);});
        }catch(Exception ignored){a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)){im.setContentDescription("Private attachment unavailable");if(im.getParent() instanceof LinearLayout){LinearLayout parent=(LinearLayout)im.getParent();int idx=parent.indexOfChild(im);parent.removeView(im);parent.addView(label("Private attachment unavailable. Refresh to retry.",13,secondary,false),idx);}}});}});}catch(Exception ignored){}
    }
    private void renderFeed(LinearLayout list,JSONArray posts){list.removeAllViews();int count=0;for(int i=0;i<posts.length();i++){JSONObject p=posts.optJSONObject(i);JSONObject g=null;for(JSONObject candidate:directory)if(cid(candidate).equals(str(p,"group_id"))){g=candidate;break;}if(g==null||!match(search,str(p,"caption"),str(g,"name"),person(p.optJSONObject("profiles"))))continue;renderPost(list,g,p,this::loadDirectory);count++;}if(count==0)empty(list,mode.equals("Saved")?"No saved posts":"No circle updates","Discover circles or open an existing circle to find conversations.","Explore circles",()->changeMode("Discover"));}
    private void inside(String circle){
        selectedCircle=circle;loading("",this::backToDirectory,()->inside(circle));
        run(()->{JSONObject g=service.group(circle);Map<String,String> rr=service.roles();JSONArray posts=service.posts(circle);Set<String> bm=service.bookmarks();return new Object[]{g,rr,posts,bm};},v->{roles=(Map<String,String>)v[1];bookmarks=(Set<String>)v[3];showInside((JSONObject)v[0],(JSONArray)v[2]);},false);
    }
    private void circleMenu(View anchor,JSONObject g){String c=cid(g);PopupMenu menu=new PopupMenu(a,anchor);if(owner(g)){menu.getMenu().add(0,1,0,"Manage circle");menu.getMenu().add(0,2,1,"Invite friends");}
        if(isMember(g)&&!owner(g))menu.getMenu().add(0,3,2,"Leave circle");menu.getMenu().add(0,4,3,"Refresh circle");menu.setOnMenuItemClickListener(item->{if(item.getItemId()==1)manage(g);else if(item.getItemId()==2)invite(g);else if(item.getItemId()==3)confirm("Leave "+str(g,"name")+"?","You may lose access to private posts.",()->run(()->{service.leave(c);return true;},v->backToDirectory(),true));else inside(c);return true;});menu.show();}
    private LinearLayout sectionHead(String title,String subtitle){LinearLayout r=row();r.setMinimumHeight(dp(44));LinearLayout copy=col();add(copy,heading(title,17));if(!subtitle.isEmpty()){gap(copy,3);add(copy,label(subtitle,12,secondary,false));}weight(r,copy);return r;}
    private void showInside(JSONObject g,JSONArray posts){
        String c=cid(g);LinearLayout p=layout("",this::backToDirectory,null);backBar("Circles",this::backToDirectory);
        LinearLayout more=iconButton("more","Circle options",text,()->{});more.setOnClickListener(v->circleMenu(more,g));toolbar.addView(more,new LinearLayout.LayoutParams(dp(44),dp(44)));
        final String[] tab={"Posts"},filter={"All posts"},order={"Newest"},q={""},mediaFilter={"All"};final boolean[] find={false};final int[] memberCount={g.optInt("members_count")};
        int totalPinned=0;for(int i=0;i<posts.length();i++)if(posts.optJSONObject(i).optBoolean("is_pinned"))totalPinned++;final int pinned=totalPinned;
        LinearLayout hero=surface(p,21,0,0);hero.setClipToOutline(true);
        if(!NativeCircleApi.isPrivate(g)&&!str(g,"banner_url").isEmpty()){ImageView banner=new ImageView(a);banner.setScaleType(ImageView.ScaleType.CENTER_CROP);banner.setBackgroundColor(control);hero.addView(banner,new LinearLayout.LayoutParams(-1,dp(100)));loadImage(banner,str(g,"banner_url"));}
        LinearLayout heroBody=col();heroBody.setPadding(dp(12),dp(12),dp(12),0);add(hero,heroBody);
        LinearLayout r=row();r.addView(icon(str(g,"name"),str(g,"logo_url"),!NativeCircleApi.isPrivate(g),str(g,"category"),59),new LinearLayout.LayoutParams(dp(59),dp(59)));hgap(r,12);
        LinearLayout t=col();TextView title=heading(str(g,"name"),24);title.setMaxLines(2);add(t,title);gap(t,5);LinearLayout meta=row();meta.addView(new Glyph(NativeCircleApi.isPrivate(g)?"lock":"globe",secondary),new LinearLayout.LayoutParams(dp(13),dp(13)));hgap(meta,5);meta.addView(label((NativeCircleApi.isPrivate(g)?"Private":"Public")+" · "+(str(g,"category").isEmpty()?"General":str(g,"category")),12,secondary,false));add(t,meta);weight(r,t);add(heroBody,r);
        if(!str(g,"description").isEmpty()){gap(heroBody,9);add(heroBody,label(str(g,"description"),13,text,false));}
        if(owner(g)){gap(heroBody,8);LinearLayout actionRow=row();actionRow.addView(pill("settings","Manage",false,()->manage(g)));hgap(actionRow,7);actionRow.addView(pill("userplus","Invite",true,()->invite(g)));add(heroBody,actionRow);}
        else if(!isMember(g)&&!NativeCircleApi.isPrivate(g)){gap(heroBody,8);heroBody.addView(pill("userplus","Join circle",true,()->run(()->{service.join(c);return true;},v->inside(c),true)));}
        else if(!isMember(g)){gap(heroBody,8);add(heroBody,label("Invitation required",12,secondary,false));}
        gap(heroBody,7);sep(heroBody);LinearLayout stats=row();add(heroBody,stats);
        LinearLayout tabsContainer=col(),content=col();gap(p,10);add(p,tabsContainer);gap(p,9);add(p,content);
        final Runnable[] refreshContent={null};final JSONArray[] memberRows={null};final boolean[] memberLoading={false};
        Runnable refreshTabs=()->{tabsContainer.removeAllViews();add(tabsContainer,segments(new String[]{"Posts","Media","Members","About"},tab[0],value->{tab[0]=value;refreshContent[0].run();}));};
        Runnable refreshStats=()->{stats.removeAllViews();stat(stats,memberCount[0],"Members",()->{tab[0]="Members";refreshContent[0].run();});verticalSep(stats);stat(stats,posts.length(),"Posts",()->{tab[0]="Posts";filter[0]="All posts";refreshContent[0].run();});verticalSep(stats);stat(stats,pinned,"Pinned",()->{tab[0]="Posts";filter[0]="Pinned";refreshContent[0].run();});};
        refreshContent[0]=()->{
            refreshTabs.run();content.removeAllViews();
            if(tab[0].equals("Posts")){
                if(isMember(g)){LinearLayout composer=surface(content,18,12,10);LinearLayout inputRow=row();JSONObject ownProfile=null;for(int i=0;i<posts.length();i++){JSONObject item=posts.optJSONObject(i);if(viewer.equals(str(item,"user_id"))){ownProfile=item.optJSONObject("profiles");break;}}
                    inputRow.addView(icon(ownProfile==null?"You":person(ownProfile),str(ownProfile,"avatar_url"),true,"General",40),new LinearLayout.LayoutParams(dp(40),dp(40)));hgap(inputRow,10);TextView input=label("Write something to this Circle...",14,secondary,false);input.setGravity(Gravity.CENTER_VERTICAL);input.setPadding(dp(14),0,dp(10),0);input.setBackground(ripple(control,12,0));input.setMinHeight(dp(40));input.setSingleLine(true);input.setEllipsize(TextUtils.TruncateAt.END);click(input,()->composer(g));inputRow.addView(input,new LinearLayout.LayoutParams(0,dp(40),1));add(composer,inputRow);gap(composer,10);sep(composer);LinearLayout tools=row();
                    weight(tools,inlineAction("image","Photo/Video",0xff00aa79,()->{if(NativeCircleApi.isPrivate(g)&&!NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY)composer(g);else composer(g,true,false);}));
                    weight(tools,inlineAction("smile","Feeling",0xffff9517,()->composer(g,false,true)));add(composer,tools);gap(content,9);}
                LinearLayout tools=row();LinearLayout filterChips=chips(new String[]{"All posts","Pinned ("+pinned+")","Saved"},filter[0].equals("Pinned")?"Pinned ("+pinned+")":filter[0],f->{filter[0]=f.startsWith("Pinned")?"Pinned":f;refreshContent[0].run();});weight(tools,filterChips);
                LinearLayout sortControl=row();sortControl.setGravity(Gravity.CENTER_VERTICAL);sortControl.setPadding(dp(8),0,dp(6),0);sortControl.setBackground(ripple(glass,11,edge));TextView sortLabel=label(order[0],11,text,false);sortLabel.setSingleLine();sortLabel.setEllipsize(TextUtils.TruncateAt.END);sortControl.addView(sortLabel,new LinearLayout.LayoutParams(0,-2,1));hgap(sortControl,2);sortControl.addView(new Glyph("down",text),new LinearLayout.LayoutParams(dp(13),dp(13)));sortControl.setContentDescription("Sort posts: "+order[0]);click(sortControl,()->{PopupMenu menu=new PopupMenu(a,sortControl);for(String option:new String[]{"Newest","Trending","Most liked","Most discussed"})menu.getMenu().add(option);menu.setOnMenuItemClickListener(item->{order[0]=item.getTitle().toString();refreshContent[0].run();return true;});menu.show();});tools.addView(sortControl,new LinearLayout.LayoutParams(dp(77),dp(44)));hgap(tools,4);
                tools.addView(iconButton(find[0]?"x":"search",find[0]?"Close post search":"Search posts",text,()->{find[0]=!find[0];if(!find[0])q[0]="";refreshContent[0].run();}),new LinearLayout.LayoutParams(dp(44),dp(44)));add(content,tools);gap(content,7);
                LinearLayout feedList=col();
                if(find[0]){EditText query=searchField(content,"Search circle posts",q[0]);gap(content,7);watch(query,s->{q[0]=s;renderInsidePosts(feedList,g,posts,filter[0],order[0],q[0]);});}
                add(content,feedList);renderInsidePosts(feedList,g,posts,filter[0],order[0],q[0]);
            }else if(tab[0].equals("Media")){
                LinearLayout head=sectionHead("Media gallery",mediaCount(posts)+" items");head.addView(chips(new String[]{"All","Photos","Videos"},mediaFilter[0],value->{mediaFilter[0]=value;refreshContent[0].run();}));add(content,head);gap(content,5);renderGallery(content,g,posts,mediaFilter[0]);
            }else if(tab[0].equals("Members")){
                LinearLayout head=sectionHead("Member directory",memberCount[0]+" members");if(owner(g))head.addView(pill("settings","Manage",false,()->manage(g)));add(content,head);gap(content,7);
                if(memberRows[0]!=null)renderMemberList(content,g,memberRows[0],false);
                else{empty(content,"Loading members…","");if(!memberLoading[0]){memberLoading[0]=true;run(()->service.members(c),members->{memberLoading[0]=false;memberRows[0]=members;memberCount[0]=Math.max(memberCount[0],members.length());refreshStats.run();if(tab[0].equals("Members"))refreshContent[0].run();},false);}}
            }else{
                LinearLayout card=surface(content,18,14,14);add(card,heading("About "+str(g,"name"),17));gap(card,8);add(card,label(str(g,"description").isEmpty()?"No description has been added.":str(g,"description"),14,secondary,false));gap(card,9);
                aboutRow(card,"Category",str(g,"category"));aboutRow(card,"Privacy setting",NativeCircleApi.isPrivate(g)?"Private":"Public");aboutRow(card,"Created",str(g,"created_at").length()>=10?str(g,"created_at").substring(0,10):"Unknown");aboutRow(card,"Members",String.valueOf(memberCount[0]));aboutRow(card,"Posts",String.valueOf(posts.length()));
            }
        };
        refreshStats.run();refreshContent[0].run();
    }
    private void stat(LinearLayout parent,int count,String name,Runnable action){LinearLayout r=row();r.setGravity(Gravity.CENTER);r.setMinimumHeight(dp(44));r.addView(label(formatCount(count),11,text,true));hgap(r,5);r.addView(label(name,11,secondary,false));click(r,action);weight(parent,r);}
    private void verticalSep(LinearLayout row){View v=new View(a);v.setBackgroundColor(line);row.addView(v,new LinearLayout.LayoutParams(dp(1),dp(44)));}
    private LinearLayout inlineAction(String icon,String title,int color,Runnable action){LinearLayout r=row();r.setGravity(Gravity.CENTER);r.setMinimumHeight(dp(44));r.addView(new Glyph(icon,color),new LinearLayout.LayoutParams(dp(16),dp(16)));hgap(r,6);r.addView(label(title,12,secondary,false));r.setBackground(ripple(Color.TRANSPARENT,9,0));r.setContentDescription(title);click(r,action);return r;}
    private void aboutRow(LinearLayout parent,String key,String value){sep(parent);LinearLayout r=row();r.setMinimumHeight(dp(44));weight(r,label(key,13,secondary,false));r.addView(label(value,13,text,true));add(parent,r);}
    private void renderInsidePosts(LinearLayout list,JSONObject g,JSONArray posts,String filter,String order,String q){
        list.removeAllViews();ArrayList<JSONObject> rows=new ArrayList<>();for(int i=0;i<posts.length();i++){JSONObject x=posts.optJSONObject(i);if(filter.equals("Pinned")&&!x.optBoolean("is_pinned"))continue;if(filter.equals("Saved")&&!bookmarks.contains(str(x,"id")))continue;if(!match(q,str(x,"caption"),person(x.optJSONObject("profiles")),str(x.optJSONObject("profiles"),"username")))continue;rows.add(x);}
        Collections.sort(rows,(x,y)->{int pin=Boolean.compare(y.optBoolean("is_pinned"),x.optBoolean("is_pinned"));if(pin!=0&&filter.equals("All posts"))return pin;if(order.equals("Most liked"))return Integer.compare(y.optInt("likes_count"),x.optInt("likes_count"));if(order.equals("Most discussed"))return Integer.compare(y.optInt("comments_count"),x.optInt("comments_count"));if(order.equals("Trending"))return Integer.compare(y.optInt("likes_count")+2*y.optInt("comments_count"),x.optInt("likes_count")+2*x.optInt("comments_count"));return str(y,"created_at").compareTo(str(x,"created_at"));});
        if(rows.isEmpty())empty(list,"No matching posts",filter.equals("Saved")?"Save a post from its menu to find it here.":"Try another filter or share a new post.");for(JSONObject row:rows)renderPost(list,g,row,()->inside(cid(g)));
    }
    private int mediaCount(JSONArray posts){int n=0;for(int i=0;i<posts.length();i++)if(!str(posts.optJSONObject(i),"media_url").isEmpty())n++;return n;}
    private boolean displayImage(JSONObject g,JSONObject post){String value=str(post,"media_url");boolean secure=NativeCircleApi.privateReference(value);return "image".equals(str(post,"media_type"))&&!value.isEmpty()&&(!secure||NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY)&&(!NativeCircleApi.isPrivate(g)||secure);}
    private void renderGallery(LinearLayout p,JSONObject g,JSONArray posts,String filter){ArrayList<JSONObject> media=new ArrayList<>();for(int i=0;i<posts.length();i++){JSONObject x=posts.optJSONObject(i);if(str(x,"media_url").isEmpty())continue;if(filter.equals("Photos")&&!"image".equals(str(x,"media_type")))continue;if(filter.equals("Videos")&&!"video".equals(str(x,"media_type")))continue;media.add(x);}
        if(media.isEmpty()){empty(p,"No media yet","Photos and videos from circle posts appear here.");return;}
        LinearLayout gallery=surface(p,17,5,5);int size=Math.max(75,Math.round((a.getResources().getDisplayMetrics().widthPixels/a.getResources().getDisplayMetrics().density-48)/3));
        for(int i=0;i<media.size();i+=3){LinearLayout r=row();for(int j=0;j<3;j++){if(j>0)hgap(r,5);if(i+j>=media.size()){View blank=new View(a);r.addView(blank,new LinearLayout.LayoutParams(0,dp(size),1));continue;}
            JSONObject post=media.get(i+j);FrameLayout tile=new FrameLayout(a);tile.setBackground(shape(control,10,0));tile.setClipToOutline(true);if(displayImage(g,post)){ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.CENTER_CROP);tile.addView(image,new FrameLayout.LayoutParams(-1,-1));if(NativeCircleApi.privateReference(str(post,"media_url")))loadPrivateImage(image,post);else loadImage(image,str(post,"media_url"));click(tile,()->openMedia(g,post));}else{TextView text=label("video".equals(str(post,"media_type"))?"Video":"Unavailable",11,secondary,false);text.setGravity(Gravity.CENTER);tile.addView(text,new FrameLayout.LayoutParams(-1,-1));tile.setContentDescription("Attachment not available in native preview");}
            r.addView(tile,new LinearLayout.LayoutParams(0,dp(size),1));}add(gallery,r);if(i+3<media.size())gap(gallery,5);}
    }
    private void openMedia(JSONObject g,JSONObject post){if(!displayImage(g,post))return;ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(Color.BLACK);LinearLayout outer=col();outer.addView(image,new LinearLayout.LayoutParams(-1,dp(350)));if(imageDialog!=null)imageDialog.dismiss();AlertDialog d=new AlertDialog.Builder(a).setView(outer).setPositiveButton("Close",null).create();imageDialog=d;d.setOnDismissListener(v->{if(imageDialog==d)imageDialog=null;});d.show();if(NativeCircleApi.privateReference(str(post,"media_url")))loadPrivateImage(image,post);else loadImage(image,str(post,"media_url"));}
    private String timeAgo(String value){try{String normalized=value.replaceFirst(" ","T").replaceFirst("\\.[0-9]+(?=Z|[+-]|$)","");if(normalized.endsWith("Z"))normalized=normalized.substring(0,normalized.length()-1)+"+0000";normalized=normalized.replaceFirst("([+-][0-9]{2}):([0-9]{2})$","$1$2");if(normalized.matches(".*[+-][0-9]{2}$"))normalized+="00";java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",Locale.US);Date d=fmt.parse(normalized);if(d!=null){long minutes=Math.max(0,(System.currentTimeMillis()-d.getTime())/60000);if(minutes<1)return "just now";if(minutes<60)return minutes+"m ago";if(minutes<1440)return minutes/60+"h ago";if(minutes<10080)return minutes/1440+"d ago";}}catch(Exception ignored){}return value.length()>=10?value.substring(0,10):"";}
    private void postMenu(View anchor,JSONObject g,JSONObject post,Runnable reload){String c=cid(g),pid=str(post,"id");boolean saved=bookmarks.contains(pid);PopupMenu menu=new PopupMenu(a,anchor);
        if(owner(g))menu.getMenu().add(0,1,0,post.optBoolean("is_pinned")?"Unpin post":"Pin post");menu.getMenu().add(0,2,1,saved?"Remove saved post":"Save post");menu.getMenu().add(0,3,2,"Open circle");if(owner(g)||viewer.equals(str(post,"user_id")))menu.getMenu().add(0,4,3,"Delete post");
        menu.setOnMenuItemClickListener(i->{switch(i.getItemId()){case 1:run(()->{service.pin(c,pid,!post.optBoolean("is_pinned"));return true;},v->reload.run(),true);break;case 2:run(()->{service.bookmark(c,pid,!saved);return true;},v->reload.run(),true);break;case 3:openFromDirectory(c);break;case 4:confirm("Delete post?","This permanently removes the circle post.",()->run(()->{service.removePost(c,pid);return true;},v->reload.run(),true));break;}return true;});menu.show();}
    private void renderPost(LinearLayout p,JSONObject g,JSONObject post,Runnable reload){
        String c=cid(g),pid=str(post,"id");if(post.optBoolean("is_pinned")){LinearLayout pinned=row();pinned.setPadding(dp(7),0,0,dp(5));pinned.addView(new Glyph("pin",secondary),new LinearLayout.LayoutParams(dp(13),dp(13)));hgap(pinned,5);pinned.addView(label("Pinned",11,secondary,true));add(p,pinned);}
        LinearLayout card=surface(p,18,13,10);LinearLayout header=row();JSONObject profile=post.optJSONObject("profiles");header.addView(icon(person(profile),str(profile,"avatar_url"),true,"General",40),new LinearLayout.LayoutParams(dp(40),dp(40)));hgap(header,10);
        LinearLayout copy=col();TextView who=label(person(profile),14,text,true);who.setSingleLine();who.setEllipsize(TextUtils.TruncateAt.END);add(copy,who);gap(copy,4);TextView meta=label("posted in "+str(g,"name")+" · "+timeAgo(str(post,"created_at")),11,secondary,false);meta.setSingleLine();meta.setEllipsize(TextUtils.TruncateAt.END);add(copy,meta);weight(header,copy);LinearLayout more=row();more.setGravity(Gravity.CENTER);more.addView(new Glyph("more",secondary),new LinearLayout.LayoutParams(dp(17),dp(17)));more.setContentDescription("Post options");click(more,()->postMenu(more,g,post,reload));header.addView(more,new LinearLayout.LayoutParams(dp(44),dp(44)));add(card,header);
        if(!str(post,"caption").isEmpty()){gap(card,7);TextView caption=label(str(post,"caption"),14,text,false);caption.setLineSpacing(dp(2),1);add(card,caption);}
        if(!str(post,"media_url").isEmpty()){
            gap(card,8);
            if(displayImage(g,post)){ImageView im=new ImageView(a);im.setScaleType(ImageView.ScaleType.FIT_CENTER);im.setBackground(shape(control,11,0));im.setClipToOutline(true);card.addView(im,new LinearLayout.LayoutParams(-1,dp(190)));if(NativeCircleApi.privateReference(str(post,"media_url")))loadPrivateImage(im,post);else loadImage(im,str(post,"media_url"));click(im,()->openMedia(g,post));}
            else add(card,label(NativeCircleApi.isPrivate(g)?"Private attachment unavailable in this preview.":"Video attachment — not available in this preview",13,secondary,false));
        }
        int likes=post.optInt("likes_count"),comments=post.optInt("comments_count");if(likes>0||comments>0){gap(card,7);LinearLayout stats=row();weight(stats,label(likes>0?likes+" "+(likes==1?"like":"likes"):"",11,secondary,false));stats.addView(label(comments>0?comments+" "+(comments==1?"comment":"comments"):"",11,secondary,false));add(card,stats);}
        gap(card,7);sep(card);LinearLayout actions=row();
        weight(actions,inlineAction("heart","Like",secondary,()->run(()->{boolean was=service.liked(c,pid);service.like(c,pid,!was);return true;},v->reload.run(),true)));
        weight(actions,inlineAction("comment","Comment",secondary,()->{if(embeddedHost!=null){LinearLayout target=embeddedHost;if(!start())return;directoryHost=target;comments(g,post,this::backToDirectory);}else comments(g,post,reload);}));
        weight(actions,inlineAction("bookmark",bookmarks.contains(pid)?"Saved":"Save",bookmarks.contains(pid)?tint:secondary,()->run(()->{service.bookmark(c,pid,!bookmarks.contains(pid));return true;},v->reload.run(),true)));add(card,actions);gap(p,9);
    }
    private void comments(JSONObject g,JSONObject p,Runnable returnTo){String c=cid(g),pid=str(p,"id");loading("Comments",returnTo,()->comments(g,p,returnTo));run(()->service.comments(c,pid),rows->{LinearLayout screen=layout("Comments",returnTo,()->comments(g,p,returnTo));for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);LinearLayout card=inset(screen);add(card,label(person(r.optJSONObject("profiles")),16,text,true));add(card,label(str(r,"content"),15,text,false));}if(rows.length()==0)empty(screen,"No comments yet","Start the conversation.");EditText input=field("Write a comment","",2000,true);add(screen,input);gap(screen,8);add(screen,button("Post comment",true,()->{String value=input.getText().toString();run(()->{service.comment(c,pid,value);return true;},v->comments(g,p,returnTo),true);}));},false);}
    private void members(JSONObject g,boolean manage){
        String c=cid(g);Runnable back=manage?()->manage(g):()->inside(c);loading("Members",back,()->members(g,manage));
        run(()->service.members(c),rows->{LinearLayout p=layout("Member directory",back,()->members(g,manage));add(p,label(rows.length()+" members",12,secondary,false));gap(p,9);renderMemberList(p,g,rows,manage);},false);
    }
    private void renderMemberList(LinearLayout parent,JSONObject g,JSONArray rows,boolean manage){
        String c=cid(g);EditText input=searchField(parent,"Search members","");gap(parent,8);LinearLayout chipsGroup=col(),list=col();add(parent,chipsGroup);gap(parent,7);add(parent,list);
        final String[] role={"All roles"},q={""};Runnable render=()->{
            list.removeAllViews();ArrayList<JSONObject> filtered=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject m=rows.optJSONObject(i),profile=m.optJSONObject("profiles");boolean own=NativeCircleApi.owner(g,str(m,"user_id"));String r=own?"Owner":str(m,"role");
                if(role[0].equals("Owners")&&!own||role[0].equals("Moderators")&&!r.equals("moderator")||role[0].equals("Members")&&!r.equals("member"))continue;if(!match(q[0],person(profile),str(profile,"username")))continue;filtered.add(m);}
            Collections.sort(filtered,(x,y)->Boolean.compare(NativeCircleApi.owner(g,str(y,"user_id")),NativeCircleApi.owner(g,str(x,"user_id"))));
            if(filtered.isEmpty()){empty(list,"No members found","Try another search or role filter.");return;}
            LinearLayout table=surface(list,18,0,0);for(int i=0;i<filtered.size();i++){JSONObject m=filtered.get(i),profile=m.optJSONObject("profiles");boolean own=NativeCircleApi.owner(g,str(m,"user_id"));String r=own?"Owner":str(m,"role");LinearLayout item=row();item.setPadding(dp(12),dp(9),dp(12),dp(9));item.setMinimumHeight(dp(65));item.addView(icon(person(profile),str(profile,"avatar_url"),true,"General",42),new LinearLayout.LayoutParams(dp(42),dp(42)));hgap(item,10);
                LinearLayout details=col();TextView name=label(person(profile),14,text,true);name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);add(details,name);gap(details,4);TextView username=label("@"+(str(profile,"username").isEmpty()?"member":str(profile,"username")),11,secondary,false);username.setSingleLine();username.setEllipsize(TextUtils.TruncateAt.END);add(details,username);weight(item,details);
                item.addView(label(r.isEmpty()?"Member":r.substring(0,1).toUpperCase(Locale.ROOT)+r.substring(1),11,secondary,false));if(manage&&!own&&owner(g)){hgap(item,7);LinearLayout more=iconButton("more","Manage member",secondary,()->{});more.setOnClickListener(v->{PopupMenu menu=new PopupMenu(a,more);menu.getMenu().add(0,1,0,"Change role");menu.getMenu().add(0,2,1,"Remove member");menu.setOnMenuItemClickListener(mi->{if(mi.getItemId()==1)new AlertDialog.Builder(a).setTitle("Member role").setItems(new String[]{"member","moderator","admin"},(d,n)->run(()->{service.setRole(c,str(m,"id"),new String[]{"member","moderator","admin"}[n]);return true;},v2->members(g,true),true)).setNegativeButton("Cancel",null).show();else confirm("Remove this member?","They will lose membership.",()->run(()->{service.removeMember(c,str(m,"id"));return true;},v2->members(g,true),true));return true;});menu.show();});item.addView(more,new LinearLayout.LayoutParams(dp(44),dp(44)));}
                add(table,item);if(i<filtered.size()-1)lineInset(table,64);
            }
        };
        final Runnable[] addChips={null};addChips[0]=()->{chipsGroup.removeAllViews();add(chipsGroup,chips(new String[]{"All roles","Owners","Moderators","Members"},role[0],v->{role[0]=v;addChips[0].run();render.run();}));};addChips[0].run();watch(input,v->{q[0]=v;render.run();});render.run();
    }
    private void manage(JSONObject g){if(!owner(g)){toast("Only the owner can manage a circle.");return;}String c=cid(g);LinearLayout p=layout("Manage circle",()->inside(c),()->inside(c));LinearLayout form=inset(p);EditText name=field("Circle name",str(g,"name"),50,false),desc=field("Description",str(g,"description"),200,true);add(form,name);gap(form,8);add(form,desc);gap(form,8);Spinner cat=choice(NativeCircleApi.CATEGORIES,str(g,"category"),s->{});add(form,cat);gap(form,6);add(form,label("Visibility: "+str(g,"privacy")+". Privacy changes are disabled in native preview while legacy public media is being secured.",13,secondary,false));gap(form,10);add(form,button("Save details",true,()->{String n=name.getText().toString(),d=desc.getText().toString(),category=(String)cat.getSelectedItem();run(()->{service.updateDetails(c,n,d,category);return true;},v->inside(c),true);}));
        LinearLayout tools=inset(p);add(tools,button("Manage members and roles",false,()->members(g,true)));gap(tools,7);add(tools,button("Invite friends",false,()->invite(g)));gap(tools,7);add(tools,button("Repair owner membership",false,()->run(()->{service.repairOwnerMembership(c);return true;},v->toast("Owner membership confirmed."),true)));
    }
    private void invite(JSONObject g){if(!NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED&&NativeCircleApi.isPrivate(g)){toast("Private invitations require the staged membership update.");return;}String c=cid(g);loading("Invite",()->inside(c),()->invite(g));run(()->service.eligibleFriends(c),friends->{LinearLayout p=layout("Invite friends",()->inside(c),()->invite(g));if(friends.length()==0){empty(p,"No eligible friends","Existing members and pending invitees are excluded.");return;}EditText input=field("Search friends","",100,false);add(p,input);gap(p,8);LinearLayout list=col();add(p,list);Consumer<String> render=q->{list.removeAllViews();for(int i=0;i<friends.length();i++){JSONObject f=friends.optJSONObject(i);if(!match(q,person(f),str(f,"username")))continue;LinearLayout row=inset(list);add(row,label(person(f),16,text,true));add(row,button("Invite",false,()->confirm("Invite "+person(f)+"?","They will receive a circle invitation.",()->run(()->{service.invite(c,str(f,"id"));return true;},v->invite(g),true))));}};watch(input,render);render.accept("");},false);}
    private LinearLayout formRow(LinearLayout form,String title,View value){LinearLayout row=row();row.setMinimumHeight(dp(51));TextView text=label(title,14,this.text,true);row.addView(text,new LinearLayout.LayoutParams(dp(91),-2));row.addView(value,new LinearLayout.LayoutParams(0,-2,1));add(form,row);return row;}
    private void newCircle(){
        clearPhotos();LinearLayout p=layout("",this::backToDirectory,null);toolbar.removeAllViews();toolbar.setVisibility(View.VISIBLE);
        toolbar.addView(iconButton("x","Cancel creating circle",text,this::backToDirectory),new LinearLayout.LayoutParams(dp(44),dp(44)));TextView title=heading("New circle",17);title.setGravity(Gravity.CENTER);toolbar.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));TextView create=button("Create",false,()->{});toolbar.addView(create,new LinearLayout.LayoutParams(dp(68),dp(44)));
        if(dialog!=null&&dialog.getWindow()!=null){Window w=dialog.getWindow();w.setGravity(Gravity.BOTTOM);w.setLayout(-1,Math.round(a.getResources().getDisplayMetrics().heightPixels*.92f));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.42f);}
        LinearLayout visuals=col();FrameLayout visualFrame=new FrameLayout(a);visualFrame.setMinimumHeight(dp(141));LinearLayout coverBox=col();coverBox.setGravity(Gravity.CENTER);coverBox.setBackground(ripple(control,16,0));coverBox.addView(new Glyph("image",secondary),new LinearLayout.LayoutParams(dp(26),dp(26)));gap(coverBox,5);coverLabel=label("Add cover",12,secondary,true);coverBox.addView(coverLabel);FrameLayout.LayoutParams coverParams=new FrameLayout.LayoutParams(-1,dp(112),Gravity.TOP);visualFrame.addView(coverBox,coverParams);coverBox.setContentDescription("Choose cover image");click(coverBox,()->pick("cover"));
        coverPreview=new ImageView(a);coverPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);coverPreview.setBackground(shape(control,16,0));coverPreview.setClipToOutline(true);coverPreview.setVisibility(View.GONE);visualFrame.addView(coverPreview,coverParams);click(coverPreview,()->pick("cover"));
        FrameLayout logoBox=new FrameLayout(a);logoBox.setBackground(shape(card,16,edge));logoBox.setClipToOutline(true);LinearLayout logoPlaceholder=col();logoPlaceholder.setGravity(Gravity.CENTER);logoPlaceholder.addView(new Glyph("camera",secondary),new LinearLayout.LayoutParams(dp(23),dp(23)));logoLabel=label("Add icon",10,secondary,false);logoPlaceholder.addView(logoLabel);logoBox.addView(logoPlaceholder,new FrameLayout.LayoutParams(-1,-1));logoPreview=new ImageView(a);logoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);logoPreview.setVisibility(View.GONE);logoBox.addView(logoPreview,new FrameLayout.LayoutParams(-1,-1));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(63),dp(63),Gravity.LEFT|Gravity.BOTTOM);lp.leftMargin=dp(12);visualFrame.addView(logoBox,lp);logoBox.setContentDescription("Choose circle icon");click(logoBox,()->pick("logo"));add(visuals,visualFrame);LinearLayout imageNote=row();hgap(imageNote,82);weight(imageNote,label("Cover and icon are optional",11,secondary,false));TextView clear=label("Clear",12,tint,true);clear.setMinimumHeight(dp(44));clear.setGravity(Gravity.CENTER);click(clear,()->{logo=null;cover=null;logoLabel.setText("Add icon");coverLabel.setText("Add cover");logoPreview.setVisibility(View.GONE);coverPreview.setVisibility(View.GONE);});imageNote.addView(clear,new LinearLayout.LayoutParams(dp(52),dp(44)));add(visuals,imageNote);add(p,visuals);
        add(p,label("Circle details",12,secondary,true));gap(p,6);LinearLayout f=surface(p,16,12,0);EditText name=field("Circle name","",50,false),desc=field("Optional","",200,true);name.setBackgroundColor(Color.TRANSPARENT);desc.setBackgroundColor(Color.TRANSPARENT);desc.setMinLines(2);formRow(f,"Name",name);sep(f);formRow(f,"Description",desc);sep(f);Spinner cat=choice(NativeCircleApi.CATEGORIES,"General",s->{});formRow(f,"Category",cat);gap(p,13);
        add(p,label("Visibility",12,secondary,true));gap(p,6);LinearLayout visibility=surface(p,16,12,0);String[] priv={"Public"};final Runnable[] renderVisibility={null};renderVisibility[0]=()->{visibility.removeAllViews();String[] values=NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED?new String[]{"Public","Private"}:new String[]{"Public"};for(int i=0;i<values.length;i++){String value=values[i];LinearLayout option=row();option.setMinimumHeight(dp(57));option.addView(new Glyph(value.equals("Public")?"globe":"lock",secondary),new LinearLayout.LayoutParams(dp(20),dp(20)));hgap(option,10);LinearLayout info=col();add(info,label(value,14,text,true));gap(info,4);add(info,label(value.equals("Public")?"People can discover and join":"Join by invitation",11,secondary,false));weight(option,info);if(priv[0].equals(value))option.addView(new Glyph("check",tint),new LinearLayout.LayoutParams(dp(19),dp(19)));option.setContentDescription(value+" visibility");option.setSelected(priv[0].equals(value));click(option,()->{priv[0]=value;if(value.equals("Private")){logo=null;cover=null;logoPreview.setVisibility(View.GONE);coverPreview.setVisibility(View.GONE);logoLabel.setText("Add icon");coverLabel.setText("Add cover");}visuals.setVisibility(value.equals("Private")?View.GONE:View.VISIBLE);renderVisibility[0].run();});add(visibility,option);if(i<values.length-1)sep(visibility);}};renderVisibility[0].run();
        if(!NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED){gap(p,7);add(p,label("Private circles will be available after the membership update.",12,secondary,false));}
        create.setEnabled(false);create.setAlpha(.5f);watch(name,v->{boolean ok=!v.trim().isEmpty();create.setEnabled(ok);create.setAlpha(ok?1f:.5f);});create.setOnClickListener(v->{if(busy)return;String n=name.getText().toString(),d=desc.getText().toString(),catValue=(String)cat.getSelectedItem(),pr=priv[0].toLowerCase(Locale.ROOT);NativeCircleApi.Photo l=logo,b=cover;run(()->service.create(n,d,catValue,pr,l,b),created->{clearPhotos();if(created.warning!=null)toast(created.warning);inside(cid(created.circle));},true);});
    }
    private void composer(JSONObject g){composer(g,false,false);}
    private void composer(JSONObject g,boolean choosePhoto,boolean chooseFeeling){
        clearPhotos();String c=cid(g);LinearLayout p=layout("",()->inside(c),null);backBar("Cancel",()->inside(c));TextView title=heading("New post",17);toolbar.addView(title,new LinearLayout.LayoutParams(-2,-2));hgap(toolbar,8);TextView publish=button("Post",true,()->{});toolbar.addView(publish,new LinearLayout.LayoutParams(-2,dp(44)));
        LinearLayout card=surface(p,18,13,12);add(card,label("Post to "+str(g,"name"),12,secondary,true));gap(card,8);EditText input=field("What's on your mind?","",5000,true);input.setBackgroundColor(Color.TRANSPARENT);add(card,input);
        final String[] feeling={""};TextView feelingLabel=label("",12,secondary,false);add(card,feelingLabel);
        Runnable choose=()->new AlertDialog.Builder(a).setTitle("Feeling").setItems(new String[]{"😊 Happy","😢 Sad","😡 Angry","🤩 Excited","😴 Tired","🥳 Celebrating","🤔 Thinking","❤️ Loved","None"},(d,index)->{feeling[0]=index==8?"":new String[]{"😊 Happy","😢 Sad","😡 Angry","🤩 Excited","😴 Tired","🥳 Celebrating","🤔 Thinking","❤️ Loved"}[index];feelingLabel.setText(feeling[0].isEmpty()?"":"Feeling "+feeling[0]);}).show();
        boolean canPhoto=!NativeCircleApi.isPrivate(g)||NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY;
        if(canPhoto){postPreview=new ImageView(a);postPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);postPreview.setBackground(shape(control,11,0));postPreview.setVisibility(View.GONE);card.addView(postPreview,new LinearLayout.LayoutParams(-1,dp(180)));postPhotoLabel=label("No photo selected",12,secondary,false);add(card,postPhotoLabel);TextView clear=label("Remove photo",12,tint,true);clear.setMinHeight(dp(44));clear.setGravity(Gravity.CENTER_VERTICAL);click(clear,()->{postPhoto=null;postPhotoLabel.setText("No photo selected");postPreview.setVisibility(View.GONE);});add(card,clear);}
        sep(card);LinearLayout tools=row();if(canPhoto)weight(tools,inlineAction("image","Photo/Video",0xff00aa79,()->pick("post")));weight(tools,inlineAction("smile","Feeling",0xffff9517,choose));add(card,tools);
        if(NativeCircleApi.isPrivate(g)){gap(p,8);add(p,label(NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY?"Photos use members-only private storage.":"Private circle posts are text-only until secure storage is deployed.",12,secondary,false));}
        publish.setOnClickListener(v->{if(busy)return;String s=input.getText().toString().trim();if(!feeling[0].isEmpty())s=s.isEmpty()?feeling[0]:s+" — "+feeling[0];final String caption=s;NativeCircleApi.Photo photo=postPhoto;run(()->{service.publish(c,caption,photo);return true;},done->{clearPhotos();inside(c);},true);});
        if(choosePhoto&&canPhoto)pick("post");else if(chooseFeeling)choose.run();
    }
    private void pick(String type){pendingPick=type;photoUser=viewer;pickerGeneration=generation;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("image/*");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{a.startActivityForResult(intent,PICKER);}catch(Exception ex){pendingPick=null;error(ex);}}
    boolean handleActivityResult(int request,int result,Intent data){
        if(request!=PICKER)return false;String purpose=pendingPick,u=photoUser;int g=pickerGeneration;pendingPick=null;photoUser=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||purpose==null||!active(g,u))return true;
        Uri uri=data.getData();String mime=a.getContentResolver().getType(uri);if(!Arrays.asList("image/jpeg","image/png","image/webp").contains(mime)){toast("Choose JPG, PNG or WebP.");return true;}
        // Decode bounds before accepting; bounded read and no persistent URI grant.
        run(()->{byte[] bytes;try(InputStream in=a.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot read image");bytes=read(in,15*1024*1024);}NativeCircleApi.Photo photo=new NativeCircleApi.Photo(bytes,mime);photo.validate();BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);if(opt.outWidth<=0||opt.outHeight<=0||(long)opt.outWidth*opt.outHeight>50000000L)throw new IOException("Choose a valid image under 50 megapixels.");return photo;},photo->{if("logo".equals(purpose)){logo=photo;logoLabel.setText("Logo selected");preview(logoPreview,photo);}else if("cover".equals(purpose)){cover=photo;coverLabel.setText("Cover selected");preview(coverPreview,photo);}else{postPhoto=photo;postPhotoLabel.setText("Photo selected");preview(postPreview,photo);}},true);return true;
    }
    private void preview(ImageView image,NativeCircleApi.Photo photo){if(image==null||photo==null)return;BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(photo.data,0,photo.data.length,o);o.inSampleSize=Math.max(1,Math.max(o.outWidth,o.outHeight)/450);o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(photo.data,0,photo.data.length,o);if(b!=null){image.setImageBitmap(b);image.setVisibility(View.VISIBLE);}}
    private static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Image exceeds size limit.");out.write(buf,0,n);}return out.toByteArray();}
    /** Small native vector strokes modeled on the reference Lucide line icons. */
    private final class Glyph extends View {
        private final String name;private final int color;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(String name,int color){super(a);this.name=name;this.color=color;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        private void lines(Canvas c,float... points){Path p=new Path();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);c.drawPath(p,paint);}
        private void oval(Canvas c,float l,float t,float r,float b){c.drawOval(l,t,r,b,paint);}
        private void rect(Canvas c,float l,float t,float r,float b,float radius){c.drawRoundRect(l,t,r,b,radius,radius,paint);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float size=Math.min(getWidth(),getHeight()),scale=size/24f;c.save();c.translate((getWidth()-size)/2f,(getHeight()-size)/2f);c.scale(scale,scale);
            paint.setColor(color);paint.setStrokeWidth(1.8f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
            switch(name){
                case "search":c.drawCircle(10.5f,10.5f,6.6f,paint);lines(c,15.3f,15.3f,21,21);break;
                case "plus":lines(c,12,5,12,19);lines(c,5,12,19,12);break;
                case "x":lines(c,6,6,18,18);lines(c,6,18,18,6);break;
                case "back":lines(c,10,5,3,12,10,19);lines(c,4,12,21,12);break;
                case "chevron":lines(c,9,5,15.5f,12,9,19);break;
                case "down":lines(c,6,9,12,15,18,9);break;
                case "more":paint.setStyle(Paint.Style.FILL);for(int j=5;j<=19;j+=7)c.drawCircle(12,j,1.5f,paint);break;
                case "lock":rect(c,5,10,19,21,2.2f);c.drawArc(8,3,16,12,180,180,false,paint);lines(c,8,7,8,10);lines(c,16,7,16,10);break;
                case "globe":c.drawCircle(12,12,9,paint);oval(c,8,3,16,21);lines(c,3,12,21,12);break;
                case "filter":lines(c,4,6,20,6);lines(c,4,12,20,12);lines(c,4,18,20,18);paint.setStrokeWidth(3.5f);lines(c,9,3.7f,9,8.3f);lines(c,16,9.7f,16,14.3f);lines(c,8,15.7f,8,20.3f);break;
                case "mail":rect(c,3,5,21,19,2);lines(c,4,6,12,13,20,6);break;
                case "refresh":c.drawArc(4,4,20,20,30,285,false,paint);lines(c,20,4,20,11,13,11);break;
                case "settings":c.drawCircle(12,12,7,paint);c.drawCircle(12,12,2.8f,paint);for(int j=0;j<8;j++){c.save();c.rotate(j*45,12,12);lines(c,12,2,12,5);c.restore();}break;
                case "userplus":c.drawCircle(9,7,3.5f,paint);c.drawArc(2,13,16,25,180,180,false,paint);lines(c,19,7,19,15);lines(c,15,11,23,11);break;
                case "image":rect(c,3,3,21,21,2);c.drawCircle(8,8,1.5f,paint);lines(c,4,18,10,12,14,16,17,13,20,16);break;
                case "camera":rect(c,3,7,21,20,2);lines(c,7,7,9,4,15,4,17,7);c.drawCircle(12,13,4,paint);break;
                case "smile":c.drawCircle(12,12,9,paint);c.drawArc(7,8,17,17,15,150,false,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(9,9,1,paint);c.drawCircle(15,9,1,paint);break;
                case "check":lines(c,4,12,9,17,20,6);break;
                case "heart":{Path p=new Path();p.moveTo(12,21);p.cubicTo(8,17,2.5f,13,2.5f,8);p.cubicTo(2.5f,3.5f,8,2,12,7);p.cubicTo(16,2,21.5f,3.5f,21.5f,8);p.cubicTo(21.5f,13,16,17,12,21);c.drawPath(p,paint);break;}
                case "comment":{Path p=new Path();p.moveTo(20,16);p.cubicTo(17,20,9,21,6,17);p.lineTo(3,20);p.lineTo(4.5f,15);p.cubicTo(1,9,5,4,12,4);p.cubicTo(20,4,23,10,20,16);c.drawPath(p,paint);break;}
                case "bookmark":lines(c,6,21,6,4,18,4,18,21,12,16,6,21);break;
                case "pin":lines(c,8,3,16,3,15,8,19,13,19,15,5,15,5,13,9,8,8,3);lines(c,12,15,12,22);break;
                default:c.drawCircle(12,12,7,paint);break;
            }
            c.restore();
        }
    }
}
