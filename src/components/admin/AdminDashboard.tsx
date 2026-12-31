import { useQuery } from "@tanstack/react-query";
import { useAuth } from "@/contexts/AuthContext";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { AlertCircle, ArrowUpRight, BadgeCheck, Bell, CircleDot, Film, Flag, Headphones, MessageCircle, Phone, RefreshCw, Users, FileText, Image, StickyNote, Megaphone, ShieldCheck } from "lucide-react";
import { useAdminSnapshot, formatCount, adminRpc } from "@/lib/adminOperations";

export const AdminDashboard=({onNavigate}:{onNavigate:(section:string,filter?:string)=>void})=>{
  const snapshot=useAdminSnapshot(),s=snapshot.data;
  const {user}=useAuth();
  const recent=useQuery({queryKey:["admin-recent-users",user?.id],queryFn:async()=>{
    const data=await adminRpc<{rows:{id:string;username:string;display_name:string|null;avatar_url:string|null;created_at:string;is_verified:boolean}[]}>("admin_member_directory",{p_size:5});
    return data.rows;
  },staleTime:30_000,enabled:!!user?.id});
  const queues=[
    {label:"Reports",detail:"Awaiting moderation",count:s?.pending_reports,icon:Flag,section:"reports",filter:"pending"},
    {label:"Verification",detail:"Requests to review",count:s?.pending_verifications,icon:BadgeCheck,section:"verification",filter:"pending"},
    {label:"Support",detail:"Open or in progress",count:s?.open_support,icon:Headphones,section:"support",filter:"open"},
  ];
  const metrics=[
    {label:"Members",count:s?.users,detail:`${formatCount(s?.verified)} verified · ${formatCount(s?.suspended)} suspended`,icon:Users,section:"users"},
    {label:"Posts & reels",count:s?.posts,detail:`${formatCount(s?.reels)} reels included`,icon:FileText,section:"content"},
    {label:"Circles",count:s?.circles,detail:"Community groups",icon:CircleDot,section:"content"},
    {label:"Active stories",count:s?.active_stories,detail:"Not expired",icon:Image,section:"content"},
    {label:"Active notes",count:s?.active_notes,detail:"Aggregate only",icon:StickyNote,section:"messenger"},
    {label:"Messages",count:s?.messages_24h,detail:"Past 24 hours · aggregate",icon:MessageCircle,section:"messenger"},
    {label:"Call invitations",count:s?.calls_24h,detail:"Past 24 hours · aggregate",icon:Phone,section:"messenger"},
    {label:"Active advertisements",count:s?.active_ads,detail:"Enabled campaigns",icon:Megaphone,section:"advertisements"},
  ];
  const max=Math.max(1,...(s?.series||[]).flatMap(x=>[x.users,x.posts]));
  return <div className="admin-stack">
    <div className="admin-dashboard-intro">
      <div><p className="admin-eyebrow"><ShieldCheck size={14}/> Operations</p><h2>Platform overview</h2><p className="text-muted-foreground text-sm">Manage the community, review queues and monitor delivery.</p></div>
      <Button variant="outline" size="sm" className="gap-2 shrink-0" onClick={()=>{snapshot.refetch();recent.refetch();}} disabled={snapshot.isFetching}><RefreshCw size={15} className={snapshot.isFetching?"animate-spin":""}/>Refresh</Button>
    </div>
    <div className="admin-snapshot-status"><span className={s&&!snapshot.isError?"admin-status-dot":"admin-status-dot admin-status-off"}/><span>{snapshot.isError?"Snapshot unavailable. Counts are not estimated.":s?`Last updated ${new Date(s.as_of).toLocaleString()} · refreshes every 45s`:"Loading verified platform counts…"}</span></div>
    {snapshot.isError&&<div className="admin-warning" role="alert"><AlertCircle size={18}/><span>Unable to load secure platform statistics. Use Refresh to retry.</span></div>}
    <section aria-label="Action queues" className="admin-queue-grid">
      {queues.map(({label,detail,count,icon:Icon,section,filter})=><button key={section} className="admin-queue-card" onClick={()=>onNavigate(section,filter)}><div><Icon size={21}/><span className="admin-count">{formatCount(count)}</span></div><div className="admin-queue-label"><span><strong>{label}</strong><small>{detail}</small></span><ArrowUpRight size={16}/></div></button>)}
    </section>
    <section aria-label="Platform totals"><div className="admin-section-title"><h3>Platform totals</h3><span>Current data</span></div><div className="admin-metrics-grid">
      {metrics.map(({label,count,detail,icon:Icon,section})=><button key={label} className="admin-metric" onClick={()=>onNavigate(section)}><div className="admin-metric-top"><Icon size={18}/><ArrowUpRight size={14}/></div><strong>{formatCount(count)}</strong><span>{label}</span><small>{detail}</small></button>)}
    </div></section>
    <div className="admin-two-column">
      <section className="admin-panel"><div className="admin-panel-header"><div><h3>Activity, last 7 days</h3><p>New accounts and posts · UTC</p></div></div>
        {s?<><div className="admin-chart-legend"><span><i className="admin-chart-users"/>New users</span><span><i className="admin-chart-posts"/>Posts</span></div><div className="admin-bar-chart">{s.series.map(day=><div key={day.date} className="admin-bar-day"><div className="admin-bar-pair"><i className="admin-chart-users" style={{height:Math.max(2,day.users/max*100)+"%"}} title={`${day.users} users`}/><i className="admin-chart-posts" style={{height:Math.max(2,day.posts/max*100)+"%"}} title={`${day.posts} posts`}/></div><span>{new Date(day.date+"T00:00:00Z").toLocaleDateString(undefined,{weekday:"short",timeZone:"UTC"})}</span><small>{day.users} / {day.posts}</small></div>)}</div></>:<p className="admin-empty">No snapshot available.</p>}
      </section>
      <section className="admin-panel"><div className="admin-panel-header"><div><h3>Push delivery</h3><p>Queue outcomes, not device receipts</p></div><Bell size={19}/></div><div className="admin-delivery-grid">
        {[["Registered subscriptions",s?.push_registrations],["Pending / processing",s?.push_backlog],["Provider accepted · 24h",s?.push_accepted_24h],["Other completions · 24h",s?.push_not_sent_24h]].map(([label,count])=><div key={String(label)}><strong>{formatCount(count as number|undefined)}</strong><small>{label}</small></div>)}
      </div><p className="admin-panel-note">Provider acceptance is not proof of a device displaying a notification. No push credentials are exposed here.</p><Button variant="ghost" size="sm" onClick={()=>onNavigate("notifications")} className="gap-1">Notification tools <ArrowUpRight size={14}/></Button></section>
    </div>
    <div className="admin-two-column">
      <section className="admin-panel"><div className="admin-panel-header"><div><h3>Newest members</h3><p>Recent account registrations</p></div><Button variant="ghost" size="sm" onClick={()=>onNavigate("users")}>View all <ArrowUpRight size={14}/></Button></div>
        {recent.isError?<p className="admin-empty">Unable to load members.</p>:recent.isLoading?<p className="admin-empty">Loading…</p>:!recent.data?.length?<p className="admin-empty">No accounts found.</p>:recent.data.map(member=><button key={member.id} className="admin-member-row" onClick={()=>onNavigate("users",member.id)}><Avatar className="h-10 w-10"><AvatarImage src={member.avatar_url||undefined}/><AvatarFallback>{member.username?.slice(0,1).toUpperCase()}</AvatarFallback></Avatar><span><strong>{member.display_name||member.username}{member.is_verified&&<BadgeCheck size={15}/>}</strong><small>@{member.username} · {new Date(member.created_at).toLocaleDateString()}</small></span><ArrowUpRight size={15}/></button>)}
      </section>
      <section className="admin-panel"><div className="admin-panel-header"><div><h3>Pending reports by category</h3><p>Actual open moderation queue</p></div><Button variant="ghost" size="sm" onClick={()=>onNavigate("reports","pending")}>Review <ArrowUpRight size={14}/></Button></div>
        {!s?<p className="admin-empty">Data unavailable.</p>:!s.report_types.length?<p className="admin-empty">No pending reports.</p>:<div className="admin-report-breakdown">{s.report_types.map(r=><div key={r.type}><span>{r.type.replace(/_/g," ")}</span><div><i style={{width:(r.count/Math.max(1,s.pending_reports)*100)+"%"}}/></div><strong>{r.count}</strong></div>)}</div>}
      </section>
    </div>
  </div>
};
