package app.prangon.android;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import java.util.concurrent.*;
import android.webkit.MimeTypeMap;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.URLUtil;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The React/Vite application is packaged inside this APK. Only its synthetic
 * secure asset origin can render in the WebView. HTTPS API requests connect
 * directly to Supabase; external pages open in the user's browser.
 */
public final class NativeActivity extends Activity {
    static final String ASSET_HOST="appassets.androidplatform.net";
    static final String LOCAL="https://"+ASSET_HOST;
    static final String SITE_HOST="prangon.lovable.app";
    private static final int REQUEST_FILES=42, REQUEST_CAMERA_CAPTURE=43;
    private static final int MEDIA_PERMISSION_BASE=0x4600,MEDIA_PERMISSION_COUNT=512;
    private static final java.util.concurrent.atomic.AtomicInteger MEDIA_PERMISSION_SEQUENCE=new java.util.concurrent.atomic.AtomicInteger();
    private static final class PendingMedia {
        final PermissionRequest request; final String pageUrl,actor; final long authEpoch,gesture;
        final String[] resources; final LinkedHashSet<String> missing; final int code;
        PendingMedia(PermissionRequest request,String pageUrl,String actor,long authEpoch,long gesture,String[] resources,LinkedHashSet<String> missing,int code){
            this.request=request;this.pageUrl=pageUrl;this.actor=actor;this.authEpoch=authEpoch;this.gesture=gesture;
            this.resources=resources;this.missing=missing;this.code=code;
        }
    }
    private WebView web;
    private PendingMedia pendingMedia;
    private final java.util.Set<PermissionRequest> cancelledMedia=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<PermissionRequest,Boolean>());
    private ValueCallback<Uri[]> pendingFiles;
    private Uri captureUri;
    private File captureFile;
    private Intent pendingCameraIntent;
    private ArrayList<String> pendingPickerTypes;
    private boolean pendingPickerMultiple;
    private FrameLayout root;
    private final android.os.Handler startupHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private View startupPanel; private boolean startupComplete,documentCommitted,rendererGone;
    private SupabaseApi api; private NativePushController push; private HybridBridge bridge;
    private final ExecutorService nativeIo=Executors.newSingleThreadExecutor();
    private String pendingNotification,pendingRecipient; private long lastGesture;
    private String lastLocalUrl=LOCAL+"/";

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        api=NativeSession.get(this);push=new NativePushController(this,api,nativeIo);rememberNotification(getIntent());
        if(Build.VERSION.SDK_INT>=30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(0xfff9f7f6);
        getWindow().setNavigationBarColor(0xfff9f7f6);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        root=new FrameLayout(this);root.setBackgroundColor(0xfff9f7f6);
        setContentView(root);
        try{web=new WebView(this);web.setBackgroundColor(0xfff9f7f6);root.addView(web,new FrameLayout.LayoutParams(-1,-1));}
        catch(RuntimeException|LinkageError unavailable){showStartupFailure("The Android browser engine could not start. Update Android System WebView and try again.","WEBVIEW-START");return;}
        if(Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            view.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            return WindowInsets.CONSUMED;
        });
        bridge=new HybridBridge(this,web,api,push,this::openPendingNotification,this::startupReady);
        web.setOnTouchListener((v,event)->{if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP)lastGesture=android.os.SystemClock.elapsedRealtime();return false;});
        try{configureWebView();}catch(RuntimeException|LinkageError unavailable){showStartupFailure("The Android browser engine could not initialize. Update Android System WebView and try again.","WEBVIEW-INIT");return;}
        if(Build.VERSION.SDK_INT>=33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::navigateBack);
        String entry=localRoute(getIntent()==null?null:getIntent().getData());
        // Always start from bundled assets, including cold/offline launches.
        armStartup();
        try{web.loadUrl(entry==null?LOCAL+"/":entry);}catch(RuntimeException unavailable){showStartupFailure("Prangon could not open its bundled interface.","WEBVIEW-LOAD");}
        cleanOldCaptures();
    }

    private void armStartup(){
        startupComplete=false;documentCommitted=false;rendererGone=false;startupHandler.removeCallbacksAndMessages(null);
        if(startupPanel!=null){root.removeView(startupPanel);startupPanel=null;}
        startupHandler.postDelayed(()->{
            if(startupComplete||isFinishing()||isDestroyed())return;
            if(!documentCommitted)showStartupFailure("Prangon could not open its local interface. Update Android System WebView if this keeps happening.","STARTUP-DOCUMENT");
            else if(bridge==null||!bridge.readyForNavigation())showStartupFailure("Prangon could not connect to its Android services. Try opening it again.","STARTUP-BRIDGE");
            else showStartupFailure("Prangon could not finish loading. Check your internet connection and try again.","STARTUP-CONNECTION");
        },25000);
    }
    private void startupReady(){
        if(isFinishing()||isDestroyed()||rendererGone)return;
        startupComplete=true;startupHandler.removeCallbacksAndMessages(null);
        if(startupPanel!=null){root.removeView(startupPanel);startupPanel=null;}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void showStartupFailure(String message,String code){
        if(root==null||isFinishing()||isDestroyed()||startupComplete)return;
        startupHandler.removeCallbacksAndMessages(null);
        if(startupPanel!=null)root.removeView(startupPanel);
        android.widget.LinearLayout panel=new android.widget.LinearLayout(this);panel.setOrientation(android.widget.LinearLayout.VERTICAL);panel.setGravity(android.view.Gravity.CENTER);panel.setPadding(dp(28),dp(24),dp(28),dp(24));panel.setBackgroundColor(0xfff9f7f6);panel.setClickable(true);
        android.widget.ImageView logo=new android.widget.ImageView(this);int logoId=getResources().getIdentifier("prangon_wordmark","drawable",getPackageName());if(logoId!=0){logo.setImageResource(logoId);logo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);panel.addView(logo,new android.widget.LinearLayout.LayoutParams(dp(128),dp(46)));}
        android.widget.TextView title=new android.widget.TextView(this);title.setText("Couldn't open Prangon");title.setTextSize(21);title.setTextColor(0xff25201d);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);title.setGravity(android.view.Gravity.CENTER);android.widget.LinearLayout.LayoutParams titleLp=new android.widget.LinearLayout.LayoutParams(-1,-2);titleLp.topMargin=dp(22);panel.addView(title,titleLp);
        android.widget.TextView detail=new android.widget.TextView(this);detail.setText(message);detail.setTextSize(15);detail.setTextColor(0xff6b615b);detail.setGravity(android.view.Gravity.CENTER);android.widget.LinearLayout.LayoutParams detailLp=new android.widget.LinearLayout.LayoutParams(-1,-2);detailLp.topMargin=dp(9);panel.addView(detail,detailLp);
        android.widget.Button retry=new android.widget.Button(this);retry.setText("Try again");retry.setAllCaps(false);retry.setTextColor(0xffffffff);retry.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffed3e53));android.widget.LinearLayout.LayoutParams buttonLp=new android.widget.LinearLayout.LayoutParams(-1,dp(48));buttonLp.topMargin=dp(20);panel.addView(retry,buttonLp);retry.setOnClickListener(v->{retry.setEnabled(false);recreate();});
        android.widget.TextView diagnostic=new android.widget.TextView(this);diagnostic.setText(code);diagnostic.setTextSize(11);diagnostic.setTextColor(0xff847a73);diagnostic.setGravity(android.view.Gravity.CENTER);android.widget.LinearLayout.LayoutParams diagLp=new android.widget.LinearLayout.LayoutParams(-1,-2);diagLp.topMargin=dp(14);panel.addView(diagnostic,diagLp);
        startupPanel=panel;root.addView(startupPanel,new FrameLayout.LayoutParams(-1,-1));
    }

    private void configureWebView(){
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true); // Android document-picker URIs only
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setTextZoom(100);
        if(Build.VERSION.SDK_INT>=26)s.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(false);
        if(Build.VERSION.SDK_INT>=21)CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                Uri uri=request.getUrl();
                if(!isLocal(uri))return request.isForMainFrame()?new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",new HashMap<>(),new ByteArrayInputStream(new byte[0])):null;
                String range=null;for(Map.Entry<String,String> h:request.getRequestHeaders().entrySet())if("Range".equalsIgnoreCase(h.getKey()))range=h.getValue();
                return HybridAssets.serve(getAssets(),uri,request.getMethod(),request.isForMainFrame(),range);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                if(!request.isForMainFrame())return true;
                if(!isLocal(request.getUrl())&&!isSite(request.getUrl())&&!request.hasGesture())return true;
                return handleNavigation(request.getUrl());
            }
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap favicon){
                Uri uri=Uri.parse(url);cancelWebMedia();lastGesture=0;
                if(bridge!=null)bridge.invalidate();
                if(isLocal(uri)){lastLocalUrl=url;armStartup();return;}
                // POST navigations and certain renderer redirects may not
                // invoke shouldOverrideUrlLoading. Never render them in-app.
                view.stopLoading();
                String internal=localRoute(uri);
                if(internal!=null){view.loadUrl(internal);return;}
                if("https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null&&recentGesture())openExternal(uri);
                view.loadUrl(lastLocalUrl);
            }
            @Override public void doUpdateVisitedHistory(WebView view,String url,boolean reload){
                if(pendingMedia!=null&&!pendingMedia.pageUrl.equals(url))cancelWebMedia();
            }
            @Override public void onPageCommitVisible(WebView view,String url){if(isLocal(Uri.parse(url))){documentCommitted=true;if(bridge!=null)bridge.connect();}}
            @Override public void onPageFinished(WebView view,String url){if(bridge!=null&&isLocal(Uri.parse(url))){documentCommitted=true;bridge.connect();}}
            @Override public void onReceivedError(WebView view,WebResourceRequest request,android.webkit.WebResourceError error){if(request.isForMainFrame()&&isLocal(request.getUrl()))showStartupFailure("Prangon could not open its bundled interface. Try opening the app again.","LOCAL-LOAD");}
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse response){if(request.isForMainFrame()&&isLocal(request.getUrl()))showStartupFailure("Prangon could not open this screen. Try opening the app again.","LOCAL-HTTP");}
            @Override public boolean onRenderProcessGone(WebView view,android.webkit.RenderProcessGoneDetail detail){
                cancelWebMedia();lastGesture=0;rendererGone=true;startupComplete=false;if(bridge!=null){bridge.close();bridge=null;}try{root.removeView(view);view.destroy();}catch(Exception ignored){}web=null;
                showStartupFailure("Android stopped the display engine. Try opening Prangon again.","WEBVIEW-RENDER");return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest request){ runOnUiThread(()->requestWebMedia(request)); }
            @Override public void onPermissionRequestCanceled(PermissionRequest request){runOnUiThread(()->{cancelledMedia.add(request);if(pendingMedia!=null&&pendingMedia.request==request)pendingMedia=null;});}
            @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
                return launchFileChooser(callback,params);
            }
            @Override public boolean onCreateWindow(WebView view,boolean isDialog,boolean isUserGesture,android.os.Message resultMessage){
                if(!isUserGesture)return false;
                WebView popup=new WebView(NativeActivity.this);
                popup.getSettings().setJavaScriptEnabled(false);
                popup.setWebViewClient(new WebViewClient(){
                    private boolean handled;
                    private void forward(WebView v,Uri u){
                        if(handled||"about:blank".equals(u.toString()))return;
                        handled=true;v.stopLoading();
                        if(isLocal(u))web.loadUrl(u.toString());else handleNavigation(u);
                        v.destroy();
                    }
                    @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                        if(req.isForMainFrame())forward(v,req.getUrl());
                        return true;
                    }
                    @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){forward(v,Uri.parse(url));}
                });
                ((WebView.WebViewTransport)resultMessage.obj).setWebView(popup);
                resultMessage.sendToTarget();
                return true;
            }
        });
        web.setDownloadListener((url,userAgent,disposition,mime,length)->{if(recentGesture()&&"https".equals(Uri.parse(url).getScheme())&&!isLocal(Uri.parse(url)))openExternal(Uri.parse(url));else Toast.makeText(this,"Open this file in the app or use Share.",Toast.LENGTH_SHORT).show();});
    }

    private static boolean isLocal(Uri u){
        return u!=null&&"https".equals(u.getScheme())&&ASSET_HOST.equals(u.getHost())&&u.getPort()==-1&&u.getUserInfo()==null;
    }
    private static boolean isSite(Uri u){
        return u!=null&&"https".equals(u.getScheme())&&SITE_HOST.equals(u.getHost())&&u.getPort()==-1&&u.getUserInfo()==null;
    }

    /** Translate validated Android app links and auth callbacks to local routes. */
    static String localRoute(Uri uri){
        if(uri==null)return null;
        if("app.prangon.android".equals(uri.getScheme())&&"auth".equals(uri.getHost())&&
           "/callback".equals(uri.getPath())&&uri.getUserInfo()==null){
            if(!NativeAuthConfig.APP_CALLBACK_ENABLED)return null;
            // PKCE codes, never arbitrary destination URLs or fragment tokens.
            Uri.Builder target=Uri.parse(LOCAL+"/auth").buildUpon();
            for(String key:new String[]{"code","error","error_description","error_code","reset","type"}){
                String val=uri.getQueryParameter(key);
                if(val!=null&&val.length()<=8192)target.appendQueryParameter(key,val);
            }
            return target.build().toString();
        }
        if(isSite(uri)||isLocal(uri)){
            String path=uri.getEncodedPath();
            if(path==null||path.isEmpty())path="/";
            if(!path.startsWith("/")||path.startsWith("//")||path.contains("\\")||!HybridAssets.route(path.equals("/")?"index.html":path.substring(1)))return null;
            String query=uri.getEncodedQuery();if(query!=null&&query.length()>2048)return null;
            return LOCAL+path+(query==null?"":"?"+query);
        }
        return null;
    }
    private boolean handleNavigation(Uri uri){
        if(isLocal(uri))return !HybridAssets.route(HybridAssets.relative(uri));
        if(isSite(uri)){
            String path=uri.getPath();
            if(path!=null&&(path.startsWith("/downloads/")||path.startsWith("/.well-known/"))){
                openExternal(uri);return true;
            }
            String route=localRoute(uri);if(route!=null)web.loadUrl(route);return true;
        }
        String callback=localRoute(uri);
        if(callback!=null){web.loadUrl(callback);return true;}
        if(uri!=null&&"https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null&&recentGesture())openExternal(uri);
        else if(uri!=null&&"mailto".equals(uri.getScheme())&&"service.prangon@outlook.com".equalsIgnoreCase(uri.getSchemeSpecificPart())&&recentGesture())try{startActivity(new Intent(Intent.ACTION_SENDTO,uri));}catch(ActivityNotFoundException ignored){}
        return true;
    }
    private void openExternal(Uri uri){
        try{if(uri==null||!"https".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)return;startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(ActivityNotFoundException ex){Toast.makeText(this,"No browser available to open this link.",Toast.LENGTH_SHORT).show();}
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);rememberNotification(intent);String route=localRoute(intent.getData());if(route!=null)web.loadUrl(route);else openPendingNotification();}
    private void rememberNotification(Intent i){if(i==null)return;try{String n=i.getStringExtra("prangon_notification_id"),r=i.getStringExtra("prangon_notification_recipient");if(n!=null&&r!=null){pendingNotification=SupabaseApi.uuid(n);pendingRecipient=SupabaseApi.uuid(r);}}catch(Exception ignored){pendingNotification=null;pendingRecipient=null;}}
    private void openPendingNotification(){if(bridge==null||!api.signedIn()||api.recoverySession()||pendingNotification==null||!bridge.readyForNavigation())return;String id=pendingNotification,recipient=pendingRecipient;pendingNotification=null;pendingRecipient=null;if(!recipient.equals(api.userId()))return;nativeIo.execute(()->{try{api.validateActiveAccount();org.json.JSONObject notice=api.notification(id);String path=notificationRoute(notice,recipient);runOnUiThread(()->{if(recipient.equals(api.userId())&&bridge!=null)bridge.navigate(path,recipient);});}catch(Exception ignored){}});}
    private String notificationRoute(org.json.JSONObject notice,String recipient){
        if(notice==null||!"incoming_call".equals(notice.optString("type")))return "/notifications";
        try{Uri route=Uri.parse(notice.optString("action_url"));if(route.getScheme()!=null||route.getAuthority()!=null||route.getFragment()!=null||!"/messages".equals(route.getPath())||route.getQueryParameterNames().size()!=2||route.getQueryParameters("friend").size()!=1||route.getQueryParameters("call").size()!=1)return "/notifications";
            String friend=SupabaseApi.uuid(route.getQueryParameter("friend")),id=SupabaseApi.uuid(route.getQueryParameter("call"));NativeCallApi.Invite invite=new NativeCallApi(api).get(id);
            if(invite!=null&&invite.incoming(recipient)&&friend.equals(invite.caller)&&recipient.equals(api.userId()))return "/messages?friend="+friend+"&call="+id;
        }catch(Exception ignored){}return "/notifications";
    }
    private boolean recentGesture(){long elapsed=android.os.SystemClock.elapsedRealtime()-lastGesture;return lastGesture>0&&elapsed>=0&&elapsed<10000;}
    @Override protected void onResume(){super.onResume();if(web!=null)web.onResume();if(push!=null)push.resume();}
    @Override protected void onPause(){super.onPause();if(web!=null)web.onPause();}
    @Override protected void onStop(){cancelWebMedia();lastGesture=0;super.onStop();}


    private static String androidPermissionFor(String resource){
        if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))return Manifest.permission.CAMERA;
        if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))return Manifest.permission.RECORD_AUDIO;
        return null;
    }
    private static void denyMedia(PermissionRequest request){try{request.deny();}catch(RuntimeException ignored){}}
    private void cancelWebMedia(){PendingMedia old=pendingMedia;pendingMedia=null;if(old!=null&&!cancelledMedia.contains(old.request))denyMedia(old.request);}
    private boolean validMediaContext(PendingMedia p){
        return p!=null&&web!=null&&api!=null&&!isFinishing()&&!isDestroyed()&&!rendererGone
            &&!cancelledMedia.contains(p.request)&&isLocal(p.request.getOrigin())&&isLocal(Uri.parse(web.getUrl()==null?"":web.getUrl()))
            &&p.pageUrl.equals(web.getUrl())&&p.gesture>0&&api.signedIn()&&!api.recoverySession()
            &&p.actor.equals(api.userId())&&p.authEpoch==api.browserAuthEpoch();
    }
    private void requestWebMedia(PermissionRequest request){
        // Frame content is disallowed by HybridAssets CSP. Require the exact
        // trusted synthetic request origin and trusted current top-level URL.
        if(request==null||cancelledMedia.contains(request))return;
        if(web==null||api==null||!isLocal(request.getOrigin())||!isLocal(Uri.parse(web.getUrl()==null?"":web.getUrl()))||!recentGesture()
            ||isFinishing()||isDestroyed()||rendererGone||!api.signedIn()||api.recoverySession()){denyMedia(request);return;}
        if(pendingMedia!=null){
            if(!validMediaContext(pendingMedia))cancelWebMedia();
            else {if(pendingMedia.request!=request)denyMedia(request);return;}
        }
        final String[] requested=request.getResources();
        if(requested==null||requested.length==0){denyMedia(request);return;}
        LinkedHashSet<String> resources=new LinkedHashSet<>(),missing=new LinkedHashSet<>();
        for(String resource:requested){
            String permission=androidPermissionFor(resource);
            if(permission==null){denyMedia(request);return;} // entire mixed/unknown capability request fails closed
            resources.add(resource);
            if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED)missing.add(permission);
        }
        synchronized(api){
            String actor=api.userId();long authEpoch=api.browserAuthEpoch();
            int code=MEDIA_PERMISSION_BASE+(MEDIA_PERMISSION_SEQUENCE.getAndIncrement()&(MEDIA_PERMISSION_COUNT-1));
            PendingMedia p=new PendingMedia(request,web.getUrl(),actor,authEpoch,lastGesture,resources.toArray(new String[0]),missing,code);
            if(!validMediaContext(p)){denyMedia(request);return;}
            if(missing.isEmpty()){
                // Prior OS consent + recent gesture: no redundant custom dialog.
                finishWebMedia(p,java.util.Collections.emptySet());return;
            }
            pendingMedia=p;
            try{requestPermissions(missing.toArray(new String[0]),code);}
            catch(RuntimeException unavailable){cancelWebMedia();}
        }
    }
    private void finishWebMedia(PendingMedia p,java.util.Set<String> grantedNow){
        if(p==null||api==null)return;
        if(cancelledMedia.contains(p.request))return;
        synchronized(api){
            if(!validMediaContext(p)){denyMedia(p.request);return;}
            ArrayList<String> allowed=new ArrayList<>();
            for(String resource:p.resources){
                String permission=androidPermissionFor(resource);
                if(permission!=null&&checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED
                    &&(!p.missing.contains(permission)||grantedNow.contains(permission)))allowed.add(resource);
            }
            if(allowed.isEmpty())denyMedia(p.request);
            else try{p.request.grant(allowed.toArray(new String[0]));}catch(RuntimeException ignored){}
        }
    }
    private void completeWebMedia(int code,String[] permissions,int[] results){
        PendingMedia p=pendingMedia;if(p==null||p.code!=code)return;
        pendingMedia=null;
        if(cancelledMedia.contains(p.request))return;
        if(permissions==null||results==null||permissions.length!=p.missing.size()||results.length!=permissions.length){denyMedia(p.request);return;}
        LinkedHashSet<String> received=new LinkedHashSet<>(),granted=new LinkedHashSet<>();
        for(int i=0;i<permissions.length;i++){
            String permission=permissions[i];
            if(!p.missing.contains(permission)||!received.add(permission)){denyMedia(p.request);return;}
            if(results[i]==PackageManager.PERMISSION_GRANTED)granted.add(permission);
        }
        finishWebMedia(p,granted);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(push!=null&&push.permissionResult(code,results))return;
        if(code>=MEDIA_PERMISSION_BASE&&code<MEDIA_PERMISSION_BASE+MEDIA_PERMISSION_COUNT){completeWebMedia(code,permissions,results);return;}
        else if(code==REQUEST_CAMERA_CAPTURE&&pendingFiles!=null){
            Intent camera=pendingCameraIntent;pendingCameraIntent=null;
            if(camera!=null&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
                try{startActivityForResult(camera,REQUEST_FILES);return;}catch(ActivityNotFoundException ignored){}
            }
            if(captureFile!=null)captureFile.delete();captureFile=null;captureUri=null;
            launchPicker(pendingPickerTypes==null?new ArrayList<>():pendingPickerTypes,pendingPickerMultiple);
        }
    }

    private boolean launchFileChooser(ValueCallback<Uri[]> callback,WebChromeClient.FileChooserParams params){
        if(!recentGesture()||!isLocal(Uri.parse(web.getUrl()==null?"":web.getUrl()))){callback.onReceiveValue(null);return true;}
        if(pendingFiles!=null)pendingFiles.onReceiveValue(null);
        pendingFiles=callback;captureFile=null;captureUri=null;pendingCameraIntent=null;
        String[] accepts=params.getAcceptTypes();
        ArrayList<String> types=new ArrayList<>();
        if(accepts!=null)for(String raw:accepts)if(raw!=null)for(String val:raw.split(",")){
            val=val.trim();if(val.startsWith("."))val=MimeTypeMap.getSingleton().getMimeTypeFromExtension(val.substring(1).toLowerCase(Locale.US));
            if(val!=null&&val.contains("/"))types.add(val);
        }
        pendingPickerTypes=types;pendingPickerMultiple=params.getMode()==WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
        if(params.isCaptureEnabled()&&types.size()==1&&(types.get(0).startsWith("image/")||types.get(0).startsWith("video/"))){
            boolean video=types.get(0).startsWith("video/");
            // Camera capture is an explicit user gesture handled by Android's
            // camera app. No broad photo/storage permission is requested.
            try{
                File dir=new File(getCacheDir(),"captures");dir.mkdirs();
                captureFile=new File(dir,"capture_"+UUID.randomUUID()+(video?".mp4":".jpg"));
                captureFile.createNewFile();
                captureUri=Uri.parse("content://app.prangon.android.camera/"+captureFile.getName());
                Intent camera=new Intent(video?MediaStore.ACTION_VIDEO_CAPTURE:MediaStore.ACTION_IMAGE_CAPTURE);
                camera.putExtra(MediaStore.EXTRA_OUTPUT,captureUri);
                camera.setClipData(ClipData.newRawUri("Prangon capture",captureUri));
                camera.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                // CAMERA permission is declared for getUserMedia; Android may
                // require it before using a capture Intent as well.
                if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
                    startActivityForResult(camera,REQUEST_FILES);return true;
                }
                pendingCameraIntent=camera;
                requestPermissions(new String[]{Manifest.permission.CAMERA},REQUEST_CAMERA_CAPTURE);
                return true;
            }catch(Exception ex){if(captureFile!=null)captureFile.delete();captureFile=null;captureUri=null;}
        }
        return launchPicker(types,pendingPickerMultiple);
    }
    private boolean launchPicker(ArrayList<String> types,boolean multiple){
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType(types.size()==1?types.get(0):"*/*");
        if(types.size()>1)picker.putExtra(Intent.EXTRA_MIME_TYPES,types.toArray(new String[0]));
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multiple);
        try{startActivityForResult(picker,REQUEST_FILES);return true;}
        catch(ActivityNotFoundException ex){pendingFiles.onReceiveValue(null);pendingFiles=null;return true;}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=REQUEST_FILES||pendingFiles==null)return;
        Uri[] files=null;
        if(result==RESULT_OK){
            if(captureUri!=null&&captureFile!=null&&captureFile.length()>0)files=new Uri[]{captureUri};
            else files=WebChromeClient.FileChooserParams.parseResult(result,data);
        }
        if(files!=null){ArrayList<Uri> safe=new ArrayList<>();for(Uri uri:files)if(uri!=null&&"content".equals(uri.getScheme()))safe.add(uri);files=safe.isEmpty()?null:safe.toArray(new Uri[0]);}
        if(files==null&&captureFile!=null)captureFile.delete();
        pendingFiles.onReceiveValue(files);pendingFiles=null;captureFile=null;captureUri=null;pendingCameraIntent=null;pendingPickerTypes=null;
    }
    private void cleanOldCaptures(){
        File dir=new File(getCacheDir(),"captures");File[] items=dir.listFiles();if(items!=null)for(File f:items)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
    }
    private void navigateBack(){cancelWebMedia();lastGesture=0;if(web!=null&&web.canGoBack())web.goBack();else finish();}
    @Override public void onBackPressed(){navigateBack();}
    @Override protected void onDestroy(){
        if(pendingFiles!=null)pendingFiles.onReceiveValue(null);
        cancelWebMedia();lastGesture=0;
        startupHandler.removeCallbacksAndMessages(null);if(bridge!=null)bridge.close();if(push!=null)push.close();nativeIo.shutdownNow();
        if(web!=null){web.stopLoading();web.destroy();}
        super.onDestroy();
    }
}
