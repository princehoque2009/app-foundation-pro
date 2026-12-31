package app.prangon.android;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.*;

/** Secure synthetic HTTPS origin. No remote site, file URLs, or arbitrary fallback assets. */
final class HybridAssets {
 static final String ORIGIN="https://appassets.androidplatform.net";
 static final String HOST="appassets.androidplatform.net";
 private static final String CSP="default-src 'self'; script-src 'self'; object-src 'none'; base-uri 'self'; frame-src 'none'; frame-ancestors 'none'; form-action 'self'; connect-src 'self' https://tlknidtjixekowxmhacw.supabase.co wss://tlknidtjixekowxmhacw.supabase.co https://*.firebaseio.com wss://*.firebaseio.com https://*.firebasedatabase.app wss://*.firebasedatabase.app https://*.googleapis.com https://api.cloudinary.com https://api.microlink.io; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com data:; img-src 'self' https: data: blob:; media-src 'self' https: blob: data:; worker-src 'self' blob:; manifest-src 'self'";
 static boolean local(Uri u){return u!=null&&"https".equals(u.getScheme())&&HOST.equals(u.getHost())&&u.getPort()==-1&&u.getUserInfo()==null;}
 static String relative(Uri uri){
  if(!local(uri))return null;String p=uri.getPath();if(p==null||p.equals("/")||p.isEmpty())return "index.html";
  if(!p.startsWith("/")||p.startsWith("//")||p.contains("\\")||p.indexOf('\0')>=0)return null;
  String r=p.substring(1);if(r.length()>512)return null;
  for(String segment:r.split("/",-1))if(segment.isEmpty()||segment.equals(".")||segment.equals("..")||!segment.matches("[A-Za-z0-9_.-]+"))return null;
  if(r.startsWith(".")||r.startsWith("downloads/")||r.endsWith(".apk")||r.endsWith(".idsig"))return null;
  return r;
 }
 static boolean route(String path){return path!=null&&path.matches("(?:index\\.html|auth|reels|create|messages|profile(?:/[a-fA-F0-9-]{36})?|search|notifications|circles|live|friends|settings|menu|help|help-support|admin|support-panel|moderator-panel|advisor-panel|groups(?:/[a-fA-F0-9-]{36})?|favourites|lab|page/[a-fA-F0-9-]{36}|community/[a-fA-F0-9-]{36}|about|community-standards|cookies-policy|manage-info|post/[a-fA-F0-9-]{36}|activity-log|memories|gaming|anniversary|suspended)");}
 static WebResourceResponse serve(AssetManager assets,Uri uri,String method,boolean mainFrame,String range){
  String file=relative(uri);if(file==null||(!"GET".equals(method)&&!"HEAD".equals(method)))return deny(404,"Not Found");
  if(mainFrame){if(!route(file))return deny(404,"Not Found");file="index.html";}
  // Only packaged application assets. Never expose private native asset directories.
  if(!file.equals("index.html")&&!file.startsWith("assets/")&&!file.startsWith("music/")&&!file.startsWith("fonts/")&&!file.matches("[A-Za-z0-9_.-]+"))return deny(404,"Not Found");
  if(file.endsWith(".js.map")||file.endsWith(".env")||file.endsWith(".txt")&&file.startsWith("assets/")||file.endsWith("service-worker.js")||file.endsWith("firebase-messaging-sw.js")||file.endsWith("sw.js"))return deny(404,"Not Found");
  String type=mime(file);Map<String,String> headers=headers(file);InputStream in=null;
  try{
   if(range!=null&&(type.startsWith("audio/")||type.startsWith("video/"))){
    AssetFileDescriptor fd=assets.openFd("web/"+file);long length=fd.getLength();long[] r=parseRange(range,length);
    if(r==null){fd.close();headers.put("Content-Range","bytes */"+length);return new WebResourceResponse(type,null,416,"Range Not Satisfiable",headers,new ByteArrayInputStream(new byte[0]));}
    InputStream raw=fd.createInputStream();try{skip(raw,r[0]);}catch(Exception e){raw.close();fd.close();throw e;}
    long count=r[1]-r[0]+1;headers.put("Content-Range","bytes "+r[0]+"-"+r[1]+"/"+length);headers.put("Content-Length",Long.toString(count));headers.put("Accept-Ranges","bytes");
    in=new Limited(raw,fd,count);if("HEAD".equals(method)){in.close();in=new ByteArrayInputStream(new byte[0]);}
    return new WebResourceResponse(type,null,206,"Partial Content",headers,in);
   }
   in=assets.open("web/"+file,AssetManager.ACCESS_STREAMING);
   if(type.startsWith("audio/")||type.startsWith("video/"))headers.put("Accept-Ranges","bytes");
   if("HEAD".equals(method)){in.close();in=new ByteArrayInputStream(new byte[0]);}
   return new WebResourceResponse(type,text(type)?"UTF-8":null,200,"OK",headers,in);
  }catch(Exception ex){try{if(in!=null)in.close();}catch(IOException ignored){}return deny(404,"Not Found");}
 }
 static long[] parseRange(String header,long length){if(header==null||length<=0||!header.matches("bytes=[0-9]*-[0-9]*"))return null;try{
  String[] p=header.substring(6).split("-", -1);long start,end;
  if(p[0].isEmpty()){if(p[1].isEmpty())return null;long suffix=Long.parseLong(p[1]);if(suffix<1)return null;start=Math.max(0,length-suffix);end=length-1;}
  else {start=Long.parseLong(p[0]);end=p[1].isEmpty()?length-1:Math.min(length-1,Long.parseLong(p[1]));}
  return start<0||start>=length||end<start?null:new long[]{start,end};
 }catch(Exception e){return null;}}
 private static void skip(InputStream s,long n)throws IOException{while(n>0){long skipped=s.skip(n);if(skipped<=0){if(s.read()==-1)throw new EOFException();skipped=1;}n-=skipped;}}
 private static final class Limited extends FilterInputStream{private long remaining;private final AssetFileDescriptor fd;Limited(InputStream i,AssetFileDescriptor f,long n){super(i);fd=f;remaining=n;}@Override public int read()throws IOException{if(remaining<=0)return -1;int b=super.read();if(b>=0)remaining--;return b;}@Override public int read(byte[] b,int off,int len)throws IOException{if(remaining<=0)return -1;int n=super.read(b,off,(int)Math.min(remaining,len));if(n>0)remaining-=n;return n;}@Override public long skip(long n)throws IOException{long k=super.skip(Math.min(n,remaining));remaining-=k;return k;}@Override public void close()throws IOException{try{super.close();}finally{fd.close();}}}
 private static Map<String,String> headers(String file){Map<String,String> h=new HashMap<>();h.put("X-Content-Type-Options","nosniff");h.put("Referrer-Policy","no-referrer");h.put("X-Frame-Options","DENY");h.put("Content-Security-Policy",CSP);h.put("Cache-Control",file.startsWith("assets/")?"public, max-age=31536000, immutable":"no-store");return h;}
 private static WebResourceResponse deny(int status,String reason){return new WebResourceResponse("text/plain","UTF-8",status,reason,headers(""),new ByteArrayInputStream(new byte[0]));}
 private static boolean text(String type){return type.startsWith("text/")||type.contains("javascript")||type.contains("json")||type.equals("image/svg+xml");}
 private static String mime(String path){String ext=MimeTypeMap.getFileExtensionFromUrl(path).toLowerCase(Locale.US);switch(ext){case "js":case "mjs":return "application/javascript";case "css":return "text/css";case "json":case "webmanifest":return "application/json";case "svg":return "image/svg+xml";case "woff2":return "font/woff2";case "woff":return "font/woff";case "ttf":return "font/ttf";case "otf":return "font/otf";case "mp3":return "audio/mpeg";case "mp4":return "video/mp4";case "html":return "text/html";default:String m=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);return m==null?"application/octet-stream":m;}}
}
