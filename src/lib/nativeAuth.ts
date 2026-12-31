import type { AuthChangeEvent, Session, User } from "@supabase/supabase-js";
import { nativeRequest, nativeUuid, onNativeEvent, clearNativeNavigation, NativeBridgeError } from "./nativeBridge";

import { parseNativeAccessSnapshot, type NativeAccessSnapshot } from "./nativeAccessSnapshot";
type NativeReply = { session: unknown; user?: unknown; revision?: unknown; accountAccess?: unknown };
type Callback = (event: AuthChangeEvent, session: Session | null) => void | Promise<void>;
const record = (v: unknown): v is Record<string,unknown> => !!v && typeof v === "object" && !Array.isArray(v);
/** The bridge never transfers or duplicates a refresh token. Supabase Session
 * API shape requires refresh_token, so a deliberately empty compatibility
 * field is used solely in memory, never passed into GoTrue/setSession. */
export function parseNativeSession(value: unknown, now = Date.now()): Session | null {
  if (!record(value) || typeof value.access_token !== "string" || value.access_token.length > 16000 ||
      !record(value.user) || !nativeUuid(value.user.id) || value.user.is_anonymous === true ||
      (typeof value.refresh_token === "string" && value.refresh_token.length > 0) ||
      value.user.aud !== "authenticated" || value.token_type !== "bearer") return null;
  const expires = Number(value.expires_at);
  if (!Number.isFinite(expires) || expires <= now/1000 || expires > now/1000 + 86400*31) return null;
  try {
    const tokenParts=value.access_token.split(".");
    if(tokenParts.length!==3)return null;
    const body=JSON.parse(atob(tokenParts[1].replace(/-/g,"+").replace(/_/g,"/").padEnd(Math.ceil(tokenParts[1].length/4)*4,"=")));
    if(body.sub!==value.user.id||body.role!=="authenticated"||body.is_anonymous===true||
      typeof body.exp!=="number"||body.exp<=now/1000||Math.abs(expires-body.exp)>90)return null;
  }catch{return null;}
  const user: User = {
    id:value.user.id,aud:"authenticated",
    role: typeof value.user.role==="string"?value.user.role:undefined,
    email:typeof value.user.email==="string"?value.user.email:undefined,
    phone:typeof value.user.phone==="string"?value.user.phone:undefined,
    created_at:typeof value.user.created_at==="string"?value.user.created_at:"",
    updated_at:typeof value.user.updated_at==="string"?value.user.updated_at:undefined,
    email_confirmed_at:typeof value.user.email_confirmed_at==="string"?value.user.email_confirmed_at:undefined,
    phone_confirmed_at:typeof value.user.phone_confirmed_at==="string"?value.user.phone_confirmed_at:undefined,
    last_sign_in_at:typeof value.user.last_sign_in_at==="string"?value.user.last_sign_in_at:undefined,
    is_anonymous:false,
    app_metadata:record(value.user.app_metadata)?value.user.app_metadata:{},
    user_metadata:record(value.user.user_metadata)?value.user.user_metadata:{},
  };
  return { access_token:value.access_token, refresh_token:"", expires_at:expires, expires_in:Math.max(0,Math.floor(expires-now/1000)), token_type:"bearer", user };
}
const error = (e:unknown) => e instanceof NativeBridgeError ? e : new NativeBridgeError("Android authentication could not be completed.");
const unsupported = () => new NativeBridgeError("This sign-in method isn't available in this Android build. Use email and password or the website.");
let session:Session|null=null;
let accessSnapshot:NativeAccessSnapshot|null=null;
export const currentNativeAccessSnapshot=(id:string)=>session?.user.id===id&&accessSnapshot?.id===id&&accessSnapshot.expiresAt>Date.now()?accessSnapshot:null;
let initialized=false;
let initRequest:Promise<void>|null=null;
let refreshRequest:Promise<void>|null=null;
let revision=-1;
let authGeneration=0;
let localLogout=false;
let mutation=false;
let verifyAt=0;
let verifyRequest:Promise<void>|null=null;
const callbacks=new Set<Callback>();
const emit=(event:AuthChangeEvent) => {
  for(const callback of callbacks) {
    const snapshot=session;
    queueMicrotask(()=>{if(callbacks.has(callback))try{void Promise.resolve(callback(event,snapshot)).catch(()=>{});}catch{}});
  }
};
const currentSession=()=> session&&session.expires_at!>Date.now()/1000?session:null;
const install=(reply:NativeReply, source:"event"|"get"|"login"|"update"|"refresh"|"logout", expected?:number) => {
  if(expected!==undefined&&expected!==authGeneration)return;
  if(!record(reply)||!("session" in reply))throw new NativeBridgeError("Invalid Android session response.");
  const nextRevision=typeof reply.revision==="number"&&Number.isInteger(reply.revision)?reply.revision:null;
  if(nextRevision!==null&&nextRevision<revision)return;
  const next=parseNativeSession(reply.session);
  if(reply.session!==null&&!next)throw new NativeBridgeError("Android session is invalid or expired. Sign in again.");
  if(localLogout&&next&&source!=="login")return;
  if(next&&session&&next.user.id!==session.user.id&&source!=="login")return;
  if(source==="event"&&(mutation||(initialized&&!session&&next)))return; // authoritative command reply handles the change
  if(nextRevision!==null)revision=nextRevision;
  initialized=true;
  const old=session; session=next;
  if(!next||old?.user.id!==next.user.id){verifyAt=0;accessSnapshot=null;if(!next)clearNativeNavigation();}
  accessSnapshot=parseNativeAccessSnapshot(reply.accountAccess,next?.user.id??null,nextRevision);
  if(accessSnapshot)verifyAt=Math.max(verifyAt,accessSnapshot.checkedAt);
  if(!next&&old)emit("SIGNED_OUT");
  else if(next&&!old)emit("SIGNED_IN");
  else if(next&&old&&next.user.id!==old.user.id){emit("SIGNED_IN");}
  else if(next&&old&&source==="update")emit("USER_UPDATED");
  else if(next&&old&&next.access_token!==old.access_token)emit("TOKEN_REFRESHED");
};
onNativeEvent(event=>{
  if(event.event!=="session")return;
  try{install(event as NativeReply,"event");}catch{/* invalid event cannot authenticate */}
});
async function initialize(){
  if(initialized)return;
  if(!initRequest){const g=authGeneration;
    initRequest=nativeRequest<NativeReply>("session/get",{},8000).then(r=>install(r,"get",g)).finally(()=>{initRequest=null;});
  }
  await initRequest;
}
async function refresh(force=false){
  if(mutation||localLogout)return;
  await initialize();
  if(!session||(!force&&session.expires_at!>Date.now()/1000+70))return;
  if(!refreshRequest){const g=authGeneration;
    refreshRequest=nativeRequest<NativeReply>("refresh",{},8000).then(r=>install(r,"refresh",g)).catch(e=>{
      if(g===authGeneration&&session&&session.expires_at!<=Date.now()/1000){session=null;accessSnapshot=null;emit("SIGNED_OUT");}
      throw e;
    }).finally(()=>{refreshRequest=null;});
  }
  await refreshRequest;
}
const accessToken=async()=>{await initialize();await refresh();return currentSession()?.access_token??null;};
export const nativeAccessToken=()=>accessToken();

