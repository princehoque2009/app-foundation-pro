package app.prangon.android;

import org.json.*;
import java.util.*;

/** In-memory, per-call, allowlisted ICE server config. No static TURN secret.
 * The presence of a relay credential is not proof the selected route is relay. */
final class NativeTurnConfig {
    private static final Set<String> STUN=new HashSet<>(Arrays.asList("stun:stun.cloudflare.com:3478","stun:stun.cloudflare.com:443"));
    private static final Set<String> TURN=new HashSet<>(Arrays.asList(
        "turn:turn.cloudflare.com:3478?transport=udp","turn:turn.cloudflare.com:3478?transport=tcp",
        "turns:turn.cloudflare.com:5349?transport=tcp","turn:turn.cloudflare.com:443?transport=udp",
        "turn:turn.cloudflare.com:80?transport=tcp","turns:turn.cloudflare.com:443?transport=tcp"));
    static final class Server {
        final List<String> urls;final String username,credential;
        Server(List<String> urls,String username,String credential){this.urls=Collections.unmodifiableList(new ArrayList<>(urls));this.username=username;this.credential=credential;}
        @Override public String toString(){return "ICE server (credentials omitted)";}
    }
    final boolean relayAvailable;final String reason;final List<Server> servers;final long expiresAt;
    private NativeTurnConfig(boolean relay,String reason,List<Server> servers,long expiry){this.relayAvailable=relay;this.reason=reason;this.servers=Collections.unmodifiableList(new ArrayList<>(servers));this.expiresAt=expiry;}
    static NativeTurnConfig fallback(String reason){
        if(!Arrays.asList("not_configured","unavailable","provider_unavailable","rate_limited","forbidden").contains(reason))reason="unavailable";
        return new NativeTurnConfig(false,reason,Collections.emptyList(),0);
    }
    static NativeTurnConfig parse(Object value,long now){
        if(!(value instanceof JSONObject))return fallback("unavailable");JSONObject body=(JSONObject)value;
        if(!body.optBoolean("relayAvailable",false))return fallback(body.optString("reason","unavailable"));
        long expiration=body.optLong("expiresAt",0);JSONArray all=body.optJSONArray("iceServers");
        if(expiration<now+60000||expiration>now+21900000||all==null||all.length()==0||all.length()>8)return fallback("unavailable");
        List<Server> servers=new ArrayList<>();boolean foundTurn=false;
        for(int i=0;i<all.length();i++){
            JSONObject item=all.optJSONObject(i);if(item==null)return fallback("unavailable");Object raw=item.opt("urls");JSONArray values=raw instanceof JSONArray?(JSONArray)raw:raw instanceof String?new JSONArray().put(raw):null;
            if(values==null||values.length()==0||values.length()>12)return fallback("unavailable");
            List<String> urls=new ArrayList<>();boolean allStun=true,allTurn=true;
            for(int k=0;k<values.length();k++){Object v=values.opt(k);if(!(v instanceof String))return fallback("unavailable");String url=(String)v;urls.add(url);allStun&=STUN.contains(url);allTurn&=TURN.contains(url);}
            if(allStun){servers.add(new Server(urls,null,null));continue;}
            if(!allTurn)return fallback("unavailable");Object user=item.opt("username"),pass=item.opt("credential");
            if(!(user instanceof String)||!(pass instanceof String))return fallback("unavailable");
            String u=(String)user,p=(String)pass;
            if(u.isEmpty()||u.length()>126||p.isEmpty()||p.length()>512||hasControl(u)||hasControl(p))return fallback("unavailable");
            servers.add(new Server(urls,u,p));foundTurn=true;
        }
        return foundTurn?new NativeTurnConfig(true,"available",servers,expiration):fallback("unavailable");
    }
    private static boolean hasControl(String s){for(int i=0;i<s.length();i++)if(s.charAt(i)<32||s.charAt(i)==127)return true;return false;}
    String diagnosis(){return relayAvailable?"Relay available · actual route depends on network":reason.equals("not_configured")?"Relay not configured · STUN only":"Relay unavailable · STUN only";}
    @Override public String toString(){return "ICE configuration: "+diagnosis();}
}
