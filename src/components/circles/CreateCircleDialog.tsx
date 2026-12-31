import { useEffect, useRef, useState } from "react";
import * as Dialog from "@radix-ui/react-dialog";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { X, ImagePlus, Camera, Globe, Lock, Check, Loader2 } from "lucide-react";
import "./CirclesUI.css";

const CATEGORIES=["General","Technology","Education","Gaming","Business","Science","Lifestyle","Sports","Music","Art","Health","Travel"];
interface Props{open:boolean;onOpenChange:(v:boolean)=>void;userId?:string}
function useFilePreview(file:File|null){
 const [url,setUrl]=useState<string|null>(null);
 useEffect(()=>{if(!file){setUrl(null);return}const next=URL.createObjectURL(file);setUrl(next);return()=>URL.revokeObjectURL(next)},[file]);
 return url;
}
export const CreateCircleDialog=({open,onOpenChange,userId}:Props)=>{
 const queryClient=useQueryClient();
 const [name,setName]=useState(""),[description,setDescription]=useState(""),[category,setCategory]=useState("General"),[privacy,setPrivacy]=useState("public");
 const [cover,setCover]=useState<File|null>(null),[icon,setIcon]=useState<File|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState("");
 const coverInput=useRef<HTMLInputElement>(null),iconInput=useRef<HTMLInputElement>(null),prior=useRef<HTMLElement|null>(null);
 const coverUrl=useFilePreview(cover),iconUrl=useFilePreview(icon);
 const close=()=>{if(busy)return;onOpenChange(false)};
 useEffect(()=>{if(!open){setName("");setDescription("");setCategory("General");setPrivacy("public");setCover(null);setIcon(null);setError("")}},[open]);
 const selectImage=(e:React.ChangeEvent<HTMLInputElement>,set:(f:File|null)=>void)=>{
  const file=e.target.files?.[0];e.target.value="";
  if(!file)return;
  if(!file.type.startsWith("image/")||file.size>15*1024*1024){setError("Choose an image up to 15 MB.");return}
  setError("");set(file);
 };
 const create=async()=>{
  if(privacy==="private"&&(cover||icon)){setError("Private circles cannot use public cover or logo pictures.");return}
  if(!name.trim()||!userId||busy)return;setBusy(true);setError("");
  try{
   const uploaded:Array<{bucket:"banners"|"avatars";path:string}>=[];
   const upload=async(file:File|null,bucket:"banners"|"avatars")=>{
    if(!file)return null;
    const parts=file.name.split("."),ext=(parts.length>1?parts.pop():"png")?.replace(/[^a-z0-9]/gi,"")||"png",path=`${userId}/circles/${crypto.randomUUID()}.${ext}`;
    const {error}=await supabase.storage.from(bucket).upload(path,file,{upsert:false});if(error)throw error;
    uploaded.push({bucket,path});return supabase.storage.from(bucket).getPublicUrl(path).data.publicUrl;
   };
   let circle:any;
   try{
    const banner_url=await upload(cover,"banners"),logo_url=await upload(icon,"avatars");
    const {data,error}=await supabase.from("community_groups").insert({name:name.trim(),description:description.trim(),category,privacy,created_by:userId,banner_url,logo_url}).select().single();
    if(error||!data)throw error||new Error("Could not create circle");circle=data;
   }catch(e){await Promise.allSettled(uploaded.map(({bucket,path})=>supabase.storage.from(bucket).remove([path])));throw e}
   const {error:membershipError}=await supabase.from("community_group_members").insert({group_id:circle.id,user_id:userId,role:"admin"});
   await queryClient.invalidateQueries({queryKey:["circles"]});
   if(membershipError&&membershipError.code!=="23505"){toast({title:"Circle created, but membership setup failed",description:membershipError.message,variant:"destructive"})}
   else toast({title:"Circle created!"});
   onOpenChange(false);
  }catch(e){const message=(e as Error)?.message||"Couldn't create circle. Try again.";setError(message);toast({title:"Couldn't create circle",description:message,variant:"destructive"})}
  finally{setBusy(false)}
 };
 return <Dialog.Root open={open} onOpenChange={v=>{if(!busy)onOpenChange(v)}}><Dialog.Portal>
  <Dialog.Overlay className="pc-create-overlay"/>
  <Dialog.Content className="pc-create-sheet" onEscapeKeyDown={e=>{if(busy)e.preventDefault()}} onPointerDownOutside={e=>{if(busy)e.preventDefault()}}
   onOpenAutoFocus={e=>{e.preventDefault();prior.current=document.activeElement as HTMLElement;document.getElementById("pc-new-close")?.focus()}} onCloseAutoFocus={e=>{e.preventDefault();if(prior.current?.isConnected)prior.current.focus()}}>
   <div className="pc-create-grip" aria-hidden="true"/>
   <header className="pc-create-header"><Dialog.Close id="pc-new-close" className="pc-create-dismiss" aria-label="Cancel creating circle" disabled={busy}><X/></Dialog.Close><Dialog.Title>New circle</Dialog.Title><button className="pc-create-done" disabled={busy||!name.trim()||!userId} onClick={()=>void create()}>{busy?<Loader2 className="animate-spin"/>:"Create"}</button></header>
   <Dialog.Description className="sr-only">Choose circle details and optional photos.</Dialog.Description>
   <div className="pc-create-scroll">
    {privacy==="public"?<div className="pc-new-visuals">
     <button className="pc-new-cover" aria-label="Choose cover photo" disabled={busy} onClick={()=>coverInput.current?.click()}>{coverUrl?<img src={coverUrl} alt="Cover preview"/>:<><ImagePlus/><span>Add cover</span></>}</button>
     <button className="pc-new-icon" aria-label="Choose circle icon" disabled={busy} onClick={()=>iconInput.current?.click()}>{iconUrl?<img src={iconUrl} alt="Circle icon preview"/>:<Camera/>}</button>
     {cover&&<button className="pc-remove-cover" aria-label="Remove cover" disabled={busy} onClick={()=>setCover(null)}><X/></button>}
     {icon&&<button className="pc-remove-icon" aria-label="Remove circle icon" disabled={busy} onClick={()=>setIcon(null)}><X/></button>}
     <span className="pc-new-image-note">Cover and icon are optional</span>
     <input ref={coverInput} data-testid="new-circle-cover-input" type="file" accept="image/*" hidden onChange={e=>selectImage(e,setCover)}/>
     <input ref={iconInput} data-testid="new-circle-icon-input" type="file" accept="image/*" hidden onChange={e=>selectImage(e,setIcon)}/>
    </div>:<p className="pc-new-image-note">Private circles use text details only; cover and icon are disabled.</p>}
    <label className="pc-create-label">Circle details</label>
    <div className="pc-create-group">
     <label className="pc-create-field"><span>Name</span><input data-glass="off" aria-label="Circle name" placeholder="Circle name" value={name} maxLength={50} disabled={busy} onChange={e=>setName(e.target.value)}/></label>
     <label className="pc-create-field pc-create-description"><span>Description</span><textarea data-glass="off" aria-label="Circle description" placeholder="Optional" value={description} maxLength={200} rows={2} disabled={busy} onChange={e=>setDescription(e.target.value)}/></label>
     <label className="pc-create-field"><span>Category</span><select aria-label="Category" value={category} disabled={busy} onChange={e=>setCategory(e.target.value)}>{CATEGORIES.map(c=><option key={c}>{c}</option>)}</select></label>
    </div>
    <label className="pc-create-label">Visibility</label>
    <div className="pc-create-group" role="radiogroup" aria-label="Circle visibility">{[{value:"public",label:"Public",description:"People can discover and join",Icon:Globe},{value:"private",label:"Private",description:"Join by invitation",Icon:Lock}].map(({value,label,description,Icon})=><button key={value} role="radio" aria-checked={privacy===value} className="pc-create-visibility" disabled={busy} onClick={()=>{setPrivacy(value);if(value==="private"){setCover(null);setIcon(null)}}}><Icon/><span><strong>{label}</strong><small>{description}</small></span>{privacy===value&&<Check className="pc-create-check"/>}</button>)}</div>
    {error&&<p className="pc-create-error" role="alert">{error}</p>}
   </div>
  </Dialog.Content>
 </Dialog.Portal></Dialog.Root>;
};
