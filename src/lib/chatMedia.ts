import { supabase } from "@/integrations/supabase/client";
import { useEffect,useState } from "react";

const PREFIX="chat-media://";
const pathRe=/^(direct|group)\/[0-9a-f-]{36}\/[0-9a-f-]{36}\/[0-9a-f-]{36}\/[A-Za-z0-9][A-Za-z0-9._-]{0,119}$/;
export const chatMediaPath=(value?:string|null)=>{if(!value?.startsWith(PREFIX))return null;const path=value.slice(PREFIX.length);return pathRe.test(path)?path:null;};
export const isPrivateChatMedia=(value?:string|null)=>!!chatMediaPath(value);
export const attachmentName=(value?:string|null)=>chatMediaPath(value)?.split("/").pop();
export const safeFilename=(name:string)=>name.normalize("NFKD").replace(/[^A-Za-z0-9._-]/g,"_").replace(/^[^A-Za-z0-9]+/,"").slice(0,120)||"attachment.bin";
export async function uploadPrivateChatMedia(conversationId:string,userId:string,messageId:string,file:File,group=false){
 if(file.size<=0||file.size>20*1024*1024)throw new Error("Choose a file up to 20 MB.");
 const path=`${group?"group":"direct"}/${conversationId}/${userId}/${messageId}/${safeFilename(file.name)}`;
 if(!pathRe.test(path))throw new Error("Invalid attachment path");
 const {error}=await supabase.storage.from("chat-media").upload(path,file,{contentType:file.type||"application/octet-stream",upsert:false});
 if(error)throw error;return {path,ref:PREFIX+path};
}
export async function resolveChatMedia(value?:string|null):Promise<string|null>{
 if(!value)return null;
 const path=chatMediaPath(value);
 if(path){const {data,error}=await supabase.storage.from("chat-media").createSignedUrl(path,90);if(error)return null;return data.signedUrl;}
 try{const url=new URL(value);return url.protocol==="https:"||url.protocol==="http:"?url.href:null;}catch{return null;}
}
// Refresh signed paths only while actually mounted/visible. No localStorage,
// durable cache or signed URL persisted to messages.
export function useChatMediaUrls(values:readonly (string|null|undefined)[],viewer?:string){
 const [state,setState]=useState<{scope:string;urls:Record<string,string>}>({scope:"",urls:{}});
 const paths=[...new Set(values.filter((v):v is string=>!!v&&isPrivateChatMedia(v)))].sort(),scope=(viewer||"")+":"+paths.join(",");
 useEffect(()=>{let active=true;let busy=false;const load=async()=>{if(!viewer||!paths.length||busy)return;busy=true;try{const urls:Record<string,string>={};for(let i=0;i<paths.length;i+=40){const part=paths.slice(i,i+40).map(ref=>chatMediaPath(ref)!);const {data,error}=await supabase.storage.from("chat-media").createSignedUrls(part,90);if(!error)for(const result of data||[]){if(result.path&&result.signedUrl)urls[PREFIX+result.path]=result.signedUrl;}}if(active)setState({scope,urls});}finally{busy=false;}};void load();const timer=window.setInterval(()=>{if(document.visibilityState==="visible")void load();},60_000);return()=>{active=false;window.clearInterval(timer);};},[scope]);
 return (ref?:string|null):string|null=>{if(!ref)return null;if(isPrivateChatMedia(ref))return state.scope===scope?state.urls[ref]||null:null;try{const url=new URL(ref);return ["https:","http:"].includes(url.protocol)?url.href:null;}catch{return null;}};
}
