// FCM HTTP v1: server-only service credential, short-lived OAuth access token.
// This module never uses Firebase web/VAPID credentials.
export type ServiceAccount = {project_id:string;client_email:string;private_key:string;type?:string};
export type FcmData = {notification_id:string;recipient_id:string;type:string;expires_at:string};
const TOKEN_URL="https://oauth2.googleapis.com/token", PROJECT="prangon-official";
const enc=new TextEncoder();
const b64=(x:Uint8Array)=>btoa(String.fromCharCode(...x)).replaceAll("+","-").replaceAll("/","_").replace(/=+$/,"");
const jsonPart=(x:unknown)=>b64(enc.encode(JSON.stringify(x)));
export function parseCredential(raw:string|undefined):ServiceAccount|null{
  if(!raw)return null;
  try{
    const c=JSON.parse(raw) as ServiceAccount;
    if(c.type!=="service_account"||c.project_id!==PROJECT||typeof c.client_email!=="string"||!c.client_email.endsWith(".iam.gserviceaccount.com")||
      typeof c.private_key!=="string"||!c.private_key.startsWith("-----BEGIN PRIVATE KEY-----")||!c.private_key.includes("-----END PRIVATE KEY-----"))return null;
    return c;
  }catch{return null;}
}
export function createFcmSender(credential:ServiceAccount,fetcher:typeof fetch=fetch){
  let accessToken="",expiresAt=0,pending:Promise<string>|null=null;
  const getToken=async():Promise<string>=>{
    if(accessToken&&Date.now()<expiresAt-60_000)return accessToken;
    if(pending)return pending;
    pending=(async()=>{
      const pem=credential.private_key.replace("-----BEGIN PRIVATE KEY-----","").replace("-----END PRIVATE KEY-----","").replace(/\s/g,"");
      const key=await crypto.subtle.importKey("pkcs8",Uint8Array.from(atob(pem),c=>c.charCodeAt(0)),{name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"},false,["sign"]);
      const now=Math.floor(Date.now()/1000);
      const unsigned=jsonPart({alg:"RS256",typ:"JWT"})+"."+jsonPart({iss:credential.client_email,scope:"https://www.googleapis.com/auth/firebase.messaging",aud:TOKEN_URL,iat:now,exp:now+3600});
      const signature=b64(new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5",key,enc.encode(unsigned))));
      const r=await fetcher(TOKEN_URL,{method:"POST",headers:{"Content-Type":"application/x-www-form-urlencoded"},body:new URLSearchParams({grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:unsigned+"."+signature}),signal:AbortSignal.timeout(12_000)});
      if(!r.ok)throw new Error("FCM OAuth unavailable");
      const j=await r.json();if(typeof j.access_token!=="string"||!Number.isFinite(j.expires_in))throw new Error("FCM OAuth invalid");
      accessToken=j.access_token;expiresAt=Date.now()+Math.min(3600,j.expires_in)*1000;return accessToken;
    })().finally(()=>{pending=null;});
    return pending;
  };
  const send=async(token:string,data:FcmData,ttl:number)=>{
    const auth=await getToken();
    let r:Response;
    try{
      r=await fetcher(`https://fcm.googleapis.com/v1/projects/${PROJECT}/messages:send`,{method:"POST",
        headers:{"Content-Type":"application/json","Authorization":"Bearer "+auth},
        // Data-only; app itself verifies signed-in recipient & local consent.
        body:JSON.stringify({message:{token,data,android:{priority:["message","incoming_call"].includes(data.type)?"HIGH":"NORMAL",ttl:`${Math.max(0,Math.min(3600,Math.floor(ttl)))}s`}}}),
        signal:AbortSignal.timeout(12_000)});
    }catch{return {accepted:false,stale:false,retry:true,code:"network"};}
    if(r.ok)return {accepted:true,stale:false,retry:false,code:"accepted"};
    let detail="";try{const j=await r.json();for(const d of (j?.error?.details||[]))if(d?.["@type"]==="type.googleapis.com/google.firebase.fcm.v1.FcmError")detail=String(d.errorCode||"");}catch{/* generic result only */}
    if(detail==="UNREGISTERED")return {accepted:false,stale:true,retry:false,code:"unregistered"};
    if(r.status===401){accessToken="";expiresAt=0;return {accepted:false,stale:false,retry:true,code:"oauth_rejected"};}
    if(r.status===429||r.status>=500)return {accepted:false,stale:false,retry:true,code:"provider_retry"};
    return {accepted:false,stale:false,retry:false,code:"provider_rejected"};
  };
  return {send};
}
