import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { adminRpc } from "@/lib/adminOperations";
import { Button } from "@/components/ui/button";
import { Dialog,DialogContent,DialogHeader,DialogTitle,DialogDescription,DialogFooter } from "@/components/ui/dialog";
import { Textarea } from "@/components/ui/textarea";
import { toast } from "@/hooks/use-toast";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { Shield, MessageSquare, Video, PenTool, Camera, RefreshCw, Settings } from "lucide-react";
const options=[
 {key:"maintenance_mode",label:"Maintenance mode",description:"Blocks protected app pages for regular accounts. Existing authorized staff retain access. This is not an API-wide outage switch.",Icon:Settings},
 {key:"messaging_enabled",label:"New messages",description:"Allows new direct and group messages. Existing conversation history remains readable.",Icon:MessageSquare},
 {key:"calls_enabled",label:"Outgoing calls",description:"Allows new audio/video call invitations. Existing call cleanup remains available.",Icon:Video},
 {key:"posting_enabled",label:"Posts, reels, circles & notes",description:"Allows new feed posts, circle posts, reels and notes. Existing content remains visible.",Icon:PenTool},
 {key:"stories_enabled",label:"New stories",description:"Allows new story creation. Existing stories remain governed by audience and expiry.",Icon:Camera},
];
export const AdminFeatureControls=({showConfiguration=false,messengerOnly=false}:{showConfiguration?:boolean;messengerOnly?:boolean})=>{
 const client=useQueryClient(),{refetch}=useAppSettings(),[pending,setPending]=useState<{key:string;label:string;enabled:boolean}|null>(null),[reason,setReason]=useState("");
 const q=useQuery({queryKey:["app-settings"],queryFn:async()=>{const {data,error}=await supabase.from("app_settings").select("setting_key,setting_value,description,updated_at");if(error)throw error;return data;}});
 const mutation=useMutation({mutationFn:()=>adminRpc("admin_set_operational_setting",{p_key:pending!.key,p_enabled:pending!.enabled,p_reason:reason.trim()}),onSuccess:()=>{client.invalidateQueries({queryKey:["app-settings"]});client.invalidateQueries({queryKey:["admin-logs"]});refetch();setPending(null);setReason("");toast({title:"Setting updated and audited"});},onError:(e:Error)=>toast({title:"Setting not changed",description:e.message,variant:"destructive"})});
 return <div className="admin-stack"><section className="admin-panel"><div className="admin-panel-header"><div><h3>{messengerOnly?"Messenger operations":"System controls"}</h3><p>Server-enforced publishing controls and app maintenance. Every change requires a reason.</p></div><Button size="icon" variant="ghost" aria-label="Refresh settings" onClick={()=>q.refetch()}><RefreshCw size={17}/></Button></div>
 {q.isError?<p role="alert" className="admin-empty">Settings unavailable. No changes can be made.</p>:q.isLoading?<p className="admin-empty">Loading settings…</p>:options.filter(x=>!messengerOnly||["messaging_enabled","calls_enabled"].includes(x.key)).map(o=>{const row=q.data?.find(r=>r.setting_key===o.key),enabled=row?.setting_value===true||row?.setting_value==="true";return <div className="admin-member-row" key={o.key}><o.Icon size={21} className="shrink-0 text-muted-foreground"/><div className="flex-1 min-w-0"><strong className="text-sm">{o.label}</strong><p className="text-xs text-muted-foreground leading-relaxed">{o.description}</p><p className="text-xs mt-1">{row?(enabled?"Enabled":"Disabled"):"Unavailable"}</p></div><Button size="sm" variant="outline" disabled={!row||mutation.isPending} onClick={()=>{setPending({key:o.key,label:o.label,enabled:!enabled});setReason("");}}>{enabled?"Disable":"Enable"}</Button></div>})}
 </section>
 {showConfiguration&&<section className="admin-panel"><div className="admin-panel-header"><div><h3>Other recorded configuration</h3><p>Read-only: not verified server-enforced controls.</p></div></div>{q.data?.filter(row=>!options.some(o=>o.key===row.setting_key)).map(row=><div className="admin-member-row" key={row.setting_key}><span><strong>{row.setting_key.replace(/_/g," ")}</strong><small>{row.description}</small></span><strong className="text-xs">{typeof row.setting_value==="object"?"Configured":String(row.setting_value)}</strong></div>)}</section>}
 <Dialog open={!!pending} onOpenChange={open=>{if(!open&&!mutation.isPending)setPending(null);}}><DialogContent><DialogHeader><DialogTitle>{pending?.enabled?"Enable":"Disable"} {pending?.label}?</DialogTitle><DialogDescription>This changes platform-wide access. The action and reason will be recorded in the audit log.</DialogDescription></DialogHeader><Textarea aria-label="Setting change reason" value={reason} onChange={e=>setReason(e.target.value)} maxLength={500} placeholder="Reason for this operational change"/><DialogFooter><Button variant="outline" disabled={mutation.isPending} onClick={()=>setPending(null)}>Cancel</Button><Button variant="destructive" disabled={reason.trim().length<3||mutation.isPending} onClick={()=>mutation.mutate()}>Confirm change</Button></DialogFooter></DialogContent></Dialog></div>;
};
