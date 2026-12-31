package app.prangon.android;
import org.json.*;
import java.util.*;

/** Pure shared note/story wire format; no URL or file path accepts user input. */
final class NativeMusicMetadata {
    static final String NOTE_PREFIX="prangon-music:";
    static final int NOTE_CLIP=15000, PHOTO_CLIP=6000, MAX_STORY_CLIP=30000;
    static boolean validId(String id){return id!=null&&id.matches("[a-z0-9][a-z0-9_-]{0,63}");}
    static boolean validFile(String file){return file!=null&&file.matches("[a-z0-9][a-z0-9_-]{0,63}\\.mp3");}
    static String noteId(String raw){if(raw==null||!raw.startsWith(NOTE_PREFIX))return null;String id=raw.substring(NOTE_PREFIX.length());return validId(id)?id:null;}
    static String noteValue(String id){if(!validId(id))throw new IllegalArgumentException("Unknown music track.");return NOTE_PREFIX+id;}
    static int clip(int requested,int duration){return Math.max(1,Math.min(Math.min(MAX_STORY_CLIP,Math.max(1,requested)),Math.max(1,duration)));}
    static int offset(long raw,int duration,int clip){return (int)Math.max(0,Math.min(raw,Math.max(0,duration-clip)));}
    static float volume(double v){return Double.isNaN(v)||Double.isInfinite(v)?1f:(float)Math.max(0,Math.min(1,v));}
    static JSONObject wire(String id,long offset,float volume)throws JSONException{
        if(!validId(id)||offset<0||offset>3600000||Float.isNaN(volume)||Float.isInfinite(volume)||volume<0||volume>1)throw new IllegalArgumentException("Invalid music clip.");
        return SupabaseApi.json("id",id,"offsetMs",offset,"volume",volume);
    }
    static JSONObject safeWire(JSONObject raw)throws JSONException{
        if(raw==null)return null;Object offset=raw.opt("offsetMs"),volume=raw.opt("volume");
        if(!(offset instanceof Number)||!(volume instanceof Number))throw new IllegalArgumentException("Invalid music clip.");
        double o=((Number)offset).doubleValue(),v=((Number)volume).doubleValue();
        if(Double.isNaN(o)||Double.isInfinite(o)||o!=Math.floor(o)||o<0||o>3600000||Double.isNaN(v)||Double.isInfinite(v)||v<0||v>1)throw new IllegalArgumentException("Invalid music clip.");
        return wire(raw.optString("id",""),(long)o,(float)v);
    }
    static JSONObject mergeStickerData(JSONObject stickers,JSONObject music)throws JSONException{
        JSONObject result=stickers==null?new JSONObject():new JSONObject(stickers.toString());
        if(!result.has("stickers"))result.put("stickers",new JSONArray());
        if(music==null)result.remove("music");else result.put("music",safeWire(music));
        return result;
    }
}
