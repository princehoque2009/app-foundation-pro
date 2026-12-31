import { BellRing, X } from "lucide-react";
import { useState } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { useCall } from "@/contexts/CallContext";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { Button } from "@/components/ui/button";
import { Link } from "react-router-dom";
import { isNativeAndroid } from "@/lib/platform";
import { useNativePushConsent, nativeNoticeSuppressed, snoozeNativeNotice } from "@/lib/nativePushConsent";
import { toast } from "@/hooks/use-toast";

export function NativePushEnrollmentNotice(){
  const {user}=useAuth(),{settings}=useAppSettings(),{incomingCall,currentCall,callStatus}=useCall();
  const id=user?.is_anonymous?undefined:user?.id;
  const allowed=isNativeAndroid&&!!id&&settings.notifications_enabled!==false&&!incomingCall&&!currentCall&&callStatus==="idle";
  const [hidden,setHidden]=useState<string|null>(null);
  const {status,busy,change}=useNativePushConsent(id,allowed,2500);
  if(!allowed||!id||hidden===id||nativeNoticeSuppressed(id)||!status?.available||status.enabled||status.optedOut||status.permission==="denied"||status.permission==="unknown")return null;
  const dismiss=()=>{snoozeNativeNotice(id);setHidden(id);};
  const enable=async()=>{
    const result=await change(true);
    if(result?.enabled){setHidden(id);toast({title:"Android alerts enabled",description:"Device enrollment verified."});}
    else if(result?.permission==="denied"){snoozeNativeNotice(id);setHidden(id);}
    else if(result)toast({title:"Notifications aren't enabled yet",description:"You can finish setup in notification settings."});
  };
  const disable=()=>{setHidden(id);void change(false);};
  return <section aria-label="Android notification setup" className="rounded-2xl border border-border bg-card p-3 mb-3 flex items-start gap-3">
    <div className="h-9 w-9 shrink-0 rounded-xl bg-primary/10 text-primary flex items-center justify-center"><BellRing size={18} aria-hidden="true"/></div>
    <div className="flex-1 min-w-0">
      <h2 className="text-sm font-semibold">Don't miss calls or messages</h2>
      <p className="text-xs text-muted-foreground mt-1">Get Prangon notifications even when the app is closed. You're in control.</p>
      <div className="mt-2 flex flex-wrap items-center gap-2">
        <Button size="sm" disabled={busy||status.pending} onClick={()=>void enable()}>{busy||status.pending?"Enabling…":"Enable notifications"}</Button>
        <Button size="sm" variant="ghost" disabled={busy} onClick={disable}>No thanks</Button>
        <Link to="/settings?section=notifications" className="text-xs text-primary font-medium px-1 py-2">Settings</Link>
      </div>
    </div>
    <button type="button" className="p-2 -mr-1 -mt-1 shrink-0 text-muted-foreground" aria-label="Remind me later" disabled={busy} onClick={dismiss}><X size={17} aria-hidden="true"/></button>
  </section>;
}
