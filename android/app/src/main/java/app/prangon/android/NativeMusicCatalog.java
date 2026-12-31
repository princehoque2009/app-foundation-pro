package app.prangon.android;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Only bundled Prangon Originals catalog assets may play. Unknown IDs,
 * malformed records and legacy text labels never resolve to remote files. */
final class NativeMusicCatalog {
    static final class Track{
        final String id,title,artist,category,file,color;final int durationMs;
        Track(JSONObject j)throws JSONException{
            id=j.getString("id");title=j.getString("title");artist=j.getString("artist");category=j.getString("category");file=j.getString("file");durationMs=j.getInt("durationMs");color=j.optString("color","#797FA8");
            if(!NativeMusicMetadata.validId(id)||!NativeMusicMetadata.validFile(file)||!file.equals(id+".mp3")||durationMs<1000||durationMs>3600000||title.trim().isEmpty()||artist.trim().isEmpty()||category.trim().isEmpty())throw new IllegalArgumentException("Invalid catalog entry");
        }
    }
    static final class Selection{
        final Track track;final int offsetMs;final float volume;
        Selection(Track t,int offset,float v,int clip){track=t;offsetMs=NativeMusicMetadata.offset(offset,t.durationMs,NativeMusicMetadata.clip(clip,t.durationMs));volume=NativeMusicMetadata.volume(v);}
        Selection fit(int clip){return new Selection(track,offsetMs,volume,clip);}
        JSONObject wire(int clip)throws JSONException{Selection s=fit(clip);return NativeMusicMetadata.wire(track.id,s.offsetMs,s.volume);}
    }
    interface AssetSource{AssetFileDescriptor open(String basename)throws IOException;}
    private final AssetSource source;private final LinkedHashMap<String,Track> tracks=new LinkedHashMap<>();
    NativeMusicCatalog(Context context){this(load(context),name->context.getApplicationContext().getAssets().openFd("music/"+name));}
    // Dependency injection for local synthetic playback tests. Production uses
    // only the packaged asset resolver above.
    NativeMusicCatalog(JSONArray rows,AssetSource source){
        this.source=source;try{for(Track track:parse(rows).values())try(AssetFileDescriptor fd=source.open(track.file)){if(fd.getLength()>0)tracks.put(track.id,track);}catch(Exception ignored){}}catch(Exception ignored){}
    }
    private static JSONArray load(Context context){try(InputStream in=context.getApplicationContext().getAssets().open("music/catalog.json")){return new JSONArray(new String(read(in,128*1024),StandardCharsets.UTF_8));}catch(Exception e){return new JSONArray();}}
    static LinkedHashMap<String,Track> parse(JSONArray rows)throws JSONException{
        LinkedHashMap<String,Track> valid=new LinkedHashMap<>();for(int i=0;i<rows.length();i++)try{Track t=new Track(rows.getJSONObject(i));if(!valid.containsKey(t.id))valid.put(t.id,t);}catch(Exception ignored){}return valid;
    }
    List<Track> tracks(){return new ArrayList<>(tracks.values());}
    Track track(String id){return NativeMusicMetadata.validId(id)?tracks.get(id):null;}
    Track note(String raw){return track(NativeMusicMetadata.noteId(raw));}
    Selection story(JSONObject stickerData,int clip){
        if(stickerData==null)return null;
        try{JSONObject wire=NativeMusicMetadata.safeWire(stickerData.optJSONObject("music"));if(wire==null)return null;Track track=track(wire.getString("id"));if(track==null)return null;return new Selection(track,wire.getInt("offsetMs"),(float)wire.getDouble("volume"),clip);}catch(Exception ignored){return null;}
    }
    AssetFileDescriptor open(Track track)throws IOException{Track existing=tracks.get(track.id);if(existing==null||existing!=track)throw new IOException("Music is unavailable.");return source.open(existing.file);}
    private static byte[] read(InputStream in,int max)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;){if(out.size()+n>max)throw new IOException("Music catalog too large.");out.write(b,0,n);}return out.toByteArray();}
}
