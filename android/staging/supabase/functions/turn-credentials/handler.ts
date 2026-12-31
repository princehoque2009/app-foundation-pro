// Pure handler, dependency-injected for isolated tests. No secrets or provider
// response bodies are logged; caller cannot supply arbitrary TURN host or TTL.
export const TURN_TTL_SECONDS = 21_720; // max accepted call (6 hours) + ring and clock margin
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ALLOWED_STUN=new Set(["stun:stun.cloudflare.com:3478","stun:stun.cloudflare.com:443"]);
const ALLOWED_TURN=new Set([
 "turn:turn.cloudflare.com:3478?transport=udp","turn:turn.cloudflare.com:3478?transport=tcp",
 "turns:turn.cloudflare.com:5349?transport=tcp","turn:turn.cloudflare.com:443?transport=udp",
 "turn:turn.cloudflare.com:80?transport=tcp","turns:turn.cloudflare.com:443?transport=tcp",
]);
type User={id:string;isAnonymous:boolean};
type Reserve="allowed"|"forbidden"|"limited"|"unavailable";
type IceServer={urls:string[];username?:string;credential?:string};
type Dependencies={
  authenticate:(token:string)=>Promise<User|null>;
  reserve:(actor:string,call:string,peer:string)=>Promise<Reserve>;
  fetchProvider:typeof fetch;
  keyId?:string;
  keySecret?:string;
  now?:()=>number;
};
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, apikey, x-client-info, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
const headers={...cors,"Cache-Control":"private, no-store, max-age=0","Pragma":"no-cache","Content-Type":"application/json","X-Content-Type-Options":"nosniff"};
const json=(body:unknown,status=200)=>new Response(JSON.stringify(body),{status,headers});
function safeIceServers(value:unknown):IceServer[]|null{
 if(!value||typeof value!=="object")return null;
 const input=(value as {iceServers?:unknown}).iceServers;
 if(!Array.isArray(input)||input.length===0||input.length>8)return null;
 const result:IceServer[]=[];let turn=false;
 for(const item of input){
  if(!item||typeof item!=="object")return null;
  const raw=item as {urls?:unknown;username?:unknown;credential?:unknown};
  const urls=typeof raw.urls==="string"?[raw.urls]:raw.urls;
  if(!Array.isArray(urls)||urls.length===0||urls.length>12||urls.some(u=>typeof u!=="string"))return null;
  const typed=urls as string[];
  if(typed.every(u=>ALLOWED_STUN.has(u))){result.push({urls:[...new Set(typed)]});continue;}
  if(!typed.every(u=>ALLOWED_TURN.has(u))||typeof raw.username!=="string"||raw.username.length<1||raw.username.length>126||
   typeof raw.credential!=="string"||raw.credential.length<1||raw.credential.length>512||
   /[\u0000-\u001f\u007f]/.test(raw.username+raw.credential))return null;
  result.push({urls:[...new Set(typed)],username:raw.username,credential:raw.credential});turn=true;
 }
 return turn?result:null;
}
async function boundedJson(response:Response,size:number):Promise<unknown>{
 if(!response.body)return null;
 const reader=response.body.getReader();const decoder=new TextDecoder();let bytes=0,text="";
 try{while(true){const part=await reader.read();if(part.done)break;bytes+=part.value.byteLength;if(bytes>size){await reader.cancel();return null;}text+=decoder.decode(part.value,{stream:true});}text+=decoder.decode();return JSON.parse(text);}
 catch{return null;}finally{reader.releaseLock();}
}
export function makeTurnHandler(deps:Dependencies){
 return async (request:Request):Promise<Response>=>{
  if(request.method==="OPTIONS")return new Response(null,{status:204,headers:{...cors,"Cache-Control":"no-store"}});
  if(request.method!=="POST")return json({error:"Method not allowed"},405);
  const auth=request.headers.get("Authorization")||"",m=auth.match(/^Bearer ([^\s]{1,8192})$/i);
  if(!m)return json({error:"Unauthorized"},401);
  let actor:User|null;
  try{actor=await deps.authenticate(m[1]);}catch{return json({error:"Unauthorized"},401);}
  if(!actor||actor.isAnonymous||!UUID.test(actor.id))return json({error:"Unauthorized"},401);
  const body=await boundedJson(new Response(request.body),4096);
  if(!body||typeof body!=="object"||Array.isArray(body))return json({error:"Invalid call request"},400);
  const obj=body as Record<string,unknown>;
  if(Object.keys(obj).some(k=>!["callId","peerId"].includes(k))||typeof obj.callId!=="string"||typeof obj.peerId!=="string"||!UUID.test(obj.callId)||!UUID.test(obj.peerId)||obj.peerId.toLowerCase()===actor.id.toLowerCase())return json({error:"Invalid call request"},400);
  const key=deps.keyId?.trim()||"",secret=deps.keySecret?.trim()||"";
  if(!/^[a-f0-9]{32}$/i.test(key)||!secret||secret.length>1024||/\s/.test(secret))return json({relayAvailable:false,reason:"not_configured"});
  let reservation:Reserve;
  try{reservation=await deps.reserve(actor.id,obj.callId,obj.peerId);}catch{return json({relayAvailable:false,reason:"unavailable"});}
  if(reservation==="forbidden")return json({relayAvailable:false,reason:"forbidden"},403);
  if(reservation==="limited")return json({relayAvailable:false,reason:"rate_limited"},429);
  if(reservation!=="allowed")return json({relayAvailable:false,reason:"unavailable"});
  const controller=new AbortController();const timer=setTimeout(()=>controller.abort(),5000);
  try{
   const response=await deps.fetchProvider(`https://rtc.live.cloudflare.com/v1/turn/keys/${encodeURIComponent(key)}/credentials/generate-ice-servers`,{
    method:"POST",headers:{"Authorization":`Bearer ${secret}`,"Content-Type":"application/json"},body:JSON.stringify({ttl:TURN_TTL_SECONDS}),signal:controller.signal,redirect:"error",
   });
   if(!response.ok)return json({relayAvailable:false,reason:"provider_unavailable"});
   const iceServers=safeIceServers(await boundedJson(response,16_384));if(!iceServers)return json({relayAvailable:false,reason:"provider_unavailable"});
   return json({relayAvailable:true,expiresAt:(deps.now||Date.now)()+TURN_TTL_SECONDS*1000,iceServers});
  }catch{return json({relayAvailable:false,reason:"provider_unavailable"});}
  finally{clearTimeout(timer);}
 };
}
