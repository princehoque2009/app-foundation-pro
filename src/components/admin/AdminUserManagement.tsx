import { useEffect, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import type { Tables } from "@/integrations/supabase/types";
import { useAuth } from "@/contexts/AuthContext";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogFooter } from "@/components/ui/dialog";
import { Textarea } from "@/components/ui/textarea";
import { toast } from "@/hooks/use-toast";
import { AlertTriangle, ArrowLeft, ArrowRight, BadgeCheck, Ban, Eye, FileX, MessageSquareOff, RefreshCw, Shield, UserCog } from "lucide-react";
import { adminRpc } from "@/lib/adminOperations";
import { getProfileTheme } from "@/lib/profileThemes";
type Profile=Tables<"profiles">;
const PAGE=30;
const filterOptions=[["all","All members"],["verified","Verified"],["suspended","Suspended"],["restricted","Restricted"]] as const;
type Filter=typeof filterOptions[number][0];
const roles=["admin","moderator","advisor","support"] as const;
type Role=typeof roles[number];
type Action="warn"|"suspend"|"ban"|"unsuspend"|"disable_messaging"|"enable_messaging"|"disable_posting"|"enable_posting"|"remove_verification"|"disable_group_creation"|"enable_group_creation";
const actions:Record<Action,{label:string;description:string;icon:typeof Ban;danger?:boolean}>={
 warn:{label:"Send warning",description:"Sends a signed admin warning to this account and records it in the audit log.",icon:AlertTriangle},
 suspend:{label:"Temporary suspension",description:"Blocks access to protected app pages and new posts, notes, messages and calls until the chosen end date.",icon:Ban,danger:true},
 ban:{label:"Indefinite suspension",description:"Blocks protected app access and new publishing until another administrator removes the suspension. This is not account deletion.",icon:Ban,danger:true},
 unsuspend:{label:"Lift suspension",description:"Restores protected app access. Separate posting and messaging restrictions are unchanged.",icon:Shield},
 disable_messaging:{label:"Restrict messaging",description:"Stops new messages and outgoing call invitations from this account. Existing conversations remain readable.",icon:MessageSquareOff,danger:true},
 enable_messaging:{label:"Restore messaging",description:"Allows new messages and outgoing call invitations, unless another restriction applies.",icon:MessageSquareOff},
 disable_posting:{label:"Restrict posting",description:"Stops new feed posts, reels, circle posts, stories and notes from this account.",icon:FileX,danger:true},
 enable_posting:{label:"Restore posting",description:"Re-enables publishing unless another restriction applies.",icon:FileX},
 disable_group_creation:{label:"Restrict circle creation",description:"Prevents this account from creating new Circles.",icon:Ban,danger:true},
 enable_group_creation:{label:"Restore circle creation",description:"Allows this account to create Circles.",icon:Shield},
 remove_verification:{label:"Remove verification",description:"Removes this account's verified badge. Does not alter its roles or balance.",icon:BadgeCheck,danger:true},
};
const isSuspended=(u:Profile)=>!!u.is_suspended&&(!u.suspended_until||new Date(u.suspended_until)>new Date());
const date=(s:string|null|undefined)=>s?new Date(s).toLocaleDateString():"Not set";
const ID=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
export const AdminUserManagement=({initialMember}:{initialMember?:string})=>{
 const {user}=useAuth(),client=useQueryClient();
 const [query,setQuery]=useState(initialMember||""),[search,setSearch]=useState(initialMember||""),[filter,setFilter]=useState<Filter>("all"),[page,setPage]=useState(0);
 const [selectedId,setSelectedId]=useState<string|null>(initialMember&&ID.test(initialMember)?initialMember:null);
 const [action,setAction]=useState<Action|null>(null),[roleChange,setRoleChange]=useState<{role:Role;add:boolean}|null>(null),[reason,setReason]=useState(""),[days,setDays]=useState(7);
 useEffect(()=>{if(initialMember&&ID.test(initialMember)){setQuery(initialMember);setSearch(initialMember);setSelectedId(initialMember);setFilter("all");setPage(0);}},[initialMember]);
 useEffect(()=>{const timer=setTimeout(()=>{setSearch(query.trim());setPage(0);},250);return()=>clearTimeout(timer);},[query]);
 const listing=useQuery({queryKey:["admin-users",user?.id,search,filter,page],queryFn:()=>adminRpc<{rows:Profile[];count:number}>("admin_member_directory",{p_search:search,p_filter:filter,p_page:page,p_size:PAGE})});
 const detail=useQuery({queryKey:["admin-member",user?.id,selectedId],queryFn:()=>adminRpc<Profile>("admin_member_directory",{p_member_id:selectedId}),enabled:!!selectedId});
 const roleData=useQuery({queryKey:["admin-member-roles",user?.id,selectedId],queryFn:async()=>{const {data,error}=await supabase.from("user_roles").select("role").eq("user_id",selectedId!);if(error)throw error;return data.map(x=>x.role);},enabled:!!selectedId});
 const audit=useQuery({queryKey:["admin-member-audit",user?.id,selectedId],queryFn:async()=>{const {data,error}=await supabase.from("admin_logs").select("id,action_type,created_at,details").eq("target_type","user").eq("target_id",selectedId!).order("created_at",{ascending:false}).limit(6);if(error)throw error;return data;},enabled:!!selectedId});
 const selected=detail.data;
 const reload=()=>{for(const key of ["admin-users","admin-member","admin-member-roles","admin-member-audit","admin-logs","admin-operations-snapshot","admin-recent-users"])client.invalidateQueries({queryKey:[key]});};
 const submit=useMutation({mutationFn:async()=>{if(!selectedId||selectedId===user?.id||reason.trim().length<3)throw Error("Choose another account and enter a reason");
   if(action)return adminRpc("admin_account_action",{p_user_id:selectedId,p_action:action,p_reason:reason.trim(),p_days:action==="suspend"?days:null});
   if(roleChange)return adminRpc("admin_change_role",{p_user_id:selectedId,p_role:roleChange.role,p_add:roleChange.add,p_reason:reason.trim()});
   throw Error("Choose an action");
 },onSuccess:()=>{reload();setAction(null);setRoleChange(null);setReason("");toast({title:"Admin action recorded"});},onError:(e:Error)=>toast({title:"Action not completed",description:e.message,variant:"destructive"})});
 const close=()=>{if(submit.isPending)return;setSelectedId(null);setAction(null);setRoleChange(null);setReason("");};
 const begin=(a:Action)=>{setReason("");setAction(a);setRoleChange(null);};
 const tags=(u:any)=><div className="admin-user-tags">{u.is_verified&&<span>Verified</span>}{isSuspended(u)&&<span className="admin-danger-tag">Suspended</span>}{u.messaging_disabled&&<span className="admin-danger-tag">Messaging restricted</span>}{u.posting_disabled&&<span className="admin-danger-tag">Posting restricted</span>}{u.can_create_groups===false&&<span className="admin-danger-tag">Circles restricted</span>}</div>;
 return <div className="admin-stack">
   <div className="admin-dashboard-intro"><div><p className="admin-eyebrow"><UserCog size={14}/> Member directory</p><h2>Manage accounts</h2><p className="text-sm text-muted-foreground">View profiles, restrict activity and manage staff roles with reasoned audit records.</p></div></div>
   <section className="admin-panel">
    <div className="admin-user-toolbar"><Input aria-label="Search members" value={query} onChange={e=>setQuery(e.target.value)} placeholder="Username, display name or account ID"/><Button variant="outline" size="icon" aria-label="Refresh members" onClick={()=>listing.refetch()}><RefreshCw size={16} className={listing.isFetching?"animate-spin":""}/></Button></div>
    <div className="admin-user-filter mt-3 mb-4">{filterOptions.map(([id,label])=><button type="button" key={id} aria-pressed={filter===id} onClick={()=>{setFilter(id);setPage(0);}}>{label}</button>)}</div>
    <div className="admin-section-title"><h3>Members</h3><span>{listing.data?listing.data.count.toLocaleString()+" matches":"N/A"}</span></div>
    {listing.isError?<p role="alert" className="admin-empty">Could not load accounts. Retry using Refresh.</p>:listing.isLoading?<p className="admin-empty">Loading accounts…</p>:!listing.data?.rows.length?<p className="admin-empty">No matching accounts.</p>:<div className="admin-user-list">{listing.data.rows.map(u=><div key={u.id} className="admin-user-row"><Avatar className="h-12 w-12 shrink-0"><AvatarImage src={u.avatar_url||undefined}/><AvatarFallback>{u.username?.[0]?.toUpperCase()}</AvatarFallback></Avatar><div className="admin-user-identity"><strong>{u.display_name||u.username}{u.is_verified&&<BadgeCheck size={16} className="text-primary"/>}</strong><small>@{u.username} · joined {date(u.created_at)}</small>{tags(u)}</div><Button variant="outline" size="sm" className="gap-1 shrink-0" onClick={()=>setSelectedId(u.id)} aria-label={`View ${u.username} details`}><Eye size={15}/> View</Button></div>)}</div>}
    <div className="flex items-center justify-between mt-4"><Button size="sm" variant="outline" disabled={page===0||listing.isFetching} onClick={()=>setPage(p=>p-1)}><ArrowLeft size={15}/> Previous</Button><span className="text-xs text-muted-foreground">Page {page+1} / {Math.max(1,Math.ceil((listing.data?.count||0)/PAGE))}</span><Button size="sm" variant="outline" disabled={(page+1)*PAGE>=(listing.data?.count||0)||listing.isFetching} onClick={()=>setPage(p=>p+1)}>Next <ArrowRight size={15}/></Button></div>
   </section>
   <Dialog open={!!selectedId} onOpenChange={value=>{if(!value)close();}}><DialogContent className="max-w-[calc(100vw-1rem)] sm:max-w-xl max-h-[90dvh] overflow-y-auto"><DialogHeader><DialogTitle>Member profile</DialogTitle><DialogDescription>Account details and permissioned administrative actions.</DialogDescription></DialogHeader>
   {detail.isError?<p role="alert">Couldn't load this account.</p>:!selected?<p className="admin-empty">Loading member…</p>:<>
    <div className="relative rounded-2xl border border-border overflow-hidden"><div className="h-24 bg-muted">{selected.cover_photo_url&&!selected.cover_photo_url.toLowerCase().includes(".gif")&&<img className="w-full h-full object-cover" alt="Profile cover" src={selected.cover_photo_url}/>}</div><div className="flex gap-3 px-4 pb-4 items-end"><Avatar className="h-20 w-20 -mt-9 border-4 border-background shrink-0"><AvatarImage alt={selected.username+" profile photo"} src={selected.avatar_url||undefined}/><AvatarFallback>{selected.username?.[0]?.toUpperCase()}</AvatarFallback></Avatar><div className="min-w-0 pt-2"><strong className="block text-base break-words">{selected.display_name||selected.username}</strong><span className="text-sm text-muted-foreground break-all">@{selected.username}</span>{tags(selected)}</div></div>{selected.bio&&<p className="px-4 pb-4 text-sm whitespace-pre-wrap break-words">{selected.bio}</p>}</div>
    <div className="admin-user-details">{[["Account ID",selected.id],["Joined",date(selected.created_at)],["Last profile update",date(selected.updated_at)],["Country",selected.country||"Not set"],["Account type",selected.account_type||"Not set"],["Auth provider",selected.auth_provider||"Not set"],["Profile theme",getProfileTheme(selected.profile_theme).label],["Followers",String(selected.followers_count??0)],["Following",String(selected.following_count??0)],["Group creation",selected.can_create_groups?"Allowed":"Disabled"],["Staff roles",roleData.isError?"Unavailable":roleData.isLoading?"Loading…":roleData.data?.join(", ")||"user"]].map(([k,v])=><div key={k}><small>{k}</small><strong>{v}</strong></div>)}</div>
    {isSuspended(selected)&&<div className="admin-warning"><Ban size={18}/><div><strong>{selected.suspended_until?"Suspended until "+date(selected.suspended_until):"Indefinitely suspended"}</strong><p>{selected.suspension_reason||"No recorded reason"}</p></div></div>}
    {selected.id===user?.id?<p className="text-xs text-muted-foreground">You cannot take moderation or role actions on your own account.</p>:roleData.data&&<>
      <div><h3 className="font-semibold text-sm mb-2">Account actions</h3><div className="admin-action-grid">{(["warn",...(isSuspended(selected)?["unsuspend"]:["suspend","ban"]),selected.messaging_disabled?"enable_messaging":"disable_messaging",selected.posting_disabled?"enable_posting":"disable_posting",selected.can_create_groups===false?"enable_group_creation":"disable_group_creation",...(selected.is_verified?["remove_verification"]:[])] as Action[]).filter(a=>!roleData.data.includes("admin")||!["suspend","ban","disable_messaging","disable_posting","disable_group_creation"].includes(a)).map(a=>{const x=actions[a];return <Button key={a} variant="outline" className={x.danger?"text-destructive gap-2":"gap-2"} size="sm" onClick={()=>begin(a)}><x.icon size={15}/>{x.label}</Button>})}</div></div>
      <div><h3 className="font-semibold text-sm mb-2">Staff permissions</h3><div className="admin-action-grid">{roles.map(role=>{const assigned=roleData.data.includes(role);return <Button key={role} variant="outline" size="sm" onClick={()=>{setReason("");setAction(null);setRoleChange({role,add:!assigned});}}><Shield size={15}/>{assigned?"Remove":"Grant"} {role}</Button>;})}</div></div>
    </>}
    {(action||roleChange)&&<div className="admin-panel border-primary/40 space-y-3" role="region" aria-label="Confirm administrative action"><h3 className="font-semibold">{action?actions[action].label:`${roleChange?.add?"Grant":"Remove"} ${roleChange?.role} role`}</h3><p className="text-sm text-muted-foreground">{action?actions[action].description:"Changes this account's staff access immediately. This action is audited."}</p>{action==="suspend"&&<label className="text-sm block">Suspension duration<select className="w-full mt-1 p-2 rounded-lg bg-background border" value={days} onChange={e=>setDays(Number(e.target.value))}>{[1,3,7,14,30].map(d=><option key={d} value={d}>{d} day{d!==1?"s":""}</option>)}</select></label>}<label className="text-sm block">Reason (required)<Textarea aria-label="Admin action reason" value={reason} onChange={e=>setReason(e.target.value)} maxLength={500} placeholder="Explain this administrative action"/></label><div className="flex gap-2 justify-end"><Button variant="outline" disabled={submit.isPending} onClick={()=>{setAction(null);setRoleChange(null);setReason("");}}>Cancel action</Button><Button variant={action&&actions[action].danger||roleChange?"destructive":"default"} disabled={reason.trim().length<3||submit.isPending} onClick={()=>submit.mutate()}>Confirm action</Button></div></div>}
    <div><h3 className="font-semibold text-sm mb-2">Recent account actions</h3>{audit.isError?<p className="text-xs text-muted-foreground">Audit records unavailable.</p>:audit.data?.length?audit.data.map(log=><div key={log.id} className="border-t border-border py-2 text-xs"><strong>{log.action_type.replace(/_/g," ")}</strong><span className="ml-2 text-muted-foreground">{date(log.created_at)}</span></div>):<p className="text-xs text-muted-foreground">No recent actions recorded.</p>}</div>
    <DialogFooter><Button variant="outline" disabled={submit.isPending} onClick={close}>Done</Button></DialogFooter>
   </>}
   </DialogContent></Dialog>
 </div>;
};
