// Supabase Realtime WebRTC signalling. Call IDs and signalling subscriptions
// are established before exchanging session descriptions.
import { supabase } from "@/integrations/supabase/client";
import type { RealtimeChannel } from "@supabase/supabase-js";

export interface Call {
  id?: string;
  callerId: string;
  receiverId: string;
  type: "audio" | "video";
  offer?: RTCSessionDescriptionInit;
  answer?: RTCSessionDescriptionInit;
  status: "ringing" | "accepted" | "rejected" | "ended" | "busy";
  timestamp: number;
  duration?: number;
}

export interface IceCandidate {
  candidate: string;
  sdpMid: string | null;
  sdpMLineIndex: number | null;
}

export const iceServers: RTCConfiguration = {
  iceServers: [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
  ],
};

type UpdateListener = (call: Call | null) => void;
type CandidateListener = { userId: string; callback: (candidate: IceCandidate) => void };
type Session = {
  channel: RealtimeChannel;
  ready: Promise<void>;
  update?: Call;
  participants?: { callerId: string; receiverId: string };
  updates: Set<UpdateListener>;
  candidates: Set<CandidateListener>;
  backlog: Array<{senderId: string; candidate: IceCandidate}>;
};
const sessions = new Map<string, Session>();
const userChan = (userId: string) => `user-calls:${userId}`;
const callChan = (callId: string) => `call:${callId}`;

export const createCallId = () => crypto.randomUUID();

const subscribe = (ch: RealtimeChannel): Promise<void> => {
  const promise = new Promise<void>((resolve, reject) => {
    const timeout = window.setTimeout(() => reject(new Error("Call signalling timed out")), 8_000);
    ch.subscribe(status => {
      if (status === "SUBSCRIBED") { clearTimeout(timeout); resolve(); }
      else if (status === "CHANNEL_ERROR" || status === "TIMED_OUT" || status === "CLOSED") {
        clearTimeout(timeout); reject(new Error("Call signalling is unavailable. Please try again."));
      }
    });
  });
  // Incoming channels may start before the user accepts; do not leave an
  // unhandled rejected promise while waiting for the accept button.
  void promise.catch(() => {});
  return promise;
};

const send = async (ch: RealtimeChannel, event: string, payload: unknown) => {
  const result = await ch.send({type:"broadcast", event, payload});
  if (result !== "ok") throw new Error("Call signalling could not be delivered");
};

const ensureSession = (callId: string): Session => {
  const existing = sessions.get(callId);
  if (existing) return existing;
  const ch = supabase.channel(callChan(callId), { config: { broadcast: { self: false, ack: true } } });
  const session: Session = {
    channel: ch, ready: Promise.resolve(), updates: new Set(), candidates: new Set(), backlog: [],
  };
  const handleUpdate = ({payload}: {payload?: Partial<Call> & {callId?: string}}) => {
    if (!payload || payload.callId !== callId || !session.update) return;
    const status = payload.status;
    if (!status || !["accepted","rejected","ended","busy"].includes(status)) return;
    const merged = { ...session.update, status, answer: payload.answer ?? session.update.answer, duration: payload.duration, id: callId };
    session.update = merged;
    for (const callback of session.updates) callback(merged);
  };
  ch.on("broadcast", {event:"answer"}, handleUpdate);
  ch.on("broadcast", {event:"status"}, handleUpdate);
  ch.on("broadcast", {event:"ice"}, ({payload}) => {
    if (payload?.callId !== callId || !payload.candidate || !payload.senderId) return;
    if (session.participants && ![session.participants.callerId, session.participants.receiverId].includes(payload.senderId)) return;
    const listeners = [...session.candidates].filter(l => l.userId === payload.senderId);
    if (listeners.length) listeners.forEach(l => l.callback(payload.candidate));
    else if (session.backlog.length < 128) session.backlog.push({senderId:payload.senderId,candidate:payload.candidate});
  });
  sessions.set(callId, session);
  session.ready = subscribe(ch);
  return session;
};

export const releaseCall = (callId?: string | null) => {
  if (!callId) return;
  const session = sessions.get(callId);
  if (session) {
    sessions.delete(callId);
    session.updates.clear();
    session.candidates.clear();
    session.backlog = [];
    void supabase.removeChannel(session.channel);
  }
};

export const startCall = async (
  callerId: string, receiverId: string, type: "audio" | "video",
  offer: RTCSessionDescriptionInit, callId: string = createCallId(),
): Promise<string> => {
  const call: Call = {id:callId,callerId,receiverId,type,offer,status:"ringing",timestamp:Date.now()};
  const session = ensureSession(callId);
  session.update = call;
  session.participants = {callerId,receiverId};
  await session.ready;
  const receiver = supabase.channel(userChan(receiverId), {config:{broadcast:{self:false,ack:true}}});
  try {
    await subscribe(receiver);
    await send(receiver,"incoming_call",call);
    return callId;
  } finally {
    void supabase.removeChannel(receiver);
  }
};

export const acceptCall = async (callId: string, answer: RTCSessionDescriptionInit) => {
  const session = ensureSession(callId);
  await session.ready;
  if (session.update) session.update = {...session.update, answer, status:"accepted"};
  await send(session.channel,"answer",{callId,answer,status:"accepted"});
};

export const rejectCall = async (callId: string) => {
  const session = ensureSession(callId);
  try { await session.ready; await send(session.channel,"status",{callId,status:"rejected"}); }
  finally { releaseCall(callId); }
};

export const endCall = async (callId: string, duration?: number) => {
  const session = sessions.get(callId);
  if (!session) return;
  try { await session.ready; await send(session.channel,"status",{callId,status:"ended",duration}); }
  finally { releaseCall(callId); }
};

export const sendIceCandidate = async (callId: string,senderId:string,candidate:RTCIceCandidate) => {
  const session = ensureSession(callId);
  await session.ready;
  await send(session.channel,"ice",{callId,senderId,candidate:candidate.toJSON()});
};

export const listenToCallUpdates = (callId:string, callback:UpdateListener) => {
  const session = ensureSession(callId);
  session.updates.add(callback);
  if (session.update && session.update.status !== "ringing") queueMicrotask(() => { if (session.updates.has(callback)) callback(session.update!); });
  return () => { session.updates.delete(callback); };
};

export const listenForIncomingCalls = (userId:string,callback:UpdateListener) => {
  const channel = supabase.channel(userChan(userId), {config:{broadcast:{self:false,ack:true}}});
  channel.on("broadcast",{event:"incoming_call"}, ({payload}) => {
    const call = payload as Call;
    if (!call?.id || call.receiverId !== userId || call.callerId === userId ||
        (call.type !== "audio" && call.type !== "video") || call.status !== "ringing" ||
        call.offer?.type !== "offer" || !call.offer.sdp || Math.abs(Date.now()-call.timestamp) > 90_000) return;
    const session = ensureSession(call.id);
    session.participants = {callerId:call.callerId,receiverId:call.receiverId};
    session.update = call;
    callback(call);
  });
  void subscribe(channel);
  return () => { void supabase.removeChannel(channel); };
};

export const listenToIceCandidates=(callId:string,otherUserId:string,callback:(candidate:IceCandidate)=>void) => {
  const session = ensureSession(callId);
  const listener={userId:otherUserId,callback};
  session.candidates.add(listener);
  const matching=session.backlog.filter(c=>c.senderId===otherUserId);
  session.backlog=session.backlog.filter(c=>c.senderId!==otherUserId);
  for(const entry of matching) callback(entry.candidate);
  return ()=>{session.candidates.delete(listener)};
};
