package app.prangon.android;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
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
    private final boolean dark;private final int bg,card,text,secondary,line,tint,soft;
    private Dialog dialog;private LinearLayout root,toolbar,body;private String viewer;private volatile int generation;
    private boolean closed,busy;private Runnable back,refresh;
    private String selectedCircle,mode="Discover",search="",category="All",privacy="All",sort="Newest";
    private List<JSONObject> directory=new ArrayList<>();private Map<String,String> roles=new HashMap<>();private Set<String> bookmarks=new HashSet<>();
    private JSONArray invites=new JSONArray();private String pendingPick,photoUser;private int pickerGeneration;
    private NativeCircleApi.Photo logo,cover,postPhoto;private TextView logoLabel,coverLabel,postPhotoLabel;
    private interface Consumer<T>{void accept(T t);}private interface Work<T>{T run()throws Exception;}private interface Result<T>{void done(T result)throws Exception;}
    NativeCircles(Activity activity,SupabaseApi api,Executor executor){
        a=activity;this.api=api;service=new NativeCircleApi(api);io=executor;dark=(a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff121216:0xfff7f6f5;card=dark?0xff202024:0xffffffff;text=dark?0xfff8f8fb:0xff252226;
        secondary=dark?0xffb2b2bd:0xff756e75;line=dark?0xff343239:0xffe8e3e2;tint=dark?0xffff8794:0xffd52b43;soft=dark?0xff42242d:0xffffe7ea;
    }
    void showDirectory(){if(!start())return;mode="Discover";search="";category="All";privacy="All";sort="Newest";loadDirectory();}
    void openCircle(String id){if(!start())return;inside(NativeCircleApi.id(id));}
    boolean start(){
        if(closed||a.isFinishing()||!api.signedIn())return false;
        dismiss();viewer=api.userId();dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar){
            @Override public void onBackPressed(){if(!busy){if(back!=null)back.run();else dismiss();}}
        };
        root=col();root.setBackgroundColor(bg);toolbar=row();toolbar.setPadding(dp(16),dp(6),dp(16),dp(6));toolbar.setBackgroundColor(bg);root.addView(toolbar);
        body=col();root.addView(body,new LinearLayout.LayoutParams(-1,0,1));dialog.setContentView(root);
        dialog.setOnDismissListener(d->{if(d==dialog){generation++;dialog=null;viewer=null;root=null;toolbar=null;body=null;busy=false;clearPhotos();directory.clear();roles.clear();bookmarks.clear();invites=new JSONArray();}});
        dialog.show();Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.setStatusBarColor(bg);w.setNavigationBarColor(bg);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);if(Build.VERSION.SDK_INT>=30){w.setDecorFitsSystemWindows(false);WindowInsetsController bars=w.getInsetsController();if(bars!=null)bars.setSystemBarsAppearance(dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);root.setOnApplyWindowInsetsListener((v,i)->{Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(in.left,in.top,in.right,in.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();}else if(!dark){w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));}}
        return true;
    }
    private void dismiss(){generation++;Dialog d=dialog;dialog=null;if(d!=null)d.dismiss();viewer=null;root=null;toolbar=null;body=null;busy=false;clearPhotos();}
    private void clearPhotos(){logo=null;cover=null;postPhoto=null;pendingPick=null;photoUser=null;logoLabel=null;coverLabel=null;postPhotoLabel=null;}
    void clear(){dismiss();directory.clear();roles.clear();bookmarks.clear();invites=new JSONArray();}
    void close(){closed=true;clear();mediaIo.shutdownNow();}
    private int dp(int v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(a);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    private GradientDrawable shape(int color,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    private void pad(LinearLayout l,int x,int y){l.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private void gap(LinearLayout l,int h){View v=new View(a);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
    private void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private LinearLayout inset(LinearLayout p){LinearLayout c=col();pad(c,14,12);c.setBackground(shape(card,18,0));add(p,c);gap(p,12);return c;}
    private TextView button(String s,boolean primary,Runnable fn){TextView b=label(s,15,primary?0xffffffff:tint,true);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(46));b.setPadding(dp(12),dp(9),dp(12),dp(9));b.setBackground(shape(primary?0xffd52b43:soft,12,0));b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->{if(!busy)fn.run();});return b;}
    private void actions(LinearLayout p,String left,Runnable l,String right,Runnable r){LinearLayout bar=row();weight(bar,button(left,false,l));View space=new View(a);bar.addView(space,new LinearLayout.LayoutParams(dp(8),1));weight(bar,button(right,true,r));add(p,bar);}
    private void sep(LinearLayout c){View v=new View(a);v.setBackgroundColor(line);c.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private LinearLayout layout(String title,Runnable previous,Runnable reload){generation++;back=previous;refresh=reload;toolbar.removeAllViews();TextView b=button(previous==null?"Close":"‹ Back",false,previous==null?this::dismiss:previous);toolbar.addView(b);View space=new View(a);toolbar.addView(space,new LinearLayout.LayoutParams(0,1,1));if(reload!=null)toolbar.addView(button("Refresh",false,reload));body.removeAllViews();ScrollView sv=new ScrollView(a);sv.setFillViewport(true);sv.setClipToPadding(false);LinearLayout c=col();pad(c,16,10);sv.addView(c,new ScrollView.LayoutParams(-1,-2));body.addView(sv,new LinearLayout.LayoutParams(-1,-1));add(c,label(title,33,text,true));gap(c,14);return c;}
    private boolean active(int g,String u){return !closed&&dialog!=null&&dialog.isShowing()&&!a.isFinishing()&&generation==g&&u!=null&&u.equals(viewer)&&u.equals(api.userId());}
    private void sessionLost(int g,String u){if(generation==g&&dialog!=null&&u!=null&&u.equals(viewer)&&!u.equals(api.userId())){clear();toast("Please sign in again.");}}
    private void error(Exception e){String s=e.getMessage();new AlertDialog.Builder(a).setTitle("Couldn't complete action").setMessage(s==null?"Please try again.":s).setPositiveButton("OK",null).show();}
    private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
    private <T> void run(Work<T> work,Result<T> done,boolean lock){int g=generation;String u=viewer;if(lock){if(busy)return;busy=true;}
        try{io.execute(()->{try{if(u==null||!u.equals(api.userId())){a.runOnUiThread(()->sessionLost(g,u));return;}T v=work.run();a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)){if(lock)busy=false;try{done.done(v);}catch(Exception e){error(e);}}});}catch(Exception e){a.runOnUiThread(()->{sessionLost(g,u);if(active(g,u)){if(lock)busy=false;error(e);}});}});}catch(RejectedExecutionException e){if(lock)busy=false;}
    }
    private void confirm(String title,String message,Runnable action){new AlertDialog.Builder(a).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,i)->action.run()).show();}
    private void empty(LinearLayout p,String title,String message){LinearLayout c=inset(p);add(c,label(title,17,text,true));gap(c,6);add(c,label(message,14,secondary,false));}
    private void loading(String title,Runnable prev,Runnable retry){LinearLayout p=layout(title,prev,retry);ProgressBar pb=new ProgressBar(a);p.addView(pb,new LinearLayout.LayoutParams(dp(38),dp(38)));gap(p,10);add(p,label("Loading…",15,secondary,false));}
    private EditText field(String hint,String initial,int max,boolean multi){EditText e=new EditText(a);e.setTextColor(text);e.setHintTextColor(secondary);e.setHint(hint);e.setText(initial);e.setTextSize(16);e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setBackground(shape(card,12,line));e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});if(multi){e.setMinLines(3);e.setGravity(Gravity.TOP);}else e.setSingleLine(true);return e;}
    private void watch(EditText e,Consumer<String> c){e.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int n,int f){}public void onTextChanged(CharSequence s,int st,int b,int n){c.accept(s.toString());}public void afterTextChanged(Editable s){}});}
    private Spinner choice(String[] options,String current,Consumer<String> changed){Spinner s=new Spinner(a);ArrayAdapter<String> x=new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,options);s.setAdapter(x);s.setSelection(Math.max(0,Arrays.asList(options).indexOf(current)));s.setContentDescription("Filter: "+current);s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long l){changed.accept(options[i]);}public void onNothingSelected(AdapterView<?> p){}});return s;}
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
    private void showDirectoryLoaded(){
        LinearLayout p=layout("Circles",null,this::loadDirectory);add(p,label("Find your people.",16,secondary,false));gap(p,12);add(p,button("+ New circle",true,this::newCircle));gap(p,12);
        LinearLayout tabs=row();tabs.setBackground(shape(card,13,0));for(String item:new String[]{"Discover","Yours","Updates","Saved"}){TextView b=button(item,false,()->{mode=item;search="";showDirectoryLoaded();});b.setBackground(shape(mode.equals(item)?soft:card,12,0));weight(tabs,b);}add(p,tabs);gap(p,12);
        if(invites.length()>0){LinearLayout n=inset(p);add(n,label("Invitations",17,text,true));for(int i=0;i<invites.length();i++){JSONObject inv=invites.optJSONObject(i);String iid=str(inv,"id"),g=str(inv,"circle_id");gap(n,9);add(n,label(!str(inv,"circle_name").isEmpty()?str(inv,"circle_name"):groupName(g).equals("Circle")?"Private circle invitation":groupName(g),15,text,true));actions(n,"Decline",()->confirm("Decline invitation?","This invitation will be marked declined.",()->run(()->{service.respond(iid,false);return true;},v->loadDirectory(),true)),"Accept",()->run(()->{if(!NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED)throw new SupabaseApi.ApiError(403,"Invitation acceptance requires the staged membership update.");service.respond(iid,true);return true;},v->loadDirectory(),true));}}
        EditText input=field(mode.equals("Discover")||mode.equals("Yours")?"Search circles":"Search posts",search,100,false);add(p,input);gap(p,8);
        LinearLayout list=col();
        if(mode.equals("Discover")||mode.equals("Yours")){
            LinearLayout filters=inset(p);add(filters,label("Category",12,secondary,true));ArrayList<String> cats=new ArrayList<>();cats.add("All");cats.addAll(Arrays.asList(NativeCircleApi.CATEGORIES));
            add(filters,choice(cats.toArray(new String[0]),category,s->{category=s;renderDirectory(list);}));
            LinearLayout r=row();weight(r,choice(new String[]{"All","Public","Private"},privacy,s->{privacy=s;renderDirectory(list);}));weight(r,choice(new String[]{"Newest","Popular","A–Z"},sort,s->{sort=s;renderDirectory(list);}));add(filters,r);
            add(p,list);watch(input,s->{search=s;renderDirectory(list);});renderDirectory(list);
        }else{
            add(p,list);add(list,label("Loading posts…",14,secondary,false));
            boolean saved=mode.equals("Saved");Set<String> ids=new LinkedHashSet<>();if(saved)ids.addAll(bookmarks);else for(JSONObject g:directory)if(isMember(g))ids.add(cid(g));
            run(()->service.feed(ids,saved),posts->{Runnable render=()->renderFeed(list,posts);watch(input,s->{search=s;render.run();});render.run();},false);
        }
    }
    private void renderDirectory(LinearLayout list){
        list.removeAllViews();ArrayList<JSONObject> filtered=new ArrayList<>();
        for(JSONObject g:directory){if(mode.equals("Yours")&&!isMember(g))continue;if(!category.equals("All")&&!category.equals(str(g,"category")))continue;if(!privacy.equals("All")&&!privacy.equalsIgnoreCase(str(g,"privacy")))continue;if(!match(search,str(g,"name"),str(g,"description"),str(g,"category")))continue;filtered.add(g);}
        if(sort.equals("Popular"))Collections.sort(filtered,(x,y)->Integer.compare(y.optInt("members_count"),x.optInt("members_count")));else if(sort.equals("A–Z"))Collections.sort(filtered,(x,y)->str(x,"name").compareToIgnoreCase(str(y,"name")));
        add(list,label(filtered.size()+" "+(filtered.size()==1?"circle":"circles"),13,secondary,true));gap(list,8);
        if(filtered.isEmpty()){empty(list,"No matching circles","Try another category or search.");return;}
        for(JSONObject g:filtered){
            LinearLayout c=inset(list);LinearLayout r=row();r.addView(icon(str(g,"name"),str(g,"logo_url"),!NativeCircleApi.isPrivate(g)),new LinearLayout.LayoutParams(dp(52),dp(52)));
            LinearLayout details=col();details.setPadding(dp(12),0,0,0);add(details,label(str(g,"name"),19,text,true));gap(details,4);add(details,label((NativeCircleApi.isPrivate(g)?"Private":"Public")+" · "+str(g,"category")+" · "+g.optInt("members_count")+" members",12,secondary,false));weight(r,details);add(c,r);
            if(!str(g,"description").isEmpty()){gap(c,8);add(c,label(str(g,"description"),14,secondary,false));}
            gap(c,10);if(isMember(g))actions(c,owner(g)?"Owner":"Joined",()->inside(cid(g)),"Open",()->inside(cid(g)));else if(!NativeCircleApi.isPrivate(g))actions(c,"Open",()->inside(cid(g)),"Join",()->run(()->{service.join(cid(g));return true;},v->loadDirectory(),true));else add(c,button("Invitation required",false,()->toast("Private circles require an invitation.")));
        }
    }
    private View icon(String name,String url,boolean publicMedia){
        FrameLayout frame=new FrameLayout(a);frame.setBackground(shape(soft,15,0));frame.setClipToOutline(true);TextView fallback=label(name.isEmpty()?"C":name.substring(0,1).toUpperCase(Locale.ROOT),22,tint,true);fallback.setGravity(Gravity.CENTER);frame.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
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
    private void renderFeed(LinearLayout list,JSONArray posts){list.removeAllViews();int count=0;for(int i=0;i<posts.length();i++){JSONObject p=posts.optJSONObject(i);JSONObject g=null;for(JSONObject candidate:directory)if(cid(candidate).equals(str(p,"group_id"))){g=candidate;break;}if(g==null||!match(search,str(p,"caption"),str(g,"name"),person(p.optJSONObject("profiles"))))continue;renderPost(list,g,p,this::loadDirectory);count++;}if(count==0)empty(list,"No matching posts","Join a circle or save a post to see it here.");}
    private void inside(String circle){
        selectedCircle=circle;loading("Circle",this::loadDirectory,()->inside(circle));
        run(()->{JSONObject g=service.group(circle);Map<String,String> rr=service.roles();JSONArray posts=service.posts(circle);Set<String> bm=service.bookmarks();return new Object[]{g,rr,posts,bm};},v->{roles=(Map<String,String>)v[1];bookmarks=(Set<String>)v[3];showInside((JSONObject)v[0],(JSONArray)v[2]);},false);
    }
    private void showInside(JSONObject g,JSONArray posts){
        String c=cid(g);LinearLayout p=layout(str(g,"name"),this::loadDirectory,()->inside(c));LinearLayout hero=inset(p);
        if(!NativeCircleApi.isPrivate(g)&&!str(g,"banner_url").isEmpty()){ImageView banner=new ImageView(a);banner.setScaleType(ImageView.ScaleType.CENTER_CROP);banner.setBackground(shape(soft,12,0));hero.addView(banner,new LinearLayout.LayoutParams(-1,dp(115)));loadImage(banner,str(g,"banner_url"));gap(hero,10);}
        LinearLayout r=row();r.addView(icon(str(g,"name"),str(g,"logo_url"),!NativeCircleApi.isPrivate(g)),new LinearLayout.LayoutParams(dp(62),dp(62)));LinearLayout t=col();pad(t,12,0);add(t,label((NativeCircleApi.isPrivate(g)?"Private circle":"Public circle"),17,text,true));add(t,label(str(g,"category")+" · "+g.optInt("members_count")+" members",13,secondary,false));weight(r,t);add(hero,r);gap(hero,8);add(hero,label(str(g,"description"),15,secondary,false));gap(hero,12);
        if(owner(g)){actions(hero,"Manage",()->manage(g),"Invite",()->invite(g));gap(hero,7);add(hero,button("Write a post",true,()->composer(g)));}
        else if(isMember(g))actions(hero,"Leave",()->confirm("Leave "+str(g,"name")+"?","You may lose access to private posts.",()->run(()->{service.leave(c);return true;},v->loadDirectory(),true)),"Write a post",()->composer(g));
        else if(!NativeCircleApi.isPrivate(g))add(hero,button("Join circle",true,()->run(()->{service.join(c);return true;},v->inside(c),true)));
        gap(hero,8);add(hero,button("Members & roles",false,()->members(g,false)));
        final String[] filter={"All posts"},order={"Newest"},q={""};LinearLayout f=inset(p);LinearLayout selectors=row();LinearLayout list=col();
        Runnable render=()->{list.removeAllViews();ArrayList<JSONObject> rows=new ArrayList<>();for(int i=0;i<posts.length();i++){JSONObject x=posts.optJSONObject(i);if(filter[0].equals("Pinned")&&!x.optBoolean("is_pinned"))continue;if(filter[0].equals("Saved")&&!bookmarks.contains(str(x,"id")))continue;if(filter[0].equals("Media")&&str(x,"media_url").isEmpty())continue;if(!match(q[0],str(x,"caption"),person(x.optJSONObject("profiles"))))continue;rows.add(x);}
            Collections.sort(rows,(x,y)->{int pin=Boolean.compare(y.optBoolean("is_pinned"),x.optBoolean("is_pinned"));if(pin!=0&&filter[0].equals("All posts"))return pin;if(order[0].equals("Most liked"))return Integer.compare(y.optInt("likes_count"),x.optInt("likes_count"));if(order[0].equals("Most discussed"))return Integer.compare(y.optInt("comments_count"),x.optInt("comments_count"));return str(y,"created_at").compareTo(str(x,"created_at"));});
            if(rows.isEmpty())empty(list,"No matching posts","Try another filter or write a post.");for(JSONObject x:rows)renderPost(list,g,x,()->inside(c));};
        weight(selectors,choice(new String[]{"All posts","Pinned","Saved","Media"},"All posts",s->{filter[0]=s;render.run();}));weight(selectors,choice(new String[]{"Newest","Most liked","Most discussed"},"Newest",s->{order[0]=s;render.run();}));add(f,selectors);EditText input=field("Search posts","",100,false);add(f,input);watch(input,s->{q[0]=s;render.run();});add(p,list);render.run();
    }
    private void renderPost(LinearLayout p,JSONObject g,JSONObject post,Runnable reload){
        String c=cid(g),pid=str(post,"id");LinearLayout card=inset(p);if(post.optBoolean("is_pinned"))add(card,label("Pinned",12,tint,true));
        add(card,label(person(post.optJSONObject("profiles")),17,text,true));add(card,label(str(g,"name")+" · "+str(post,"created_at").replace('T',' ').split("\\+")[0],11,secondary,false));gap(card,8);add(card,label(str(post,"caption"),16,text,false));
        if(!str(post,"media_url").isEmpty()){
            boolean privateMedia=NativeCircleApi.privateReference(str(post,"media_url"));
            if(privateMedia&&!NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY)add(card,label("Private media requires the staged storage update.",13,secondary,false));
            else if(NativeCircleApi.isPrivate(g)&&!privateMedia)add(card,label("Legacy private media is not loaded.",13,secondary,false));
            else if("image".equals(str(post,"media_type"))){ImageView im=new ImageView(a);im.setScaleType(ImageView.ScaleType.FIT_CENTER);im.setBackground(shape(soft,12,0));card.addView(im,new LinearLayout.LayoutParams(-1,dp(190)));if(privateMedia)loadPrivateImage(im,post);else loadImage(im,str(post,"media_url"));}
            else add(card,label("Video attachment — not available in this native preview",13,secondary,false));
        }
        gap(card,10);actions(card,post.optInt("likes_count")+" likes",()->run(()->service.liked(c,pid),was->confirm(was?"Remove like?":"Like this post?","Your reaction is visible to the circle audience.",()->run(()->{service.like(c,pid,!was);return true;},v->reload.run(),true)),false),post.optInt("comments_count")+" comments",()->comments(g,post,reload));gap(card,6);
        String save=bookmarks.contains(pid)?"Unsave":"Save";actions(card,save,()->run(()->{service.bookmark(c,pid,!bookmarks.contains(pid));return true;},v->reload.run(),true),"Open circle",()->inside(c));
        if(owner(g)||viewer.equals(str(post,"user_id"))){gap(card,6);if(owner(g))actions(card,post.optBoolean("is_pinned")?"Unpin":"Pin",()->run(()->{service.pin(c,pid,!post.optBoolean("is_pinned"));return true;},v->reload.run(),true),"Remove",()->confirm("Remove post?","This permanently removes the circle post.",()->run(()->{service.removePost(c,pid);return true;},v->reload.run(),true)));else add(card,button("Delete my post",false,()->confirm("Delete post?","This permanently removes your post.",()->run(()->{service.removePost(c,pid);return true;},v->reload.run(),true))));}
    }
    private void comments(JSONObject g,JSONObject p,Runnable returnTo){String c=cid(g),pid=str(p,"id");loading("Comments",returnTo,()->comments(g,p,returnTo));run(()->service.comments(c,pid),rows->{LinearLayout screen=layout("Comments",returnTo,()->comments(g,p,returnTo));for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);LinearLayout card=inset(screen);add(card,label(person(r.optJSONObject("profiles")),16,text,true));add(card,label(str(r,"content"),15,text,false));}if(rows.length()==0)empty(screen,"No comments yet","Start the conversation.");EditText input=field("Write a comment","",2000,true);add(screen,input);gap(screen,8);add(screen,button("Post comment",true,()->{String value=input.getText().toString();run(()->{service.comment(c,pid,value);return true;},v->comments(g,p,returnTo),true);}));},false);}
    private void members(JSONObject g,boolean manage){
        String c=cid(g);Runnable back=manage?()->manage(g):()->inside(c);loading("Members",back,()->members(g,manage));
        run(()->service.members(c),rows->{LinearLayout p=layout("Members",back,()->members(g,manage));EditText input=field("Search members","",100,false);add(p,input);gap(p,8);LinearLayout list=col();add(p,list);String[] roleFilter={"All"};String[] q={""};Runnable render=()->{list.removeAllViews();int count=0;for(int i=0;i<rows.length();i++){JSONObject m=rows.optJSONObject(i);JSONObject profile=m.optJSONObject("profiles");boolean own=NativeCircleApi.owner(g,str(m,"user_id"));String role=own?"Owner":str(m,"role");if(!roleFilter[0].equals("All")&&!roleFilter[0].equalsIgnoreCase(role))continue;if(!match(q[0],person(profile),str(profile,"username")))continue;LinearLayout item=inset(list);add(item,label(person(profile),17,text,true));add(item,label(role,13,secondary,false));if(manage&&!own&&owner(g)){gap(item,8);actions(item,"Change role",()->new AlertDialog.Builder(a).setTitle("Member role").setItems(new String[]{"member","moderator","admin"},(d,n)->run(()->{service.setRole(c,str(m,"id"),new String[]{"member","moderator","admin"}[n]);return true;},v->members(g,true),true)).setNegativeButton("Cancel",null).show(),"Remove",()->confirm("Remove this member?","They will lose membership.",()->run(()->{service.removeMember(c,str(m,"id"));return true;},v->members(g,true),true)));}count++;}if(count==0)empty(list,"No matching members","Try changing the search or role.");};
            Spinner roles=choice(new String[]{"All","Owner","Admin","Moderator","Member"},"All",s->{roleFilter[0]=s;render.run();});p.addView(roles,2);watch(input,s->{q[0]=s;render.run();});render.run();},false);
    }
    private void manage(JSONObject g){if(!owner(g)){toast("Only the owner can manage a circle.");return;}String c=cid(g);LinearLayout p=layout("Manage circle",()->inside(c),()->inside(c));LinearLayout form=inset(p);EditText name=field("Circle name",str(g,"name"),50,false),desc=field("Description",str(g,"description"),200,true);add(form,name);gap(form,8);add(form,desc);gap(form,8);Spinner cat=choice(NativeCircleApi.CATEGORIES,str(g,"category"),s->{});add(form,cat);gap(form,6);add(form,label("Visibility: "+str(g,"privacy")+". Privacy changes are disabled in native preview while legacy public media is being secured.",13,secondary,false));gap(form,10);add(form,button("Save details",true,()->{String n=name.getText().toString(),d=desc.getText().toString(),category=(String)cat.getSelectedItem();run(()->{service.updateDetails(c,n,d,category);return true;},v->inside(c),true);}));
        LinearLayout tools=inset(p);add(tools,button("Manage members and roles",false,()->members(g,true)));gap(tools,7);add(tools,button("Invite friends",false,()->invite(g)));gap(tools,7);add(tools,button("Repair owner membership",false,()->run(()->{service.repairOwnerMembership(c);return true;},v->toast("Owner membership confirmed."),true)));
    }
    private void invite(JSONObject g){if(!NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED&&NativeCircleApi.isPrivate(g)){toast("Private invitations require the staged membership update.");return;}String c=cid(g);loading("Invite",()->inside(c),()->invite(g));run(()->service.eligibleFriends(c),friends->{LinearLayout p=layout("Invite friends",()->inside(c),()->invite(g));if(friends.length()==0){empty(p,"No eligible friends","Existing members and pending invitees are excluded.");return;}EditText input=field("Search friends","",100,false);add(p,input);gap(p,8);LinearLayout list=col();add(p,list);Consumer<String> render=q->{list.removeAllViews();for(int i=0;i<friends.length();i++){JSONObject f=friends.optJSONObject(i);if(!match(q,person(f),str(f,"username")))continue;LinearLayout row=inset(list);add(row,label(person(f),16,text,true));add(row,button("Invite",false,()->confirm("Invite "+person(f)+"?","They will receive a circle invitation.",()->run(()->{service.invite(c,str(f,"id"));return true;},v->invite(g),true))));}};watch(input,render);render.accept("");},false);}
    private void newCircle(){clearPhotos();LinearLayout p=layout("New circle",this::loadDirectory,null);LinearLayout f=inset(p);EditText name=field("Circle name","",50,false),desc=field("Description (optional)","",200,true);add(f,name);gap(f,8);add(f,desc);gap(f,12);add(f,label("Category",13,secondary,true));Spinner cat=choice(NativeCircleApi.CATEGORIES,"General",s->{});add(f,cat);add(f,label("Visibility",13,secondary,true));
        LinearLayout visuals=col();Spinner priv=choice(NativeFeatures.CIRCLE_MEMBERSHIP_HARDENED?new String[]{"Public","Private"}:new String[]{"Public"},"Public",s->{if(s.equals("Private")){logo=null;cover=null;if(logoLabel!=null)logoLabel.setText("Logo not selected");if(coverLabel!=null)coverLabel.setText("Cover not selected");}visuals.setVisibility(s.equals("Private")?View.GONE:View.VISIBLE);});add(f,priv);add(f,label("Public circles are discoverable. Private circles are invitation-only. Logo and cover remain optional for public circles only.",13,secondary,false));gap(f,10);
        logoLabel=label("Logo not selected",13,secondary,false);coverLabel=label("Cover not selected",13,secondary,false);add(visuals,logoLabel);actions(visuals,"Clear logo",()->{logo=null;logoLabel.setText("Logo not selected");},"Choose logo",()->pick("logo"));gap(visuals,8);add(visuals,coverLabel);actions(visuals,"Clear cover",()->{cover=null;coverLabel.setText("Cover not selected");},"Choose cover",()->pick("cover"));add(f,visuals);gap(f,12);
        add(f,button("Create circle",true,()->{String n=name.getText().toString(),d=desc.getText().toString(),catValue=(String)cat.getSelectedItem(),pr=((String)priv.getSelectedItem()).toLowerCase(Locale.ROOT);NativeCircleApi.Photo l=logo,b=cover;run(()->service.create(n,d,catValue,pr,l,b),created->{clearPhotos();if(created.warning!=null)toast(created.warning);inside(cid(created.circle));},true);}));
    }
    private void composer(JSONObject g){clearPhotos();String c=cid(g);LinearLayout p=layout("New post",()->inside(c),null);LinearLayout card=inset(p);EditText input=field("What would you like to share?","",5000,true);add(card,input);if(!NativeCircleApi.isPrivate(g)||NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY){gap(card,9);postPhotoLabel=label("No photo selected",13,secondary,false);add(card,postPhotoLabel);actions(card,"Remove photo",()->{postPhoto=null;postPhotoLabel.setText("No photo selected");},"Choose photo",()->pick("post"));}if(NativeCircleApi.isPrivate(g))add(card,label(NativeFeatures.CIRCLE_PRIVATE_MEDIA_READY?"Photos use members-only private storage.":"Private circle posts are text-only until secure storage is deployed.",13,secondary,false));gap(card,12);add(card,button("Publish",true,()->{String s=input.getText().toString();NativeCircleApi.Photo photo=postPhoto;run(()->{service.publish(c,s,photo);return true;},v->{clearPhotos();inside(c);},true);}));}
    private void pick(String type){pendingPick=type;photoUser=viewer;pickerGeneration=generation;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("image/*");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{a.startActivityForResult(intent,PICKER);}catch(Exception ex){pendingPick=null;error(ex);}}
    boolean handleActivityResult(int request,int result,Intent data){
        if(request!=PICKER)return false;String purpose=pendingPick,u=photoUser;int g=pickerGeneration;pendingPick=null;photoUser=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null||purpose==null||!active(g,u))return true;
        Uri uri=data.getData();String mime=a.getContentResolver().getType(uri);if(!Arrays.asList("image/jpeg","image/png","image/webp").contains(mime)){toast("Choose JPG, PNG or WebP.");return true;}
        // Decode bounds before accepting; bounded read and no persistent URI grant.
        run(()->{byte[] bytes;try(InputStream in=a.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot read image");bytes=read(in,15*1024*1024);}NativeCircleApi.Photo photo=new NativeCircleApi.Photo(bytes,mime);photo.validate();BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);if(opt.outWidth<=0||opt.outHeight<=0||(long)opt.outWidth*opt.outHeight>50000000L)throw new IOException("Choose a valid image under 50 megapixels.");return photo;},photo->{if("logo".equals(purpose)){logo=photo;logoLabel.setText("Logo selected");}else if("cover".equals(purpose)){cover=photo;coverLabel.setText("Cover selected");}else{postPhoto=photo;postPhotoLabel.setText("Photo selected");}},true);return true;
    }
    private static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Image exceeds size limit.");out.write(buf,0,n);}return out.toByteArray();}
}
