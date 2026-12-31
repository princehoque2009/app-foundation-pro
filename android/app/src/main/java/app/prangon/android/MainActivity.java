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
public final class MainActivity extends Activity {
    static final String ASSET_HOST="appassets.androidplatform.net";
    static final String LOCAL="https://"+ASSET_HOST;
    static final String SITE_HOST="prangon.lovable.app";
    private static final int REQUEST_MEDIA=41, REQUEST_FILES=42, REQUEST_CAMERA_CAPTURE=43;
    private WebView web;
    private PermissionRequest pendingPermission;
    private ValueCallback<Uri[]> pendingFiles;
    private Uri captureUri;
    private File captureFile;
    private Intent pendingCameraIntent;
    private ArrayList<String> pendingPickerTypes;
    private boolean pendingPickerMultiple;
    private FrameLayout root;
    private String lastLocalUrl=LOCAL+"/";

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(Build.VERSION.SDK_INT>=30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(Color.rgb(15,15,20));
        getWindow().setNavigationBarColor(Color.rgb(15,15,20));
        root=new FrameLayout(this);root.setBackgroundColor(Color.rgb(15,15,20));
        web=new WebView(this);web.setBackgroundColor(Color.rgb(15,15,20));
        root.addView(web,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        if(Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            view.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            return WindowInsets.CONSUMED;
        });
        configureWebView();
        if(Build.VERSION.SDK_INT>=33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::navigateBack);
        String entry=localRoute(getIntent()==null?null:getIntent().getData());
        // Always start from bundled assets, including cold/offline launches.
        web.loadUrl(entry==null?LOCAL+"/":entry);
        cleanOldCaptures();
    }

