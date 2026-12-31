package app.prangon.android;
import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Shared native full-screen destination, grouped rows and safe public avatars. */
final class NativeWorkspaceSurface {
    final Activity activity;final SupabaseApi api;final ExecutorService io;final NativeDesign design;
    private final ExecutorService images=Executors.newFixedThreadPool(2);
    final Handler handler=new Handler(Looper.getMainLooper());
    Dialog dialog;LinearLayout body;int generation;boolean closed;
    private final ArrayList<AlertDialog> transientDialogs=new ArrayList<>();
    private final android.util.LruCache<String,Bitmap> avatars=new android.util.LruCache<String,Bitmap>(4*1024*1024){@Override protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}};
    interface Work<T>{T execute()throws Exception;}
    interface Done<T>{void accept(T value)throws Exception;}
    interface Fail{void accept(Exception e);}
    NativeWorkspaceSurface(Activity activity,SupabaseApi api,ExecutorService io){this.activity=activity;this.api=api;this.io=io;design=new NativeDesign(activity);}
    int dp(float n){return design.dp(n);}
    LinearLayout col(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    void gap(LinearLayout l,int n){l.addView(new View(activity),new LinearLayout.LayoutParams(-1,dp(n)));}
    void hgap(LinearLayout l,int n){l.addView(new View(activity),new LinearLayout.LayoutParams(dp(n),1));}
    TextView text(String title,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(title);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(NativeDesign.font(activity,bold));return t;}
    TextView button(String title,boolean primary,Runnable action){TextView t=text(title,14,primary?Color.WHITE:design.ink,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(10),dp(12),dp(10));t.setMinHeight(dp(44));t.setBackground(design.ripple(primary?NativeDesign.ACCENT:design.soft,15));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->action.run());return t;}
    EditText field(String hint,String value,int length,boolean multi){EditText e=new EditText(activity);e.setHint(hint);e.setText(value);e.setTextSize(15);e.setTypeface(NativeDesign.font(activity,false));e.setTextColor(design.ink);e.setHintTextColor(design.muted);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});e.setSingleLine(!multi);if(multi){e.setMinLines(3);e.setGravity(Gravity.TOP);}e.setPadding(dp(13),dp(12),dp(13),dp(12));e.setMinimumHeight(dp(48));e.setBackground(design.shape(design.soft,13,0));return e;}
    Spinner choices(String[] options){Spinner s=new Spinner(activity);ArrayAdapter<String> a=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,options);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setMinimumHeight(dp(46));return s;}
    void section(LinearLayout parent,String name){gap(parent,8);TextView t=text(name,17,design.ink,true);t.setPadding(dp(3),dp(6),dp(3),dp(9));add(parent,t);}
    LinearLayout card(LinearLayout parent){LinearLayout c=col();c.setPadding(dp(14),dp(14),dp(14),dp(14));c.setBackground(design.shape(design.glass,16,design.line));add(parent,c);gap(parent,10);return c;}
    void line(LinearLayout parent){View v=new View(activity);v.setBackgroundColor(design.line);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    void menu(LinearLayout parent,String title,String detail,Runnable action){LinearLayout r=row();r.setPadding(dp(4),dp(10),dp(4),dp(10));LinearLayout c=col();add(c,text(title,15,design.ink,true));if(!detail.isEmpty()){gap(c,4);add(c,text(detail,13,design.muted,false));}r.addView(c,new LinearLayout.LayoutParams(0,-2,1));hgap(r,12);r.addView(text("›",24,design.muted,false));r.setMinimumHeight(dp(52));r.setBackground(design.ripple(design.glass,12));r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->action.run());add(parent,r);}
    void status(String title,String detail){LinearLayout c=card(body);add(c,text(title,17,design.ink,true));gap(c,7);add(c,text(detail,14,design.muted,false));}
    void busy(){if(body==null)return;body.removeAllViews();ProgressBar p=new ProgressBar(activity);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(36),dp(36));lp.gravity=Gravity.CENTER_HORIZONTAL;lp.topMargin=dp(28);body.addView(p,lp);gap(body,12);TextView t=text("Loading…",14,design.muted,false);t.setGravity(Gravity.CENTER);add(body,t);}
    void showError(Exception e,Runnable retry){if(body==null)return;body.removeAllViews();String message=e.getMessage();if(message==null||message.isEmpty())message="Please try again.";status("Couldn't complete this request",message);if(retry!=null)add(body,button("Retry",false,retry));}
    void toast(String message){Toast.makeText(activity,message==null?"Request failed.":message,Toast.LENGTH_LONG).show();}
    boolean alive(int g,String u){return !closed&&dialog!=null&&!activity.isFinishing()&&g==generation&&api.signedIn()&&u.equals(api.userId());}
    <T> void run(Work<T> work,Done<T> done,Fail fail){int g=generation;String u=api.userId();io.execute(()->{try{if(!u.equals(api.userId()))return;T value=work.execute();activity.runOnUiThread(()->{if(alive(g,u))try{done.accept(value);}catch(Exception e){if(fail!=null)fail.accept(e);else toast(e.getMessage());}});}catch(Exception e){activity.runOnUiThread(()->{if(alive(g,u)){if(fail!=null)fail.accept(e);else toast(e.getMessage());}});}});}
    void open(String title,boolean secure,Runnable back){
        if(closed||activity.isFinishing()||!api.signedIn())return;
        generation++;dismiss();Dialog next=new Dialog(activity,android.R.style.Theme_Material_NoActionBar);dialog=next;
        LinearLayout root=col();root.setBackgroundColor(design.bg);
        LinearLayout toolbar=row();toolbar.setPadding(dp(14),dp(8),dp(14),dp(10));TextView previous=button("‹",false,()->{if(back==null)clear();else back.run();});previous.setContentDescription("Back");toolbar.addView(previous,new LinearLayout.LayoutParams(dp(48),dp(46)));hgap(toolbar,12);toolbar.addView(text(title,21,design.ink,true),new LinearLayout.LayoutParams(0,-2,1));add(root,toolbar);
        ScrollView sc=new ScrollView(activity);sc.setVerticalScrollBarEnabled(false);body=col();body.setPadding(dp(14),dp(7),dp(14),dp(24));sc.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));next.setContentView(root);next.setOnCancelListener(d->{if(dialog==next){if(back!=null)back.run();else clear();}});
        next.setOnDismissListener(d->{if(dialog==next){dialog=null;body=null;generation++;}});
        next.show();Window window=next.getWindow();if(window!=null){window.setLayout(-1,-1);if(secure)window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);window.setStatusBarColor(design.bg);window.setNavigationBarColor(design.bg);window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if(Build.VERSION.SDK_INT>=30){window.setDecorFitsSystemWindows(false);WindowInsetsController controller=window.getInsetsController();if(controller!=null)controller.setSystemBarsAppearance(design.dark?0:WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                root.setOnApplyWindowInsetsListener((v,i)->{Insets safe=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();
            }else if(!design.dark)window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        }
    }
    void track(AlertDialog d,boolean secure){transientDialogs.add(d);if(secure&&d.getWindow()!=null)d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.setOnDismissListener(v->transientDialogs.remove(d));}
    private void dismiss(){for(AlertDialog d:new ArrayList<>(transientDialogs))d.dismiss();transientDialogs.clear();Dialog old=dialog;dialog=null;if(old!=null)old.dismiss();}
    void clear(){generation++;dismiss();body=null;avatars.evictAll();}
    void close(){closed=true;clear();images.shutdownNow();}
    void watch(EditText e,Runnable action){e.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int c){action.run();}public void afterTextChanged(Editable x){}});}
    void personRow(LinearLayout parent,JSONObject profile,String subtitle,Runnable action){LinearLayout r=row();r.setPadding(dp(4),dp(8),dp(4),dp(8));r.addView(avatar(profile,49),new LinearLayout.LayoutParams(dp(49),dp(49)));hgap(r,11);LinearLayout words=col();add(words,text(NativeAdminApi.name(profile)+(profile.optBoolean("is_verified")?"  ✓":""),15,design.ink,true));gap(words,5);add(words,text("@"+NativeAdminApi.s(profile,"username")+(subtitle.isEmpty()?"":" · "+subtitle),12,design.muted,false));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));hgap(r,6);r.addView(text("›",23,design.muted,false));r.setMinimumHeight(dp(64));r.setBackground(design.ripple(design.glass,11));r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->action.run());add(parent,r);line(parent);}
    View avatar(JSONObject p,int size){FrameLayout f=new FrameLayout(activity);f.setBackground(design.shape(design.soft,size,0));f.setClipToOutline(true);String n=NativeAdminApi.name(p);TextView t=text(n.substring(0,1).toUpperCase(Locale.ROOT),Math.max(15,size/3),design.muted,true);t.setGravity(Gravity.CENTER);f.addView(t,new FrameLayout.LayoutParams(-1,-1));String raw=NativeAdminApi.s(p,"avatar_url");if(!raw.isEmpty()){ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.CENTER_CROP);f.addView(image,new FrameLayout.LayoutParams(-1,-1));loadAvatar(image,raw);}return f;}
    private void loadAvatar(ImageView image,String raw){
        String user=api.userId(),key=user+"|"+raw;int g=generation;Bitmap cached=avatars.get(key);if(cached!=null){image.setImageBitmap(cached);return;}
        View.OnAttachStateChangeListener attach=new View.OnAttachStateChangeListener(){ViewTreeObserver.OnPreDrawListener pending;
            public void onViewAttachedToWindow(View v){if(pending!=null)return;pending=()->{if(!alive(g,user)){remove();return true;}Rect visible=new Rect();if(image.getGlobalVisibleRect(visible)&&visible.height()>0){remove();image.removeOnAttachStateChangeListener(this);download(image,raw,key,g,user);}return true;};image.getViewTreeObserver().addOnPreDrawListener(pending);}
            void remove(){if(pending!=null&&image.getViewTreeObserver().isAlive())image.getViewTreeObserver().removeOnPreDrawListener(pending);pending=null;}
            public void onViewDetachedFromWindow(View v){remove();}
        };image.addOnAttachStateChangeListener(attach);if(image.isAttachedToWindow())attach.onViewAttachedToWindow(image);
    }
    private void download(ImageView image,String raw,String key,int g,String user){images.execute(()->{try{
        URL u=new URL(raw),base=new URL(SupabaseApi.BASE);if(!"https".equalsIgnoreCase(u.getProtocol())||!(base.getHost().equals(u.getHost())||"res.cloudinary.com".equals(u.getHost())))return;
        if(base.getHost().equals(u.getHost())&&!u.getPath().startsWith("/storage/v1/object/public/avatars/"))return;
        HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);byte[] bytes;try{if(c.getResponseCode()!=200)return;try(InputStream in=c.getInputStream()){bytes=read(in,5*1024*1024);}}finally{c.disconnect();}
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>400)o.inSampleSize*=2;o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);activity.runOnUiThread(()->{if(b!=null&&alive(g,user)&&image.isAttachedToWindow()){avatars.put(key,b);image.setImageBitmap(b);}});
    }catch(Exception ignored){}});}
    static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];for(int n;(n=in.read(buffer))!=-1;){if(out.size()+n>max)throw new IOException("File exceeds supported size.");out.write(buffer,0,n);}return out.toByteArray();}
}
