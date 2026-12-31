import { ReactNode, useState } from "react";
import { Link } from "react-router-dom";
import { cn } from "@/lib/utils";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Sheet, SheetContent, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { useAuth } from "@/contexts/AuthContext";
import { useQuery } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAdminSnapshot } from "@/lib/adminOperations";
import { Activity, ArrowLeft, BadgeCheck, Bell, ChevronRight, FileText, Flag, Headphones, LayoutDashboard, Menu, MessageSquare, Search, Settings, Shield, Users, Wallet, Megaphone } from "lucide-react";
import "./AdminConsole.css";

const navGroups=[
 {label:"Workspace",items:[{id:"dashboard",label:"Overview",icon:LayoutDashboard,keywords:"dashboard stats analytics"},{id:"users",label:"Members",icon:Users,keywords:"users profile accounts roles"},{id:"content",label:"Content & Circles",icon:FileText,keywords:"posts stories reels circle"},{id:"messenger",label:"Messenger",icon:MessageSquare,keywords:"chat notes calls" }]},
 {label:"Review queues",items:[{id:"reports",label:"Moderation",icon:Flag,keywords:"reports abuse safety"},{id:"verification",label:"Verification",icon:BadgeCheck,keywords:"badge approved"},{id:"support",label:"Support",icon:Headphones,keywords:"tickets help"}]},
 {label:"Platform",items:[{id:"notifications",label:"Notifications",icon:Bell,keywords:"push announcement delivery"},{id:"features",label:"System controls",icon:Shield,keywords:"feature maintenance"},{id:"advertisements",label:"Advertisements",icon:Megaphone,keywords:"ads campaigns"},{id:"revenue",label:"Revenue",icon:Wallet,keywords:"wallet money"},{id:"settings",label:"Settings",icon:Settings,keywords:"app configuration"},{id:"logs",label:"Audit logs",icon:Activity,keywords:"actions history"}]},
];
export const ADMIN_SECTIONS=navGroups.flatMap(g=>g.items);
export const AdminLayout=({children,activeSection,onSectionChange}:{children:ReactNode;activeSection:string;onSectionChange:(section:string)=>void})=>{
 const {user}=useAuth(),[open,setOpen]=useState(false),[query,setQuery]=useState("");
 const {data:s}=useAdminSnapshot();
 const profile=useQuery({queryKey:["admin-profile",user?.id],queryFn:async()=>{const {data,error}=await supabase.from("profiles").select("username,display_name,avatar_url").eq("id",user!.id).single();if(error)throw error;return data;},enabled:!!user?.id});
 const badge=(id:string)=>id==="reports"?s?.pending_reports:id==="verification"?s?.pending_verifications:id==="support"?s?.open_support:undefined;
 const select=(id:string)=>{onSectionChange(id);setOpen(false);setQuery("");window.scrollTo({top:0,behavior:"instant"});};
 const nav=()=> <><div className="admin-brand"><div className="admin-brand-icon"><Shield size={22}/></div><div><strong>Prangon</strong><small>Administration</small></div></div><nav className="admin-nav" aria-label="Admin navigation">{navGroups.map(g=><section key={g.label}><p>{g.label}</p>{g.items.map(({id,label,icon:Icon})=><button key={id} onClick={()=>select(id)} aria-current={activeSection===id?"page":undefined} className={cn("admin-nav-item",activeSection===id&&"admin-nav-active")}><Icon size={18}/><span>{label}</span>{!!badge(id)&&<b>{badge(id)}</b>}</button>)}</section>)}</nav><div className="admin-nav-profile"><Avatar className="h-10 w-10"><AvatarImage src={profile.data?.avatar_url||undefined}/><AvatarFallback>{profile.data?.username?.[0]?.toUpperCase()||"A"}</AvatarFallback></Avatar><div><strong>{profile.data?.display_name||profile.data?.username||"Administrator"}</strong><small>Admin access</small></div></div></>;
 const normalized=query.trim().toLowerCase(), results=normalized?ADMIN_SECTIONS.filter(x=>`${x.label} ${x.keywords}`.toLowerCase().includes(normalized)).sort((a,b)=>Number(!a.label.toLowerCase().startsWith(normalized))-Number(!b.label.toLowerCase().startsWith(normalized))):[];
 return <div className="admin-console">
   <aside className="admin-sidebar">{nav()}</aside>
   <main className="admin-main">
     <header className="admin-topbar">
       <div className="admin-topbar-title"><div className="admin-mobile-menu"><Sheet open={open} onOpenChange={setOpen}><SheetTrigger asChild><Button size="icon" variant="ghost" aria-label="Open admin navigation"><Menu size={22}/></Button></SheetTrigger><SheetContent side="left" className="admin-console admin-mobile-sheet p-0"><SheetTitle className="sr-only">Admin navigation</SheetTitle>{nav()}</SheetContent></Sheet></div><div><small>Administration /</small><h1>{ADMIN_SECTIONS.find(x=>x.id===activeSection)?.label||"Overview"}</h1></div></div>
       <div className="admin-topbar-actions"><div className="admin-global-search" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget as Node))setQuery("");}}><Search size={16}/><Input aria-label="Search admin sections" value={query} onChange={e=>setQuery(e.target.value)} placeholder="Find a tool" onKeyDown={e=>{if(e.key==="Escape")setQuery("");if(e.key==="Enter"&&results[0])select(results[0].id);}}/>
       {!!normalized&&<div className="admin-search-results">{results.length?results.map(r=><button key={r.id} onPointerDown={e=>e.preventDefault()} onClick={()=>select(r.id)}><r.icon size={16}/>{r.label}<ChevronRight size={14}/></button>):<p>No matching tools</p>}</div>}</div>
       <Link to="/" className="admin-exit"><ArrowLeft size={16}/><span>Exit admin</span></Link></div>
     </header>
     <div className="admin-content">{children}</div>
   </main>
 </div>;
};
