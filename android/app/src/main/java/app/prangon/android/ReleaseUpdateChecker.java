package app.prangon.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;
import java.net.URL;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Public metadata only. Never sends session, device/user IDs, APK bytes or install commands. */
final class ReleaseUpdateChecker {
    static final String ORIGIN="https://prangon.lovable.app";
    static final String ENDPOINT=ORIGIN+"/downloads/release.json";
    static final int MAX_BYTES=16384;
    static final long MAX_APK=250L*1024*1024, CHECK_MS=6*60*60*1000L, RETRY_MS=30*60*1000L, SNOOZE_MS=24*60*60*1000L;
    interface Fetcher { String get() throws Exception; }
    private final SharedPreferences prefs;
    private final long installed;
    private final Fetcher fetcher;
    private volatile Release candidate;
    private volatile long validUntil;
    static final class Release {
        final long code,size; final String name,path,sha; final JSONArray notes;
        Release(long c,String n,String p,long s,String h,JSONArray r){code=c;name=n;path=p;size=s;sha=h;notes=r;}
        JSONObject json() throws Exception { return new JSONObject().put("versionCode",code).put("versionName",name).put("downloadPath",path).put("sizeBytes",size).put("sha256",sha).put("releaseNotes",notes); }
        Uri uri(){return Uri.parse(ORIGIN+path);}
    }
    ReleaseUpdateChecker(Context context){this(context.getSharedPreferences("prangon-release-check-v1",Context.MODE_PRIVATE),installed(context),ReleaseUpdateChecker::fetch);}
    ReleaseUpdateChecker(SharedPreferences p,long code,Fetcher f){prefs=p;installed=code;fetcher=f;}
    private static long installed(Context context){
        try{PackageInfo info=context.getPackageManager().getPackageInfo(context.getPackageName(),0);return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}catch(Exception e){return Long.MAX_VALUE;}
    }
    private static long integer(JSONObject o,String k)throws Exception{
        Object v=o.opt(k);if(!(v instanceof Integer)&&!(v instanceof Long))throw new IllegalArgumentException("Invalid integer");return ((Number)v).longValue();
    }
    private static String string(JSONObject o,String k)throws Exception{
        Object v=o.opt(k);if(!(v instanceof String))throw new IllegalArgumentException("Invalid string");return (String)v;
    }
    static Release parse(String raw,long installed)throws Exception{
        if(raw==null||raw.length()>MAX_BYTES)throw new IllegalArgumentException("Metadata too large");
        JSONObject o=new JSONObject(raw);
        if(!(o.opt("enabled") instanceof Boolean))throw new IllegalArgumentException("Invalid flag");
        if(!o.getBoolean("enabled"))return null;
        long code=integer(o,"versionCode");
        if(code<=0||code>Integer.MAX_VALUE)throw new IllegalArgumentException("Invalid version");
        if(code<=installed)return null;
        String name=string(o,"versionName"),path=string(o,"downloadPath"),hash=string(o,"sha256");
        if(!name.matches("(?:0|[1-9][0-9]{0,3})(?:\\.(?:0|[1-9][0-9]{0,3})){1,3}"))throw new IllegalArgumentException("Invalid version name");
        if(!path.equals("/downloads/prangon-"+name+".apk"))throw new IllegalArgumentException("Invalid download");
        long size=integer(o,"sizeBytes");if(size<1||size>MAX_APK||!hash.matches("[a-fA-F0-9]{64}"))throw new IllegalArgumentException("Invalid package metadata");
        Object n=o.opt("releaseNotes");if(!(n instanceof JSONArray))throw new IllegalArgumentException("Invalid notes");
        JSONArray a=(JSONArray)n,notes=new JSONArray();int count=0;
        if(a.length()>8)throw new IllegalArgumentException("Too many notes");
        for(int i=0;i<a.length();i++){Object item=a.opt(i);if(!(item instanceof String))throw new IllegalArgumentException("Invalid note");String line=((String)item).trim();
            if(line.isEmpty()||line.length()>200||line.matches("(?s).*[\\p{Cntrl}<>].*"))throw new IllegalArgumentException("Invalid note");
            count+=line.length();if(count>1200)throw new IllegalArgumentException("Notes too long");notes.put(line);
        }
        return new Release(code,name,path,size,hash.toLowerCase(java.util.Locale.ROOT),notes);
    }
    private static String fetch()throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(ENDPOINT).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestMethod("GET");c.setUseCaches(false);c.setRequestProperty("Accept","application/json");c.setRequestProperty("Accept-Encoding","identity");
        long deadline=SystemClock.elapsedRealtime()+10000;
        try{
            if(c.getResponseCode()!=200)throw new IllegalArgumentException("Metadata unavailable");
            long length=c.getContentLength();if(length>MAX_BYTES)throw new IllegalArgumentException("Metadata too large");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[2048];int n;
                while((n=in.read(buf))!=-1){if(SystemClock.elapsedRealtime()>deadline||out.size()+n>MAX_BYTES)throw new IllegalArgumentException("Metadata too large/slow");out.write(buf,0,n);}
                return new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        }finally{c.disconnect();}
    }
    private String key(String k){return k+"-"+installed;}
    private boolean snoozed(Release r,long now){return prefs.getLong(key("snooze-code"),0)==r.code&&prefs.getLong(key("snooze-until"),0)>now;}
    synchronized JSONObject check(long now){
        try{
            long next=prefs.getLong(key("next"),0);
            if(next>now&&next-now<=CHECK_MS){
                String cached=prefs.getString(key("metadata"),null);
                candidate=cached==null?null:parse(cached,installed);validUntil=next;
            }else{
                candidate=null;validUntil=0;
                try {
                    String raw=fetcher.get();candidate=parse(raw,installed);validUntil=now+CHECK_MS;
                    prefs.edit().putLong(key("next"),validUntil).putString(key("metadata"),raw).apply();
                }catch(Exception e){prefs.edit().putLong(key("next"),now+RETRY_MS).remove(key("metadata")).apply();return null;}
            }
            return candidate==null||snoozed(candidate,now)?null:candidate.json();
        }catch(Exception e){candidate=null;validUntil=0;return null;}
    }
    synchronized boolean snooze(long code,long now){
        Release r=candidate;if(r==null||r.code!=code||validUntil<=now)return false;
        prefs.edit().putLong(key("snooze-code"),code).putLong(key("snooze-until"),now+SNOOZE_MS).apply();return true;
    }
    Uri download(long code,long now){
        Release r=candidate;return r!=null&&r.code==code&&r.code>installed&&validUntil>now&&!snoozed(r,now)?r.uri():null;
    }
    boolean open(Activity activity,long code,long now){
        Uri uri=download(code,now);
        if(uri==null||activity.isFinishing()||activity.isDestroyed()||!activity.hasWindowFocus())return false;
        try{activity.startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));return true;}catch(Exception e){return false;}
    }
}
