import { fetchRelayConfig,relayUnavailableMessage,type RelayState } from "@/lib/turnCredentials";
import { useState, useEffect, useRef, useCallback } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { Call, iceServers, createCallId, startCall, acceptCall, rejectCall, endCall, releaseCall, sendIceCandidate, listenToCallUpdates, listenForIncomingCalls, listenToIceCandidates } from "@/services/callingService";
import { toast } from "sonner";

export type CallStatus = "idle" | "calling" | "ringing" | "connecting" | "connected" | "ended" | "failed" | "busy" | "offline";

// Prefer complete ICE session descriptions; queue trickle candidates until both
// peers have subscribed and exchanged their offer and answer.
export async function gatherLocalDescription(pc: RTCPeerConnection, description: RTCSessionDescriptionInit): Promise<RTCSessionDescriptionInit> {
  await pc.setLocalDescription(description);
  if (pc.iceGatheringState !== "complete") {
    await new Promise<void>(resolve => {
      const done = () => {
        clearTimeout(timeout);
        pc.removeEventListener("icegatheringstatechange", changed);
        resolve();
      };
      const changed = () => { if (pc.iceGatheringState === "complete" || pc.signalingState === "closed") done(); };
      const timeout = window.setTimeout(done, 10_000);
      pc.addEventListener("icegatheringstatechange", changed);
      changed();
    });
  }
  const local = pc.localDescription;
  if (!local?.sdp || pc.signalingState === "closed") throw new Error("Call was cancelled");
  return {type:local.type,sdp:local.sdp};
}

const errorMessage = (error: unknown) => typeof error === "object" && error !== null && "message" in error ? String(error.message) : "Please try again.";
type Timer = ReturnType<typeof setTimeout>;

