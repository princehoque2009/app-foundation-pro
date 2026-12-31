// Private durable WebRTC signalling. Offers/answers/ICE are stored in
// participant-only RLS tables, not in untrusted public broadcast channels.
// Realtime accelerates delivery; a bounded polling fallback recovers a call
// after reopening from a push alert or a transient socket disconnect.
import { supabase } from "@/integrations/supabase/client";
import type { RealtimeChannel } from "@supabase/supabase-js";

export interface Call {
  id?: string;
  callerId: string;
  receiverId: string;
  conversationId?: string;
  type: "audio" | "video";
  offer?: RTCSessionDescriptionInit;
  answer?: RTCSessionDescriptionInit;
  status: "ringing" | "accepted" | "rejected" | "ended" | "busy";
  timestamp: number;
  expiresAt?: number;
  duration?: number;
}

export interface IceCandidate {
  candidate: string;
  sdpMid: string | null;
  sdpMLineIndex: number | null;
  usernameFragment?: string | null;
}

export const iceServers: RTCConfiguration = {
  iceServers: [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
  ],
};

type InviteRow = {
  id: string; caller_id: string; receiver_id:string; conversation_id: string;
  call_type:"audio"|"video";
  status:"ringing"|"accepted"|"rejected"|"ended"|"busy"|"expired";
  offer:RTCSessionDescriptionInit|null; answer:RTCSessionDescriptionInit|null;
  duration:number|null; created_at:string; updated_at:string; expires_at:string;
};
type IceRow={id:string;sender_id:string;call_id:string;candidate:IceCandidate};
type UpdateListener=(call:Call|null)=>void;
type CandidateListener={userId:string; callback:(candidate:IceCandidate)=>void};
type Session={
  channel:RealtimeChannel;
  interval:ReturnType<typeof setInterval>;
  closed:boolean;
  fetching:boolean;
  version?:string;
  update?:Call;
  localUserId?:string;
  updates:Set<UpdateListener>;
  candidates:Set<CandidateListener>;
  seenIce:Set<string>;
  backlog:IceRow[];
  refresh:()=>void;
};
const sessions=new Map<string,Session>();
export const createCallId=()=>crypto.randomUUID();
const UUID=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const terminal=(status:Call["status"])=>["ended","rejected","busy"].includes(status);
const fromRow=(row:InviteRow):Call=>({
  id:row.id,callerId:row.caller_id,receiverId:row.receiver_id,conversationId:row.conversation_id,
  type:row.call_type,offer:row.offer||undefined,answer:row.answer||undefined,
  status:row.status==="expired"?"ended":row.status,
  timestamp:Date.parse(row.created_at),expiresAt:Date.parse(row.expires_at),duration:row.duration??undefined,
});
const rpc=async(name:string,args:Record<string,unknown>):Promise<InviteRow>=>{
  // New migration's RPCs return a composite call_invites row.
  const {data,error}=await supabase.rpc(name as any,args as any).single();
  if(error) throw error;
  const row=(Array.isArray(data)?data[0]:data) as InviteRow|null;
  if(!row?.id)throw new Error("Call invitation unavailable");
  return row;
};

const emitRow=(session:Session,row:InviteRow)=>{
  if(session.closed||!row?.id)return;
  if(session.version&&Date.parse(row.updated_at)<Date.parse(session.version))return;
  const next=fromRow(row);
  const previous=session.update;
  if(previous&&terminal(previous.status)&&!terminal(next.status))return;
  if(previous?.status===next.status&&previous.answer?.sdp===next.answer?.sdp&&previous.expiresAt===next.expiresAt) return;
  session.version=row.updated_at;session.update=next;
  if(previous || next.status!=="ringing") for(const callback of session.updates) callback(next);
};

const emitIce=(session:Session,row:IceRow)=>{
  if(session.closed||!row?.id||!row.candidate||session.seenIce.has(row.id)||row.sender_id===session.localUserId)return;
  session.seenIce.add(row.id);
  const listeners=[...session.candidates].filter(l=>l.userId===row.sender_id);
  if(listeners.length)listeners.forEach(l=>l.callback(row.candidate));
  else if(session.backlog.length<128)session.backlog.push(row);
};

