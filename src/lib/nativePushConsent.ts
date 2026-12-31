import { useCallback, useEffect, useRef, useState } from "react";
import { nativeRequest } from "@/lib/nativeBridge";
export type NativePushStatus = { available: boolean; enabled: boolean; permission: "granted"|"default"|"denied"|"unknown"; optedOut: boolean; pending: boolean; status: string };
const key=(kind:string,id:string)=>`prangon-native-push-${kind}:${id}`;
const memory=new Map<string,string>();
const read=(k:string)=>{if(memory.has(k))return memory.get(k)||null;try{return localStorage.getItem(k);}catch{return null;}};
const write=(k:string,v:string)=>{memory.set(k,v);try{v?localStorage.setItem(k,v):localStorage.removeItem(k);}catch{}};
export function nativeNoticeSuppressed(id:string){return read(key("optout",id))==="1"||Number(read(key("snooze",id))||0)>Date.now();}
export function snoozeNativeNotice(id:string){write(key("snooze",id),String(Date.now()+7*86400_000));}
const setOptOut=(id:string,optOut:boolean)=>{write(key("optout",id),optOut?"1":"");if(!optOut)write(key("snooze",id),"");};
export function parseNativePushStatus(raw:unknown,id:string):NativePushStatus|null {
  if(!raw||typeof raw!=="object")return null;const v=raw as Record<string,unknown>;
  if(v.userId!==id||typeof v.available!=="boolean"||typeof v.enabled!=="boolean"||typeof v.optedOut!=="boolean"||typeof v.pending!=="boolean")return null;
  const permission=["granted","default","denied"].includes(String(v.permission))?v.permission as NativePushStatus["permission"]:"unknown";
  if(v.enabled&&(!v.available||permission!=="granted"||v.optedOut))return null;
  return {available:v.available,enabled:v.enabled,permission,optedOut:v.optedOut,pending:v.pending,status:typeof v.status==="string"&&v.status.length<=240&&!/bearer|access.token|refresh.token/i.test(v.status)?v.status:""};
}
const pause=(ms:number)=>new Promise<void>(resolve=>setTimeout(resolve,ms));

/** Status-only reads on entry/focus; permission or enrollment can be requested
 * only through change() after a deliberate button gesture. */
export function useNativePushConsent(id:string|undefined,active=true,delay=0){
  const [snapshot,setSnapshot]=useState<{owner:string;status:NativePushStatus|null}|null>(null);
  const [working,setWorking]=useState<string|null>(null);
  const generation=useRef(0),current=useRef(id),enabled=useRef(active),requestId=useRef(0),inflight=useRef(false);
  current.current=id;enabled.current=active;
  const valid=useCallback((owner:string,g:number)=>current.current===owner&&enabled.current&&generation.current===g,[]);
  const fetchStatus=useCallback(async(owner:string,g:number)=>{
    const seq=++requestId.current;const raw=await nativeRequest("push/status",{},15000);
    const status=parseNativePushStatus(raw,owner);
    if(valid(owner,g)&&seq===requestId.current)setSnapshot({owner,status});
    if(!valid(owner,g))return null;return status;
  },[valid]);
  const refresh=useCallback(async()=>{
    if(!id||!active||inflight.current)return;const g=generation.current;
    try{await fetchStatus(id,g);}catch{if(valid(id,g))setSnapshot({owner:id,status:null});}
  },[active,fetchStatus,id,valid]);
  useEffect(()=>{
    const g=++generation.current;inflight.current=false;setWorking(null);setSnapshot(null);
    if(!id||!active)return;
    const start=()=>{if(valid(id,g)&&document.visibilityState==="visible")void refresh();};
    const timer=setTimeout(start,delay);
    window.addEventListener("focus",start);document.addEventListener("visibilitychange",start);
    return()=>{generation.current++;clearTimeout(timer);window.removeEventListener("focus",start);document.removeEventListener("visibilitychange",start);};
  },[active,delay,id,refresh,valid]);
  const change=useCallback(async(next:boolean)=>{
    if(!id||!active||inflight.current)return null;const owner=id,g=generation.current;
    inflight.current=true;setWorking(owner);
    // The choice is local immediately, even if the subsequent native bridge
    // reply fails. Explicit enable clears deliberate opt-out.
    setOptOut(owner,!next);
    try{
      const ack=await nativeRequest(next?"push/enable":"push/disable",{userId:owner},15000) as Record<string,unknown>;
      if(!valid(owner,g)||!ack||ack.userId!==owner||ack.ok!==true)return null;
      if(!next)return await fetchStatus(owner,g);
      // Android acknowledges UI dispatch, not asynchronous OS permission or
      // FCM registration. Poll only after the explicit button, stop on denial
      // or completion, and never show a false success for dispatch alone.
      const start=Date.now();let latest:NativePushStatus|null=null;
      while(valid(owner,g)&&Date.now()-start<30000){
        await pause(600);if(!valid(owner,g))return null;
        latest=await fetchStatus(owner,g);
        if(latest?.enabled||latest?.permission==="denied"&&!latest.pending)return latest;
        if(latest&&!latest.pending&&Date.now()-start>5000)return latest;
      }
      return latest;
    }catch{return null;}
    finally{if(valid(owner,g)){setWorking(null);inflight.current=false;}}
  },[active,fetchStatus,id,valid]);
  return {status:id&&snapshot?.owner===id?snapshot.status:null,busy:!!id&&working===id,refresh,change};
}
