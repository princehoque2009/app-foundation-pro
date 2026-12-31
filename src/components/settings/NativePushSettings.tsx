import { useNativePushConsent } from "@/lib/nativePushConsent";
import { useAuth } from "@/contexts/AuthContext";
import { Card,CardContent,CardDescription,CardHeader,CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { nativeRequest } from "@/lib/nativeBridge";
import { Bell } from "lucide-react";
import { toast } from "@/hooks/use-toast";
export const NativePushSettings=()=>{
  const {user}=useAuth();const owner=user?.is_anonymous?undefined:user?.id;
  const {status,busy,refresh,change}=useNativePushConsent(owner);
  const toggle=async(next:boolean)=>{
    if(!owner||busy)return;const result=await change(next);
    if(!result)return;
    if(result.enabled===next)toast({title:next?"Android alerts enabled":"Android alerts disabled",description:next?"Device enrollment verified. Actual delivery depends on the Android push service.":undefined});
    else toast({title:"Could not confirm notification preference",description:result.status||"Open Android notification settings and try again.",variant:"destructive"});
  };
  const openSettings=async()=>{if(!owner)return;try{await nativeRequest("push/settings",{userId:owner},15000);}catch{toast({title:"Couldn't open Android notification settings",variant:"destructive"});}};
  return <Card>
    <CardHeader>
      <CardTitle className="flex items-center gap-2 text-base"><Bell className="h-5 w-5"/>Android notifications</CardTitle>
      <CardDescription>Enable account-bound native alerts on this Android device. Closed-app message alerts may be generic for privacy; tap an active call alert to open Prangon. Voice and video use the bundled web call interface while it is running.</CardDescription>
    </CardHeader>
    <CardContent>
      <div className="flex items-center justify-between gap-3">
        <Label htmlFor="native-push">Enable push notifications</Label>
        <Switch id="native-push" disabled={!status?.available||busy||status.pending||!owner} checked={!!status?.enabled} onCheckedChange={next=>void toggle(next)}/>
      </div>
      <p className="mt-3 text-xs text-muted-foreground" role="status">{!status?"Checking Android notification setup…":status.status||(status.enabled?"Device enrolled. Delivery is not verified until an alert is received.":status.available?"Notifications are off on this device.": "Native push is not configured in this build.")}</p>
      <Button variant="outline" size="sm" className="mt-4" disabled={busy} onClick={()=>void openSettings()}>Android notification settings</Button>
      <Button variant="ghost" size="sm" className="mt-4 ml-2" disabled={busy} onClick={()=>void refresh()}>Check again</Button>
    </CardContent>
  </Card>;
};