const ensureSession=(callId:string):Session=>{
  const old=sessions.get(callId);
  if(old)return old;
  const channel=supabase.channel(`private-call-state-${callId}-${crypto.randomUUID()}`);
  const session:Session={
    channel,interval:0 as unknown as ReturnType<typeof setInterval>,closed:false,fetching:false,
    updates:new Set(),candidates:new Set(),seenIce:new Set(),backlog:[],refresh:()=>{},
  };
  const load=async()=>{
    if(session.closed||session.fetching)return;
    session.fetching=true;
    const observedVersion=session.version;
    try{
      const {data,error}=await supabase.from("call_invites" as any).select("*").eq("id",callId).maybeSingle();
      if(session.closed||error)return;
      if(data){
        emitRow(session,data as unknown as InviteRow);
        if(session.update&&terminal(session.update.status))return;
        const {data:ice,error:iceError}=await supabase.from("call_invite_ice" as any)
          .select("id,call_id,sender_id,candidate").eq("call_id",callId).order("created_at").limit(256);
        if(!iceError&&!session.closed)for(const item of (ice||[]) as unknown as IceRow[])emitIce(session,item);
      }else if(session.version===observedVersion&&session.update&&!terminal(session.update.status)){
        // A ringing invite becomes inaccessible through RLS when it expires.
        const ended={...session.update,status:"ended" as const,offer:undefined,answer:undefined};
        session.update=ended;for(const callback of session.updates)callback(ended);
      }
    }catch{/* Realtime and periodic retry recover transient network errors. */}
    finally{session.fetching=false;}
  };
  session.refresh=()=>{void load();};
  channel.on("postgres_changes",{event:"*",schema:"public",table:"call_invites",filter:`id=eq.${callId}`},payload=>{
    if(payload.eventType==="DELETE"){session.refresh();return;}
    emitRow(session,payload.new as unknown as InviteRow);
  });
  channel.on("postgres_changes",{event:"INSERT",schema:"public",table:"call_invite_ice",filter:`call_id=eq.${callId}`},payload=>emitIce(session,payload.new as unknown as IceRow));
  channel.subscribe(status=>{if(status==="SUBSCRIBED")session.refresh();});
  session.interval=window.setInterval(session.refresh,2000);
  sessions.set(callId,session);
  session.refresh();
  return session;
};

export const releaseCall=(callId?:string|null)=>{
  if(!callId)return;
  const session=sessions.get(callId);
  if(session){
    sessions.delete(callId);session.closed=true;clearInterval(session.interval);
    session.updates.clear();session.candidates.clear();session.backlog=[];session.seenIce.clear();
    void supabase.removeChannel(session.channel);
  }
};

export const startCall=async(
  callerId:string,receiverId:string,type:"audio"|"video",
  offer:RTCSessionDescriptionInit,callId:string=createCallId(),conversationId?:string|null,
):Promise<Call>=>{
  const session=ensureSession(callId);session.localUserId=callerId;
  // Caller identity is deliberately NOT an RPC parameter. The database
  // derives it from auth.uid() and verifies recipient/relationship.
  const row=await rpc("create_call_invite",{p_id:callId,p_receiver_id:receiverId,p_call_type:type,p_offer:offer,p_conversation_id:conversationId||null});
  if(row.caller_id!==callerId||row.receiver_id!==receiverId)throw new Error("Call invitation unavailable");
  emitRow(session,row);
  return session.update||fromRow(row);
};

export const acceptCall=async(callId:string,answer:RTCSessionDescriptionInit)=>{
  const row=await rpc("transition_call_invite",{p_id:callId,p_status:"accepted",p_answer:answer});
  const session=sessions.get(callId);
  if(session)emitRow(session,row);
  if(row.status!=="accepted")throw new Error("This call is no longer ringing.");
};

export const rejectCall=async(callId:string,busy=false)=>{
  try{
    const row=await rpc("transition_call_invite",{p_id:callId,p_status:busy?"busy":"rejected"});
    const session=sessions.get(callId);if(session)emitRow(session,row);
  }finally{releaseCall(callId);}
};

