import {useEffect,useState} from "react";
import {supabase} from "@/integrations/supabase/client";
export const PRIVATE_CIRCLE_BUCKET="circle-media";
const PREFIX="circle-media:";
const UUID="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
const assetPattern=new RegExp("^"+UUID+"\\.(jpg|png|webp|gif|mp4|webm)$");
const uuidPattern=new RegExp("^"+UUID+"$");
export const isPrivateCircleReference=(value:unknown):value is string=>typeof value==="string"&&value.startsWith(PREFIX);
export const mimeExtensions:Record<string,string>={"image/jpeg":"jpg","image/png":"png","image/webp":"webp","image/gif":"gif","video/mp4":"mp4","video/webm":"webm"};
export function privatePath(ref:unknown,groupId:string,userId:string,postId:string){
 if(!isPrivateCircleReference(ref)||![groupId,userId,postId].every(id=>uuidPattern.test(id)))return null;
 const prefix=PREFIX+groupId+"/"+userId+"/"+postId+"/";
 return ref.startsWith(prefix)&&assetPattern.test(ref.slice(prefix.length))?ref.slice(PREFIX.length):null;
}
export function newPrivateReference(circle:string,user:string,post:string,mime:string){
 if(![circle,user,post].every(id=>uuidPattern.test(id))||!mimeExtensions[mime])throw new Error("Unsupported private attachment");
 return PREFIX+circle+"/"+user+"/"+post+"/"+crypto.randomUUID()+"."+mimeExtensions[mime];
}
/** Private media is fetched with the authenticated Storage API, not a public URL
 * or persisted signed token. Object URLs are per component/account, revoked on
 * unmount/signout and membership recheck. Already-viewed bytes cannot be revoked. */
export function useCircleMedia(post:any,circle:any,userId?:string){
 const ref=post?.media_url as string|undefined,group=post?.group_id||circle?.id,author=post?.user_id,id=post?.id,privacy=circle?.privacy;
 const path=privatePath(ref,group,author,id);
 const key=userId+"|"+group+"|"+id+"|"+ref+"|"+privacy;
 const [resolved,setResolved]=useState<{key:string,url:string|null}|null>(null);
 useEffect(()=>{
   if(!path||!userId||privacy!=="private")return;
   let cancelled=false,objectUrl:string|null=null;
   const revoke=()=>{if(objectUrl){URL.revokeObjectURL(objectUrl);objectUrl=null;}setResolved(old=>old?.key===key?{key,url:null}:old);};
   const membership=async()=>{
     const {data:{session}}=await supabase.auth.getSession();
     if(session?.user.id!==userId)return false;
     const {data,error}=await supabase.from("community_group_members").select("id").eq("group_id",group).eq("user_id",userId).maybeSingle();
     return !error&&!!data;
   };
   const load=async()=>{
     try{
       if(!await membership()||cancelled)return;
       const {data,error}=await supabase.storage.from(PRIVATE_CIRCLE_BUCKET).download(path);
       if(cancelled||error||!data||!await membership()||cancelled)return;
       objectUrl=URL.createObjectURL(data);setResolved({key,url:objectUrl});
     }catch{if(!cancelled)revoke()}
   };
   void load();
   const {data:{subscription}}=supabase.auth.onAuthStateChange((_event,session)=>{
     if(session?.user.id!==userId){cancelled=true;revoke();}
   });
   const t=window.setInterval(()=>{void membership().then(ok=>{if(!ok&&!cancelled){cancelled=true;revoke();}}).catch(()=>{if(!cancelled){cancelled=true;revoke();}})},30000);
   return ()=>{cancelled=true;window.clearInterval(t);subscription.unsubscribe();if(objectUrl)URL.revokeObjectURL(objectUrl);};
 },[path,userId,key,privacy,group]);
 if(!ref)return {url:null,privateMedia:false};
 if(isPrivateCircleReference(ref))return {url:resolved?.key===key?resolved.url:null,privateMedia:true};
 // Never render a legacy public attachment as private.
 return {url:privacy==="public"&&/^https:\/\//i.test(ref)?ref:null,privateMedia:false};
}
/** Remove only an author's own validated private attachment. The post row must
 * already be removed; Storage RLS refuses deletion of still-linked objects. */
export async function cleanupPrivateCircleAttachment(post:any,userId?:string){
 if(!post||post.user_id!==userId||!isPrivateCircleReference(post.media_url))return;
 const path=privatePath(post.media_url,post.group_id,post.user_id,post.id);
 if(!path)throw new Error("Invalid private attachment reference");
 const {error}=await supabase.storage.from(PRIVATE_CIRCLE_BUCKET).remove([path]);if(error)throw error;
}