async function signIn(method:"login"|"signup"|"verifyRecovery",args:Record<string,unknown>){
  if(mutation)return {data:{session:null,user:null},error:new NativeBridgeError("Another authentication request is running.")};
  mutation=true;const g=++authGeneration;const previousLogout=localLogout;localLogout=false;
  try{
    const response=await nativeRequest<NativeReply>(method,args,35000);
    install(response,"login",g);
    const current=currentSession();
    if(method==="login"&&!current)throw new NativeBridgeError("Sign-in could not be confirmed. Please try again.");
    // A verification-required signup returns session:null and does not pretend
    // the user is authenticated. User record is not used for authorization.
    return {data:{session:current,user:current?.user??null},error:null};
  }catch(e){localLogout=previousLogout;return {data:{session:null,user:null},error:error(e)};}
  finally{mutation=false;}
}
export const nativeAuth = {
  async getSession(){try{await initialize();await refresh();return {data:{session:currentSession()},error:null};}
    catch(e){return {data:{session:null},error:error(e)};}},
  async getUser(){
    try{
      await initialize();await refresh();
      if(!currentSession())return {data:{user:null},error:null};
      if(Date.now()-verifyAt>15000&&!mutation){
        if(!verifyRequest){const g=authGeneration;verifyRequest=nativeRequest<NativeReply>("getUser").then(r=>{install(r,"get",g);if(g===authGeneration)verifyAt=Date.now();}).finally(()=>{verifyRequest=null;});}
        await verifyRequest;
      }
      return {data:{user:currentSession()?.user??null},error:null};
    }catch(e){return {data:{user:null},error:error(e)};}
  },
  onAuthStateChange(callback:Callback){
    callbacks.add(callback);void nativeAuth.getSession().then(({data,error})=>{if(!error&&callbacks.has(callback))try{void Promise.resolve(callback("INITIAL_SESSION",data.session)).catch(()=>{});}catch{}});
    return {data:{subscription:{unsubscribe:()=>callbacks.delete(callback)}}};
  },
  async signInWithPassword(args:{email?:string,password?:string}){
    if(typeof args.email!=="string"||typeof args.password!=="string")return {data:{session:null,user:null},error:unsupported()};
    return signIn("login",{email:args.email,password:args.password});
  },
  async signUp(args:{email?:string,password?:string,options?:{data?:Record<string,unknown>}}){
    const data=args.options?.data;
    if(typeof args.email!=="string"||typeof args.password!=="string"||!data)return {data:{session:null,user:null},error:unsupported()};
    return signIn("signup",{email:args.email,password:args.password,username:data.username,displayName:data.display_name,dob:data.date_of_birth});
  },
  async refreshSession(){try{await refresh(true);return {data:{session:currentSession(),user:currentSession()?.user??null},error:null};}catch(e){return {data:{session:null,user:null},error:error(e)};}},
  async signOut(){
    // Be fail-closed locally before native revokes the authenticated device/session.
    if(mutation)return {error:new NativeBridgeError("Finish the current authentication request first.")};
    mutation=true;localLogout=true;++authGeneration;session=null;accessSnapshot=null;initialized=true;verifyAt=0;clearNativeNavigation();emit("SIGNED_OUT");
    try{const result=await nativeRequest<NativeReply>("logout");if(!record(result)||result.session!==null)throw new NativeBridgeError("Android logout was not confirmed. Please try again.");if(typeof result.revision==="number")revision=Math.max(revision,result.revision);return {error:null};}
    catch(e){return {error:error(e)};}
    finally{mutation=false;}
  },
  async updateUser(args:{email?:string,password?:string,phone?:string}){
    if(mutation)return {data:{user:null},error:new NativeBridgeError("Another authentication request is running.")};
    if(!currentSession())return {data:{user:null},error:new NativeBridgeError("Sign in again.")};
    const fields:Record<string,unknown>={};for(const key of ["email","password"] as const){if(typeof args[key]==="string")fields[key]=args[key];}
    if(!Object.keys(fields).length)return {data:{user:null},error:unsupported()};
    mutation=true;const g=++authGeneration;
    try{install(await nativeRequest<NativeReply>("updateUser",fields),"update",g);return {data:{user:currentSession()?.user??null},error:null};}
    catch(e){return {data:{user:null},error:error(e)};}finally{mutation=false;}
  },
  async resetPasswordForEmail(email:string){try{await nativeRequest("recovery/request",{email});return {data:{},error:null};}catch(e){return {data:{},error:error(e)};}},
  async signInWithOAuth(){return {data:{url:null,provider:null},error:unsupported()};},
  async signInWithOtp(){return {data:{session:null,user:null},error:unsupported()};},
  async verifyOtp(args:{email?:string,token?:string,type?:string}){
    
    return {data:{session:null,user:null},error:unsupported()};
  },
};