export const endCall=async(callId:string,duration?:number)=>{
  // Cancellation must also reach a just-created invite whose local session
  // was released while the creation request was in flight.
  try{
    const row=await rpc("transition_call_invite",{p_id:callId,p_status:"ended",p_duration:duration??null});
    const session=sessions.get(callId);if(session)emitRow(session,row);
  }finally{releaseCall(callId);}
};

export const sendIceCandidate=async(callId:string,_senderId:string,candidate:RTCIceCandidate)=>{
  // The RPC derives sender from the signed-in user; never trust caller input.
  const {error}=await supabase.rpc("add_call_invite_ice" as any,{p_call_id:callId,p_candidate:candidate.toJSON()} as any);
  if(error)throw error;
};

export const listenToCallUpdates=(callId:string,callback:UpdateListener)=>{
  const session=ensureSession(callId);session.updates.add(callback);
  if(session.update&&session.update.status!=="ringing")queueMicrotask(()=>{if(session.updates.has(callback))callback(session.update!);});
  return()=>{session.updates.delete(callback);};
};

export const listenForIncomingCalls=(userId:string,callback:UpdateListener,onUnavailable?:()=>void)=>{
  let closed=false,fetching=false;
  const seen=new Set<string>(),deepLinkChecked=new Set<string>();
  const offer=(row:InviteRow)=>{
    if(closed||!row?.id||seen.has(row.id)||row.receiver_id!==userId||
      row.caller_id===userId||row.status!=="ringing"||Date.parse(row.expires_at)<=Date.now()||
      row.offer?.type!=="offer"||!row.offer.sdp)return;
    seen.add(row.id);
    const session=ensureSession(row.id);session.localUserId=userId;
    emitRow(session,row);callback(fromRow(row));
  };
  const load=async()=>{
    if(closed||fetching)return;
    fetching=true;
    try{
      const {data,error}=await supabase.from("call_invites" as any).select("*")
        .eq("receiver_id",userId).eq("status","ringing").gt("expires_at",new Date().toISOString())
        .order("created_at",{ascending:false}).limit(5);
      if(error||closed)return;
      const rows=(data||[]) as unknown as InviteRow[];
      const link=new URL(window.location.href).searchParams.get("call");
      if(link&&UUID.test(link)&&!deepLinkChecked.has(link)){
        deepLinkChecked.add(link);
        // Opening an expired/missed alert never fabricates a new call.
        if(!rows.some(row=>row.id===link)&&!seen.has(link))onUnavailable?.();
      }
      rows.forEach(offer);
    }catch{/* Poll/resubscribe will retry. */}
    finally{fetching=false;}
  };
  const channel=supabase.channel(`private-incoming-invites-${userId}-${crypto.randomUUID()}`);
  channel.on("postgres_changes",{event:"INSERT",schema:"public",table:"call_invites",filter:`receiver_id=eq.${userId}`},payload=>offer(payload.new as unknown as InviteRow));
  channel.subscribe(status=>{if(status==="SUBSCRIBED")void load();});
  const interval=window.setInterval(()=>{if(!document.hidden)void load();},4000);
  const onFocus=()=>{if(!document.hidden)void load();};
  window.addEventListener("focus",onFocus);window.addEventListener("popstate",onFocus);document.addEventListener("visibilitychange",onFocus);
  // Cold open: query before any realtime event is required.
  void load();
  return()=>{closed=true;clearInterval(interval);window.removeEventListener("focus",onFocus);window.removeEventListener("popstate",onFocus);document.removeEventListener("visibilitychange",onFocus);void supabase.removeChannel(channel);};
};

export const listenToIceCandidates=(callId:string,otherUserId:string,callback:(candidate:IceCandidate)=>void)=>{
  const session=ensureSession(callId),listener={userId:otherUserId,callback};
  session.candidates.add(listener);
  const matching=session.backlog.filter(row=>row.sender_id===otherUserId);
  session.backlog=session.backlog.filter(row=>row.sender_id!==otherUserId);
  matching.forEach(row=>callback(row.candidate));
  return()=>{session.candidates.delete(listener);};
};