export const useWebRTC = () => {
  const {user} = useAuth();
  const [localStream,setLocalStream]=useState<MediaStream|null>(null);
  const [remoteStream,setRemoteStream]=useState<MediaStream|null>(null);
  const [currentCall,setCurrentCall]=useState<Call|null>(null);
  const [incomingCall,setIncomingCall]=useState<Call|null>(null);
  const [callDuration,setCallDuration]=useState(0);
  const [isConnecting,setIsConnecting]=useState(false);
  const [connectionState,setConnectionState]=useState<RTCPeerConnectionState|null>(null);
  const [callStatus,setCallStatus]=useState<CallStatus>("idle");
  const callRef=useRef<Call|null>(null);
  const pcRef=useRef<RTCPeerConnection|null>(null);
  const streamRef=useRef<MediaStream|null>(null);
  const startTimeRef=useRef<number|null>(null);
  const durationTimer=useRef<ReturnType<typeof setInterval>|null>(null);
  const ringTimer=useRef<Timer|null>(null);
  const connectTimer=useRef<Timer|null>(null);
  const finishTimer=useRef<Timer|null>(null);
  const disconnectTimer=useRef<Timer|null>(null);
  const unsubCall=useRef<(()=>void)|null>(null);
  const unsubIce=useRef<(()=>void)|null>(null);
  const pendingIce=useRef<RTCIceCandidateInit[]>([]);
  const pendingLocalIce=useRef<RTCIceCandidate[]>([]);
  const canSendIce=useRef(false);
  const stopping=useRef(false);
  const relayState=useRef<RelayState>("unavailable");
  const callNetworkFailure=()=>relayState.current==="available"?"Could not establish the call. Try another network.":"Could not connect without a relay. Try another network.";

  const clearTimers = () => {
    [ringTimer,connectTimer,finishTimer,disconnectTimer].forEach(ref=>{if(ref.current!==null) clearTimeout(ref.current);ref.current=null;});
    if(durationTimer.current!==null) clearInterval(durationTimer.current);
    durationTimer.current=null;
  };
  const stopMedia = () => {
    if(pcRef.current) {
      pcRef.current.onconnectionstatechange=null;
      pcRef.current.oniceconnectionstatechange=null;
      pcRef.current.ontrack=null;
      pcRef.current.onicecandidate=null;
      pcRef.current.close();
      pcRef.current=null;
    }
    streamRef.current?.getTracks().forEach(t=>t.stop());
    streamRef.current=null;
    setLocalStream(null);
    setRemoteStream(null);
  };
  const cleanup = useCallback(() => {
    clearTimers();
    unsubCall.current?.();unsubCall.current=null;
    unsubIce.current?.();unsubIce.current=null;
    releaseCall(callRef.current?.id);
    callRef.current=null;
    stopMedia();
    startTimeRef.current=null;
    pendingIce.current=[];
    pendingLocalIce.current=[];
    canSendIce.current=false;
    stopping.current=false;
    relayState.current="unavailable";
    setCurrentCall(null);setIncomingCall(null);setIsConnecting(false);setConnectionState(null);setCallDuration(0);setCallStatus("idle");
  },[]);

  const finish = useCallback((status: "ended"|"failed"|"busy", notice?: string) => {
    if(stopping.current) return;
    stopping.current=true;
    if (ringTimer.current!==null) clearTimeout(ringTimer.current);
    if (connectTimer.current!==null) clearTimeout(connectTimer.current);
    if (disconnectTimer.current!==null) clearTimeout(disconnectTimer.current);
    if (durationTimer.current!==null) clearInterval(durationTimer.current);
    stopMedia();
    setIsConnecting(false);setCallStatus(status);
    if(notice) toast.error(notice);
    finishTimer.current=setTimeout(cleanup,status==="failed"?2200:1000);
  },[cleanup]);

  const flushIce = async (pc:RTCPeerConnection) => {
    if(!pc.remoteDescription) return;
    const candidates=pendingIce.current.splice(0);
    for(const candidate of candidates) {
      try { await pc.addIceCandidate(candidate); } catch { /* duplicate/stale candidate */ }
    }
  };
  // Candidates acquired after the gathering timeout are useful too. Send
  // them only after receiving/sending the answer, when both peers' channels
  // and update listeners are ready. Earlier candidates may be duplicated
  // by SDP; addIceCandidate tolerates this.
  const enableTrickle = (call:Call) => {
    if (!call.id || !user?.id || stopping.current) return;
    canSendIce.current = true;
    for (const c of pendingLocalIce.current.splice(0)) void sendIceCandidate(call.id,user.id,c).catch(()=>{});
  };

  const monitorCall = (call:Call) => {
    if(!call.id) return;
    unsubCall.current?.();
    unsubIce.current?.();
    unsubCall.current=listenToCallUpdates(call.id, async update=>{
      if(!update || callRef.current?.id!==call.id || stopping.current) return;
      if(update.status==="ended" || update.status==="rejected" || update.status==="busy") {
        // End an unanswered incoming ring immediately (no lingering ringtone).
        if(callRef.current?.status==="ringing" && call.receiverId===user?.id && !pcRef.current) { cleanup(); return; }
        setIncomingCall(null);finish(update.status==="busy"?"busy":"ended");return;
      }
      if(update.status==="accepted") {
        if(ringTimer.current!==null) clearTimeout(ringTimer.current);
        callRef.current={...callRef.current,...update};
        setCurrentCall(callRef.current);
        const pc=pcRef.current;
        if(pc?.connectionState!=="connected"){setCallStatus("connecting");setIsConnecting(true);}
        if(update.answer && pc?.signalingState==="have-local-offer") {
          try {await pc.setRemoteDescription(update.answer);await flushIce(pc);}
          catch { finish("failed","Could not connect the call"); }
        }
        if(connectTimer.current!==null) clearTimeout(connectTimer.current);
        enableTrickle(call);
        if (pc?.connectionState !== "connected") connectTimer.current=setTimeout(()=>{void endCall(call.id!).catch(()=>{});finish("failed",callNetworkFailure());},25_000);
      }
    });
    const other=call.callerId===user?.id?call.receiverId:call.callerId;
    unsubIce.current=listenToIceCandidates(call.id,other,candidate=>{
      const pc=pcRef.current;
      if(pc?.remoteDescription) void pc.addIceCandidate(candidate).catch(()=>{});
      else pendingIce.current.push(candidate);
    });
  };

  const initializePeer = async (call:Call):Promise<RTCPeerConnection>=>{
    if(!navigator.mediaDevices?.getUserMedia || typeof RTCPeerConnection==="undefined") throw new Error("Calling requires a secure browser with microphone access.");
    let stream:MediaStream;
    try {stream=await navigator.mediaDevices.getUserMedia({audio:{echoCancellation:true,noiseSuppression:true,autoGainControl:true},video:call.type==="video"?{facingMode:"user",width:{ideal:1280},height:{ideal:720}}:false});}
    catch {throw new Error("Could not access the camera or microphone. Check browser permissions.");}
    if(callRef.current?.id!==call.id || stopping.current){stream.getTracks().forEach(t=>t.stop());throw new Error("Call cancelled");}
    streamRef.current=stream;setLocalStream(stream);
    const peerId=call.callerId===user?.id?call.receiverId:call.callerId;
    // ICE relay configuration must be present before creating the offer/answer.
    const relay=call.id?await fetchRelayConfig(call.id,peerId):null;
    if(callRef.current?.id!==call.id || stopping.current){stream.getTracks().forEach(t=>t.stop());throw new Error("Call cancelled");}
    relayState.current=relay?.relay||"unavailable";
    const notice=relayUnavailableMessage(relayState.current);if(notice)toast.info(notice);
    const pc=new RTCPeerConnection(relay?.configuration||iceServers);
    pcRef.current=pc;
    pc.onicecandidate=event=>{
      if(!event.candidate || pcRef.current!==pc || stopping.current || !call.id || !user?.id) return;
      if(canSendIce.current) void sendIceCandidate(call.id,user.id,event.candidate).catch(()=>{});
      else if(pendingLocalIce.current.length < 128) pendingLocalIce.current.push(event.candidate);
    };
    stream.getTracks().forEach(track=>pc.addTrack(track,stream));
    const remote=new MediaStream();
    setRemoteStream(remote);
    pc.ontrack=event=>{
      if(pcRef.current!==pc) return;
      const tracks=event.streams[0]?.getTracks() || [event.track];
      tracks.forEach(t=>{if(!remote.getTracks().some(existing=>existing.id===t.id))remote.addTrack(t);});
      setRemoteStream(remote);
    };
    pc.onconnectionstatechange=()=>{
      if(pcRef.current!==pc || stopping.current) return;
      setConnectionState(pc.connectionState);
      if(pc.connectionState==="connected") {
        if(connectTimer.current!==null) clearTimeout(connectTimer.current);
        if(disconnectTimer.current!==null) clearTimeout(disconnectTimer.current);
        setCallStatus("connected");setIsConnecting(false);
        if(startTimeRef.current===null){startTimeRef.current=Date.now();durationTimer.current=setInterval(()=>setCallDuration(Math.floor((Date.now()-(startTimeRef.current||Date.now()))/1000)),1000);}
      } else if(pc.connectionState==="failed") {
        void endCall(call.id!).catch(()=>{});
        finish("failed",callNetworkFailure());
      } else if(pc.connectionState==="disconnected") {
        if(disconnectTimer.current!==null) clearTimeout(disconnectTimer.current);
        disconnectTimer.current=setTimeout(()=>{if(pc.connectionState==="disconnected"){void endCall(call.id!).catch(()=>{});finish("failed","Call connection was lost.");}},8000);
      }
    };
    return pc;
  };

  // Subscribe once per signed-in user rather than dropping the ringing channel
  // every time call state changes.
  useEffect(()=>{
    if(!user?.id) return;
    const unsubscribe=listenForIncomingCalls(user.id,call=>{
      if(!call?.id) return;
      if(callRef.current?.id===call.id) return;
      if(callRef.current) {void rejectCall(call.id,true).catch(()=>{});return;}
      const remaining=(call.expiresAt??call.timestamp+60_000)-Date.now();
      if(remaining<=0){releaseCall(call.id);return;}
      stopping.current=false;callRef.current=call;pendingIce.current=[];
      setIncomingCall(call);setCallStatus("ringing");
      monitorCall(call);
      ringTimer.current=setTimeout(()=>{cleanup();},remaining);
    },()=>toast.info("This call is no longer ringing."));
    return ()=>{unsubscribe();cleanup();};
  // Call lifecycle handlers read refs; only user identity changes subscription.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  },[user?.id,cleanup]);

  const initiateCall = async (receiverId:string,type:"audio"|"video",conversationId?:string|null):Promise<Call|null>=>{
    if(!user?.id || receiverId===user.id) return null;
    if(callRef.current){toast.error("A call is already in progress");return null;}
    const call:Call={id:createCallId(),callerId:user.id,receiverId,type,conversationId:conversationId||undefined,status:"ringing",timestamp:Date.now()};
    callRef.current=call;stopping.current=false;pendingIce.current=[];
    setCurrentCall(call);setCallStatus("calling");setIsConnecting(true);
    try {
      const pc=await initializePeer(call);
      const offer=await gatherLocalDescription(pc,await pc.createOffer({offerToReceiveAudio:true,offerToReceiveVideo:type==="video"}));
      if(callRef.current?.id!==call.id || stopping.current) return null;
      call.offer=offer;callRef.current=call;
      monitorCall(call); // caller's response listeners exist before persisting the ring
      const persisted=await startCall(user.id,receiverId,type,offer,call.id,conversationId);
      if(callRef.current?.id!==call.id || stopping.current) {
        // A hang-up may race a slow create RPC. Cancel the durable invite too.
        void endCall(call.id!).catch(()=>{});
        return null;
      }
      const next={...persisted,...callRef.current,conversationId:persisted.conversationId,expiresAt:persisted.expiresAt,timestamp:persisted.timestamp};
      // Do not replace a received answer with a stale create response.
      callRef.current=next;setCurrentCall(next);
      if(callRef.current.status==="ringing"){
        const remaining=Math.max(0,(persisted.expiresAt??Date.now()+60_000)-Date.now());
        ringTimer.current=setTimeout(()=>{void endCall(call.id!).catch(()=>{});finish("ended","No answer");},remaining);
      }
      return callRef.current;
    } catch(error){
      if(callRef.current?.id===call.id && !stopping.current) {
        void endCall(call.id!).catch(()=>{});
        finish("failed",errorMessage(error));
      }
      return null;
    }
  };

  const answerCall = async ()=>{
    const call=callRef.current;
    if(!incomingCall?.id || !call?.offer || pcRef.current || stopping.current) return;
    setIsConnecting(true);setCallStatus("connecting");setCurrentCall(call);setIncomingCall(null);
    if(ringTimer.current!==null)clearTimeout(ringTimer.current);
    try {
      const pc=await initializePeer(call);
      await pc.setRemoteDescription(call.offer);await flushIce(pc);
      const answer=await gatherLocalDescription(pc,await pc.createAnswer());
      if(callRef.current?.id!==call.id || stopping.current)return;
      callRef.current={...call,status:"accepted",answer};setCurrentCall(callRef.current);
      await acceptCall(call.id!,answer);
      enableTrickle(call);
      if(pc.connectionState!=="connected") connectTimer.current=setTimeout(()=>{void endCall(call.id!).catch(()=>{});finish("failed",callNetworkFailure());},25_000);
    } catch(error){
      if(callRef.current?.id===call.id&&!stopping.current){void rejectCall(call.id!).catch(()=>{});finish("failed",errorMessage(error));}
    }
  };

  const declineCall=async()=>{const id=callRef.current?.id;if(!id)return;try{await rejectCall(id);}catch(error){toast.error(errorMessage(error));}finally{cleanup();}};
  const hangUp=async()=>{const id=callRef.current?.id;if(!id)return;const duration=startTimeRef.current?Math.floor((Date.now()-startTimeRef.current)/1000):0;setCallDuration(duration);void endCall(id,duration).catch(()=>{});finish("ended");};
  const toggleAudio=()=>{const t=streamRef.current?.getAudioTracks()[0];if(!t)return true;t.enabled=!t.enabled;return t.enabled;};
  const toggleVideo=()=>{const t=streamRef.current?.getVideoTracks()[0];if(!t)return true;t.enabled=!t.enabled;return t.enabled;};
  const switchCamera=async()=>{
    const pc=pcRef.current,stream=streamRef.current,current=stream?.getVideoTracks()[0];
    if(!pc||!stream||!current)return;
    try{
      const facing=current.getSettings().facingMode==="environment"?"user":"environment";
      const replacement=await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:facing}},audio:false});
      const track=replacement.getVideoTracks()[0];
      const sender=pc.getSenders().find(s=>s.track?.kind==="video");
      if(!sender||pcRef.current!==pc){track.stop();return;}
      await sender.replaceTrack(track);stream.removeTrack(current);current.stop();stream.addTrack(track);setLocalStream(new MediaStream(stream.getTracks()));
    }catch{toast.error("Couldn't switch camera. Check camera permissions.");}
  };
  return {localStream,remoteStream,currentCall,incomingCall,callDuration,isConnecting,connectionState,callStatus,initiateCall,answerCall,declineCall,hangUp,toggleAudio,toggleVideo,switchCamera};
};
