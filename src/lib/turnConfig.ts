// Pure parser for independently testing untrusted Edge responses.
export const stunOnly:RTCConfiguration={iceServers:[{urls:"stun:stun.l.google.com:19302"},{urls:"stun:stun1.l.google.com:19302"}]};
export type RelayState="available"|"not_configured"|"unavailable"|"rate_limited"|"forbidden";
export type RelayConfig={configuration:RTCConfiguration;relay:RelayState};
const STUN=new Set(["stun:stun.cloudflare.com:3478","stun:stun.cloudflare.com:443"]);
const TURN=new Set(["turn:turn.cloudflare.com:3478?transport=udp","turn:turn.cloudflare.com:3478?transport=tcp","turns:turn.cloudflare.com:5349?transport=tcp","turn:turn.cloudflare.com:443?transport=udp","turn:turn.cloudflare.com:80?transport=tcp","turns:turn.cloudflare.com:443?transport=tcp"]);
const reasons=new Set(["not_configured","unavailable","provider_unavailable","rate_limited","forbidden"]);
export const fallback=(relay:RelayState="unavailable"):RelayConfig=>({configuration:{...stunOnly,iceTransportPolicy:"all"},relay});
// Credentials stay in this call's PeerConnection configuration only. No
// browser storage, query cache, logs, URL parameters, or persistent key.
export function parseRelayResponse(value:unknown,now=Date.now()):RelayConfig{
 if(!value||typeof value!=="object")return fallback();
 const body=value as {relayAvailable?:unknown;reason?:unknown;expiresAt?:unknown;iceServers?:unknown};
 if(body.relayAvailable!==true){
  const reason=typeof body.reason==="string"&&reasons.has(body.reason)?body.reason:"unavailable";
  return fallback(reason==="provider_unavailable"?"unavailable":reason as RelayState);
 }
 if(typeof body.expiresAt!=="number"||body.expiresAt<now+60_000||body.expiresAt>now+21_900_000||!Array.isArray(body.iceServers)||body.iceServers.length>8)return fallback();
 const servers:RTCIceServer[]=[];let relay=false;
 for(const server of body.iceServers){
  if(!server||typeof server!=="object")return fallback();
  const urls=typeof server.urls==="string"?[server.urls]:server.urls;
  if(!Array.isArray(urls)||urls.length===0||urls.length>12||urls.some((u:unknown)=>typeof u!=="string"))return fallback();
  if(urls.every((u:string)=>STUN.has(u))){servers.push({urls});continue;}
  if(!urls.every((u:string)=>TURN.has(u))||typeof server.username!=="string"||!server.username||server.username.length>126||
     typeof server.credential!=="string"||!server.credential||server.credential.length>512||/[\u0000-\u001f\u007f]/.test(server.username+server.credential))return fallback();
  servers.push({urls,username:server.username,credential:server.credential});relay=true;
 }
 if(!relay)return fallback();
 // Prefer direct routes when possible, fall through to provider relay on
 // restricted networks. Presence of credentials is not proof a relay was used.
 return {configuration:{iceServers:[...(stunOnly.iceServers||[]),...servers],iceTransportPolicy:"all"},relay:"available"};
}
export const relayUnavailableMessage=(relay:RelayState)=>relay==="available"?"":relay==="not_configured"?"Call relay is not configured. Calls may not connect on some networks.":"Call relay unavailable. Trying a direct connection.";
