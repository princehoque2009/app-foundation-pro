import { supabase } from "@/integrations/supabase/client";
import { encryptText, decryptText, isEncrypted } from "@/lib/chatCrypto";
import { chatMediaPath } from "@/lib/chatMedia";

// Remove the staged schema cast once generated database types are refreshed.
const db = supabase as any;
export const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const PAGE_SIZE = 40;
export type GroupMessage = { id: string; group_id: string; sender_id: string; content: string|null; media_url: string|null; media_type: string|null; reply_to_id: string|null; created_at: string; is_deleted: boolean; text: string };
type Reaction = { message_id: string; user_id: string; reaction: string };
export function groupError(error: any) {
  if (["42P01","42883","PGRST202","PGRST205"].includes(error?.code)) return "Group messaging is not available yet. Please try again later.";
  if (["42501","PGRST116"].includes(error?.code)) return "You do not have access to this group or action.";
  return "Could not complete the request. Please try again.";
}
export async function createGroup(id:string,name:string,description:string,members:string[]) {
  const {data,error}=await db.rpc("create_chat_group",{p_id:id,p_name:name.trim(),p_description:description.trim(),p_members:members});
  if(error)throw error;
  if(data!==id)throw new Error("Group creation not confirmed");
  return {id};
}
export async function groupInfo(id:string,viewer:string) {
  if(!UUID.test(id)) throw new Error("Invalid group");
  const {data:members,error:memberError}=await db.from("chat_group_members").select("role,user_id").eq("group_id",id);
  if(memberError)throw memberError;
  if(!members?.some((m:any)=>m.user_id===viewer))throw {code:"42501"};
  const [{data:group,error:gErr},{data:profiles,error:pErr}]=await Promise.all([
    db.from("chat_groups").select("id,name,description,avatar_url,created_by").eq("id",id).single(),
    db.from("profiles").select("id,username,display_name,avatar_url").in("id",members.map((m:any)=>m.user_id))
  ]);
  if(gErr)throw gErr;if(pErr)throw pErr;
  return {group,members:members.map((m:any)=>({...m,profile:profiles?.find((p:any)=>p.id===m.user_id)}))};
}
export async function readGroupPage(id:string,cursor?:{created_at:string;id:string}) {
  let query=db.from("chat_group_messages").select("id,group_id,sender_id,content,media_url,media_type,reply_to_id,created_at,is_deleted").eq("group_id",id);
  if(cursor) query=query.or(`created_at.lt.${cursor.created_at},and(created_at.eq.${cursor.created_at},id.lt.${cursor.id})`);
  const {data,error}=await query.order("created_at",{ascending:false}).order("id",{ascending:false}).limit(PAGE_SIZE);
  if(error)throw error;
  const rows:GroupMessage[]=await Promise.all((data||[]).map(async(m:Omit<GroupMessage,"text">)=>({...m,text:m.is_deleted?"Message deleted":m.content?(isEncrypted(m.content)?await decryptText(id,m.content):"Message unavailable"):""})));
  return rows;
}
/** Direct lookup for a notification deep link, never broad history bypass. Group
 * membership is checked by page and enforced again by database RLS. */
export async function readGroupMessage(groupId:string,messageId:string):Promise<GroupMessage|null> {
  if(!UUID.test(groupId)||!UUID.test(messageId))return null;
  const {data,error}=await db.from("chat_group_messages")
    .select("id,group_id,sender_id,content,media_url,media_type,reply_to_id,created_at,is_deleted")
    .eq("group_id",groupId).eq("id",messageId).maybeSingle();
  if(error)throw error;
  if(!data||data.is_deleted||data.id!==messageId||data.group_id!==groupId)return null;
  return {...data,text:data.content?(isEncrypted(data.content)?await decryptText(groupId,data.content):"Message unavailable"):""};
}
export async function sendGroupText(groupId:string,senderId:string,id:string,text:string,replyId?:string) {
  const encrypted=await encryptText(groupId,text.trim());
  if(!isEncrypted(encrypted))throw new Error("Encryption failed");
  const {error}=await db.from("chat_group_messages").insert({id,group_id:groupId,sender_id:senderId,content:encrypted,reply_to_id:replyId||null,message_type:"text"});
  if(error) {
    // A network retry may follow a committed insert. Only confirm same owned row.
    if(error.code==="23505"){const {data:row,error:lookup}=await db.from("chat_group_messages").select("id,content,reply_to_id").eq("id",id).eq("group_id",groupId).eq("sender_id",senderId).maybeSingle(); if(!lookup&&row&&row.reply_to_id===(replyId||null)&&await decryptText(groupId,row.content)===text.trim())return;}
    throw error;
  }
}
export async function groupReactions(ids:string[]):Promise<Reaction[]> {
  if(!ids.length)return [];
  const result:Reaction[]=[];
  for(let i=0;i<ids.length;i+=100){const {data,error}=await db.from("chat_group_message_reactions").select("message_id,user_id,reaction").in("message_id",ids.slice(i,i+100));if(error)throw error;result.push(...(data||[]));}
  return result;
}
export async function toggleGroupReaction(id:string,reaction:string) {
  const {error}=await db.rpc("toggle_chat_reaction",{p_message:id,p_group:true,p_reaction:reaction});
  if(error)throw error;
}
export function groupAttachment(m:GroupMessage):string|null {
  const path=chatMediaPath(m.media_url);
  if(!path||!path.startsWith(`group/${m.group_id}/${m.sender_id}/${m.id}/`)||m.is_deleted)return null;
  return m.media_url;
}