    private void configureWebView(){
        WebView.setWebContentsDebuggingEnabled(false);
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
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
        CookieManager.getInstance().setAcceptCookie(true);
        if(Build.VERSION.SDK_INT>=21)CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest request){
                Uri uri=request.getUrl();
                if(!isLocal(uri))return null;
                return serveAsset(uri,request.isForMainFrame());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                if(!request.isForMainFrame())return false;
                return handleNavigation(request.getUrl());
            }
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap favicon){
                Uri uri=Uri.parse(url);
                if(isLocal(uri)){lastLocalUrl=url;return;}
                // POST navigations and certain renderer redirects may not
                // invoke shouldOverrideUrlLoading. Never render them in-app.
                view.stopLoading();
                String internal=localRoute(uri);
                if(internal!=null){view.loadUrl(internal);return;}
                if("https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null)openExternal(uri);
                view.loadUrl(lastLocalUrl);
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest request){ runOnUiThread(()->requestWebMedia(request)); }
            @Override public void onPermissionRequestCanceled(PermissionRequest request){ if(pendingPermission==request)pendingPermission=null; }
            @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
                return launchFileChooser(callback,params);
            }
            @Override public boolean onCreateWindow(WebView view,boolean isDialog,boolean isUserGesture,android.os.Message resultMessage){
                if(!isUserGesture)return false;
                WebView popup=new WebView(MainActivity.this);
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
        web.setDownloadListener((url,userAgent,disposition,mime,length)->downloadHttps(url,disposition,mime));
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
            if(!path.startsWith("/")||path.startsWith("//")||path.contains("\\"))return null;
            return LOCAL+path+(uri.getEncodedQuery()==null?"":"?"+uri.getEncodedQuery())+
                    (uri.getEncodedFragment()==null?"":"#"+uri.getEncodedFragment());
        }
        return null;
    }
    private boolean handleNavigation(Uri uri){
        if(isLocal(uri))return false;
        if(isSite(uri)){
            String path=uri.getPath();
            if(path!=null&&(path.startsWith("/downloads/")||path.startsWith("/.well-known/"))){
                openExternal(uri);return true;
            }
            String route=localRoute(uri);if(route!=null)web.loadUrl(route);return true;
        }
        String callback=localRoute(uri);
        if(callback!=null){web.loadUrl(callback);return true;}
        if(uri!=null&&"https".equals(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null)openExternal(uri);
        return true;
    }
    private void openExternal(Uri uri){
        try{startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
        catch(ActivityNotFoundException ex){Toast.makeText(this,"No browser available to open this link.",Toast.LENGTH_SHORT).show();}
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);String route=localRoute(intent.getData());if(route!=null)web.loadUrl(route);}

    private WebResourceResponse serveAsset(Uri uri,boolean mainFrame){
        String path=uri.getPath();
        if(path==null)path="/";
        String relative=path.startsWith("/")?path.substring(1):path;
        if(relative.contains("\\")||relative.indexOf('\0')>=0) return denied();
        for(String segment:relative.split("/"))if(segment.equals("..")||segment.equals("."))return denied();
        if(relative.isEmpty())relative="index.html";
        InputStream input;
        try{input=getAssets().open("web/"+relative);}
        catch(IOException ex){
            // BrowserRouter deep links are served by the packaged index.
            if(!mainFrame)return denied();
            relative="index.html";
            try{input=getAssets().open("web/index.html");}catch(IOException missing){return denied();}
        }
        Map<String,String> headers=new HashMap<>();
        headers.put("X-Content-Type-Options","nosniff");headers.put("Cache-Control","no-store");
        String mime=mime(relative);
        return new WebResourceResponse(mime,mime.startsWith("text/")||mime.contains("javascript")||mime.contains("json")?"UTF-8":null,200,"OK",headers,input);
    }
    private WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",new HashMap<>(),new ByteArrayInputStream(new byte[0]));}
    private static String mime(String path){
        String ext=MimeTypeMap.getFileExtensionFromUrl(path);
        if("js".equals(ext)||"mjs".equals(ext))return "application/javascript";
        if("css".equals(ext))return "text/css";
        if("json".equals(ext)||"webmanifest".equals(ext))return "application/json";
        if("svg".equals(ext))return "image/svg+xml";
        if("woff2".equals(ext))return "font/woff2";
        String v=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return v==null?"application/octet-stream":v;
    }

    private void requestWebMedia(PermissionRequest request){
        if(!isLocal(request.getOrigin())){request.deny();return;}
        if(pendingPermission!=null)pendingPermission.deny();
        pendingPermission=request;
        LinkedHashSet<String> perms=new LinkedHashSet<>();
        for(String resource:request.getResources()){
            if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))perms.add(Manifest.permission.CAMERA);
            else if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))perms.add(Manifest.permission.RECORD_AUDIO);
        }
        ArrayList<String> missing=new ArrayList<>();
        for(String p:perms)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);
        if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),REQUEST_MEDIA);else finishWebMedia();
    }
    private void finishWebMedia(){
        PermissionRequest r=pendingPermission;pendingPermission=null;if(r==null)return;
        ArrayList<String> allowed=new ArrayList<>();
        for(String resource:r.getResources()){
            if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)allowed.add(resource);
            if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)allowed.add(resource);
        }
        if(allowed.isEmpty())r.deny();else r.grant(allowed.toArray(new String[0]));
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==REQUEST_MEDIA)finishWebMedia();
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
        if(files==null&&captureFile!=null)captureFile.delete();
        pendingFiles.onReceiveValue(files);pendingFiles=null;captureFile=null;captureUri=null;pendingCameraIntent=null;pendingPickerTypes=null;
    }
    private void cleanOldCaptures(){
        File dir=new File(getCacheDir(),"captures");File[] items=dir.listFiles();if(items!=null)for(File f:items)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
    }
    private void downloadHttps(String url,String disposition,String mime){
        try{
            Uri uri=Uri.parse(url);
            if(!"https".equals(uri.getScheme())||uri.getHost()==null||isLocal(uri))throw new IllegalArgumentException();
            DownloadManager.Request req=new DownloadManager.Request(uri);
            String filename=URLUtil.guessFileName(url,disposition,mime).replaceAll("[^a-zA-Z0-9._-]","_");
            req.setTitle(filename);req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,filename);
            ((DownloadManager)getSystemService(DOWNLOAD_SERVICE)).enqueue(req);
        }catch(Exception ex){Toast.makeText(this,"This download is not available in the Android app.",Toast.LENGTH_SHORT).show();}
    }
    private void navigateBack(){if(web!=null&&web.canGoBack())web.goBack();else finish();}
    @Override public void onBackPressed(){navigateBack();}
    @Override protected void onDestroy(){
        if(pendingFiles!=null)pendingFiles.onReceiveValue(null);
        if(pendingPermission!=null)pendingPermission.deny();
        if(web!=null){web.stopLoading();web.destroy();}
        super.onDestroy();
    }
}
