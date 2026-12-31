import { useEffect, useRef, useState } from "react";
import { Download } from "lucide-react";
import { useCall } from "@/contexts/CallContext";
import { useAuth } from "@/contexts/AuthContext";
import { isNativeAndroid } from "@/lib/platform";
import { nativeRequest } from "@/lib/nativeBridge";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";

type Release = { versionCode: number; versionName: string; releaseNotes: string[]; sizeBytes: number };
const validRelease = (value: unknown): value is Release => {
  if (!value || typeof value !== "object") return false;
  const r=value as Release;
  return Number.isInteger(r.versionCode) && r.versionCode>0 && /^\d{1,4}(?:\.\d{1,4}){1,3}$/.test(r.versionName)
    && Number.isInteger(r.sizeBytes) && r.sizeBytes>0 && r.sizeBytes<=250*1024*1024
    && Array.isArray(r.releaseNotes) && r.releaseNotes.length<=8 && r.releaseNotes.every(note=>typeof note==="string"&&note.length<=200);
};
export function NativeUpdateNotice() {
  const { user }=useAuth();
  const { callStatus, incomingCall, currentCall }=useCall();
  const [release,setRelease]=useState<Release|null>(null);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState("");
  const [foreground,setForeground]=useState(document.visibilityState==="visible");
  const idle=!!user && callStatus==="idle" && !incomingCall && !currentCall && foreground;
  const idleRef=useRef(idle); idleRef.current=idle;
  const ownDialog=useRef<HTMLDivElement|null>(null);
  const dismissed=useRef<number|null>(null);
  useEffect(()=>{
    if(!isNativeAndroid)return;
    let alive=true, timer: ReturnType<typeof setTimeout> | undefined;
    const schedule=()=>{
      clearTimeout(timer);
      setForeground(document.visibilityState==="visible");
      if(document.visibilityState!=="visible")return;
      timer=setTimeout(async()=>{
        if(!alive||!idleRef.current)return;
        try{if(localStorage.getItem("hasCompletedOnboarding")!=="true")return;}catch{return;}
        if(document.querySelector('[role="dialog"][data-state="open"],[aria-modal="true"]') && !ownDialog.current)return;
        try {
          const result=await nativeRequest<unknown>("update/check",{},15000);
          if(alive&&idleRef.current&&validRelease(result)&&dismissed.current!==result.versionCode &&
              (!document.querySelector('[role="dialog"][data-state="open"],[aria-modal="true"]')||ownDialog.current))setRelease(result);
        }catch{/* An offline update check never disrupts the app. */}
      },2200);
    };
    if(idle)schedule();
    document.addEventListener("visibilitychange",schedule);window.addEventListener("focus",schedule);
    return()=>{alive=false;clearTimeout(timer);document.removeEventListener("visibilitychange",schedule);window.removeEventListener("focus",schedule);};
  },[idle,user?.id]);
  // A genuine incoming/ongoing call immediately removes the popup and its
  // focus trap; returning to Home idle can show the same nonmandatory update.
  if(!isNativeAndroid||!idle||!release)return null;
  const dismiss=()=>{
    dismissed.current=release.versionCode;
    setRelease(null);setError("");
    void nativeRequest("update/snooze",{versionCode:release.versionCode},5000).catch(()=>{});
  };
  const download=async()=>{
    if(busy||!idleRef.current)return;
    setBusy(true);setError("");
    try{const result=await nativeRequest<{ok:boolean}>("update/open",{versionCode:release.versionCode},5000);
      if(!result?.ok)throw new Error();
      dismiss();
    }catch{setError("Couldn't open the download. Try again.");}
    finally{setBusy(false);}
  };
  return <Dialog open onOpenChange={open=>{if(!open)dismiss();}}>
    <DialogContent ref={ownDialog} className="max-w-[380px] bg-background">
      <div className="w-11 h-11 rounded-xl bg-primary/10 text-primary flex items-center justify-center"><Download size={22}/></div>
      <DialogTitle>Prangon update available</DialogTitle>
      <DialogDescription>Version {release.versionName} · {(release.sizeBytes/1024/1024).toFixed(1)} MB</DialogDescription>
      {release.releaseNotes.length>0&&<ul className="list-disc pl-5 space-y-1 text-sm text-foreground">{release.releaseNotes.map((note,i)=><li key={i}>{note}</li>)}</ul>}
      <p className="text-xs text-muted-foreground">Download the official update in your browser. Android will ask before installing it. Your existing app and account stay in place if you choose Later.</p>
      {error&&<p role="alert" className="text-sm text-destructive">{error}</p>}
      <Button disabled={busy} onClick={download}>{busy?"Opening download…":"Download update"}</Button>
      <Button variant="ghost" onClick={dismiss}>Later</Button>
    </DialogContent>
  </Dialog>;
}
