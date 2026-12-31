import { useEffect,useRef,useState } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { Card,CardContent,CardDescription,CardHeader,CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { nativeRequest } from "@/lib/nativeBridge";
import { Bell } from "lucide-react";
import { toast } from "@/hooks/use-toast";
type Status={available:boolean;enabled:boolean;permission:string;status:string};
const safeStatus=(raw:unknown):Status=>{
  if(!raw||typeof raw!=="object")return {available:false,enabled:false,permission:"unknown",status:"Native notification service is unavailable."};
  const v=raw as Record<string,unknown>;
  return {available:v.available===true,enabled:v.available===true&&v.enabled===true,
    permission:typeof v.permission==="string"?v.permission:v.permission===true?"granted":v.permission===false?"denied":"unknown",
    status:typeof v.status==="string"&&v.status.length<=240&&!/bearer|access.token|refresh.token/i.test(v.status)?v.status:""};
};
export const NativePushSettings=()=>{
  const {user}=useAuth();
  const [status,setStatus]=useState<Status|null>(null),[busy,setBusy]=useState(false);
  const epoch=useRef(0);
  const refresh=async()=>{
    const g=epoch.current;
    try{const data=safeStatus(await nativeRequest("push/status",{},15000));if(g===epoch.current)setStatus(data);}
    catch{if(g===epoch.current)setStatus({available:false,enabled:false,permission:"unknown",status:"Couldn't verify native notifications."});}
  };
  useEffect(()=>{
    epoch.current++;setStatus(null);setBusy(false);
    if(!user?.id)return;
    void refresh();
    const resume=()=>{if(document.visibilityState==="visible")void refresh();};
    document.addEventListener("visibilitychange",resume);window.addEventListener("focus",resume);
    return()=>{epoch.current++;document.removeEventListener("visibilitychange",resume);window.removeEventListener("focus",resume);};
  },[user?.id]);
  const toggle=async(next:boolean)=>{
    if(!user?.id||busy)return;const g=epoch.current;setBusy(true);
    try{
      await nativeRequest(next?"push/enable":"push/disable",{},45000);
      const result=safeStatus(await nativeRequest("push/status",{},15000));
      if(g!==epoch.current)return;
      setStatus(result);
      if(result.enabled===next)toast({title:next?"Android alerts enabled":"Android alerts disabled",description:next?"Device enrollment verified. Actual delivery depends on the Android push service.":undefined});
      else toast({title:"Could not confirm notification preference",description:result.status||"Open Android notification settings and try again.",variant:"destructive"});
    }catch{if(g===epoch.current)toast({title:"Couldn't change Android notifications",description:"Check permission and try again.",variant:"destructive"});}
    finally{if(g===epoch.current)setBusy(false);}
  };
  const openSettings=async()=>{try{await nativeRequest("push/settings",{},15000);}catch{toast({title:"Couldn't open Android notification settings",variant:"destructive"});}};
  return <Card>
    <CardHeader>
      <CardTitle className="flex items-center gap-2 text-base"><Bell className="h-5 w-5"/>Android notifications</CardTitle>
      <CardDescription>Enable account-bound native alerts on this Android device. Closed-app message alerts may be generic for privacy; tap an active call alert to open Prangon. Voice and video use the bundled web call interface while it is running.</CardDescription>
    </CardHeader>
    <CardContent>
      <div className="flex items-center justify-between gap-3">
        <Label htmlFor="native-push">Enable push notifications</Label>
        <Switch id="native-push" disabled={!status?.available||busy||!user?.id} checked={!!status?.enabled} onCheckedChange={next=>void toggle(next)}/>
      </div>
      <p className="mt-3 text-xs text-muted-foreground" role="status">{!status?"Checking Android notification setup…":status.status||(status.enabled?"Device enrolled. Delivery is not verified until an alert is received.":status.available?"Notifications are off on this device.": "Native push is not configured in this build.")}</p>
      <Button variant="outline" size="sm" className="mt-4" disabled={busy} onClick={()=>void openSettings()}>Android notification settings</Button>
      <Button variant="ghost" size="sm" className="mt-4 ml-2" disabled={busy} onClick={()=>void refresh()}>Check again</Button>
    </CardContent>
  </Card>;
};
