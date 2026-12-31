import { Seo } from "@/components/seo/Seo";
import { MainLayout } from "@/components/layout/MainLayout";
import { useState, useMemo } from "react";
import { useSearchParams } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { CircleDot, Plus, Search, X, TrendingUp, Compass, Clock, Users, Mail, Check, Bookmark, ArrowUpRight, SlidersHorizontal, MessageCircle } from "lucide-react";
import { CircleCard } from "@/components/circles/CircleCard";
import { CirclePreviewItem } from "@/components/circles/CirclePreviewItem";
import { CircleFeedPost } from "@/components/circles/CircleFeedPost";
import { CreateCircleDialog } from "@/components/circles/CreateCircleDialog";
import { InsideCirclePage } from "@/components/circles/InsideCirclePage";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { SmartFeedAd } from "@/components/ads/SmartFeedAd";
import { useCircleBookmarks } from "@/hooks/useCircleBookmarks";
import "@/components/circles/CirclesUI.css";

const CATEGORIES=["All","Technology","Education","Gaming","Business","Science","Lifestyle","Sports","Music","Art","Health","Travel","General"];
const TABS=[{id:"discover",label:"Discover",Icon:Compass},{id:"mine",label:"Your circles",Icon:Users},{id:"updates",label:"Updates",Icon:MessageCircle},{id:"saved",label:"Saved",Icon:Bookmark}] as const;
type Mode=typeof TABS[number]["id"];
type Sort="active"|"popular"|"newest"|"name";
export default function Circles(){
 const {user}=useAuth(), queryClient=useQueryClient();
 const [params,setParams]=useSearchParams(), circleId=params.get("circle"), initialPostId=params.get("post");
 const [showCreate,setShowCreate]=useState(false),[mode,setMode]=useState<Mode>("discover"),[category,setCategory]=useState("All"),[search,setSearch]=useState(""),[sort,setSort]=useState<Sort>("active"),[privacy,setPrivacy]=useState("all"),[busy,setBusy]=useState<string|null>(null);
 const bookmarks=useCircleBookmarks(user?.id);
 const {data:allCircles=[],isLoading,isError,refetch}=useQuery({
  queryKey:["circles",user?.id],enabled:!!user?.id,
  queryFn:async()=>{
   const {data:circles,error}=await supabase.from("community_groups").select("*").order("created_at",{ascending:false});if(error)throw error;
   const [{data:memberCounts},{data:memberships},{data:recentPosts}]=await Promise.all([
    supabase.from("community_group_members").select("group_id"),
    supabase.from("community_group_members").select("group_id,role").eq("user_id",user!.id),
    supabase.from("community_group_posts").select("group_id,created_at").gte("created_at",new Date(Date.now()-86400000).toISOString()),
   ]);
   const counts:Record<string,number>={}, recent:Record<string,number>={}, roles:Record<string,string>={};
   memberCounts?.forEach(m=>{counts[m.group_id]=(counts[m.group_id]||0)+1});
   recentPosts?.forEach(p=>{recent[p.group_id]=(recent[p.group_id]||0)+1});
   memberships?.forEach(m=>{roles[m.group_id]=m.role});
   return (circles||[]).map(c=>({...c,is_member:!!roles[c.id]||c.created_by===user!.id,role:c.created_by===user!.id?"admin":roles[c.id],members_count:Math.max(c.members_count||0,counts[c.id]||0),recent_posts:recent[c.id]||0}));
  }
 });
 const myCircles=allCircles.filter(c=>c.is_member);
 const openCircle=(c:any,post?:string)=>{setParams(post?{circle:c.id,post}:{circle:c.id});window.scrollTo({top:0})};
 const closeCircle=()=>{setParams({});queryClient.invalidateQueries({queryKey:["circles"]});window.scrollTo({top:0})};
 const {data:feedPosts=[],isLoading:feedLoading}=useQuery({queryKey:["circle-feed-posts",myCircles.map(c=>c.id).join(",")],enabled:myCircles.length>0&&mode==="updates",queryFn:async()=>{const {data,error}=await supabase.from("community_group_posts").select("*").in("group_id",myCircles.map(c=>c.id)).order("created_at",{ascending:false}).limit(50);if(error)throw error;return data||[]}});
 const {data:savedPosts=[],isLoading:savedLoading}=useQuery({queryKey:["circle-saved-posts",user?.id,bookmarks.ids.join(",")],enabled:mode==="saved"&&bookmarks.ids.length>0,queryFn:async()=>{const {data,error}=await supabase.from("community_group_posts").select("*").in("id",bookmarks.ids);if(error)throw error;return (data||[]).sort((a,b)=>bookmarks.ids.indexOf(a.id)-bookmarks.ids.indexOf(b.id))}});
 const displayPosts=mode==="saved"?savedPosts:feedPosts;
 const posterIds=[...new Set(displayPosts.map(p=>p.user_id))];
 const {data:profiles={}}=useQuery({queryKey:["circle-directory-profiles",posterIds.join(",")],enabled:posterIds.length>0,queryFn:async()=>{const {data}=await supabase.from("profiles").select("id,avatar_url,display_name,username,is_verified").in("id",posterIds);return Object.fromEntries((data||[]).map(p=>[p.id,p]))}});
 const {data:invitations=[]}=useQuery({queryKey:["circle-invitations",user?.id],enabled:!!user?.id,queryFn:async()=>{
   const {data:invites,error}=await supabase.from("circle_invitations" as any).select("*").eq("invited_user_id",user!.id).eq("status","pending").order("created_at",{ascending:false});if(error)throw error;
   if(!invites?.length)return [];
   const ids=[...new Set(invites.map((i:any)=>i.circle_id))] as string[], inviterIds=[...new Set(invites.map((i:any)=>i.invited_by))] as string[];
   const [{data:circles},{data:people}]=await Promise.all([supabase.from("community_groups").select("id,name,logo_url").in("id",ids),supabase.from("profiles").select("id,username,display_name").in("id",inviterIds)]);
   return invites.map((inv:any)=>({...inv,circle:circles?.find(c=>c.id===inv.circle_id),inviter:people?.find(p=>p.id===inv.invited_by)}));
 }});
 const filtered=useMemo(()=>allCircles.filter(c=>(category==="All"||c.category===category)&&(mode!=="mine"||c.is_member)&&(privacy==="all"||c.privacy===privacy)&&(!search.trim()||[c.name,c.description,c.category].some(v=>v?.toLowerCase().includes(search.trim().toLowerCase())))).sort((a,b)=>{
  if(sort==="popular")return b.members_count-a.members_count;if(sort==="newest")return Date.parse(b.created_at||"")-Date.parse(a.created_at||"");if(sort==="name")return a.name.localeCompare(b.name);return b.recent_posts-a.recent_posts||b.members_count-a.members_count;
 }),[allCircles,category,mode,privacy,search,sort]);
 const visiblePosts=displayPosts.filter(p=>!search.trim()||[p.caption,allCircles.find(c=>c.id===p.group_id)?.name,profiles[p.user_id]?.display_name,profiles[p.user_id]?.username].some(v=>v?.toLowerCase().includes(search.trim().toLowerCase())));
 const activeCircle=allCircles.find(c=>c.id===circleId);
 const join=async(c:any)=>{
  if(!user?.id||busy||c.is_member||c.privacy==="private")return;
  setBusy(c.id);try{const {error}=await supabase.from("community_group_members").insert({group_id:c.id,user_id:user.id,role:"member"});if(error)throw error;await queryClient.invalidateQueries({queryKey:["circles"]});toast({title:"Joined circle!"})}catch(e){toast({title:"Couldn't join circle",description:(e as Error).message,variant:"destructive"})}finally{setBusy(null)}
 };
 const respond=async(inv:any,accept:boolean)=>{
  if(!user?.id||busy)return;setBusy(inv.id);
  try{
   if(accept&&!myCircles.some(c=>c.id===inv.circle_id)){const {error}=await supabase.from("community_group_members").insert({group_id:inv.circle_id,user_id:user.id,role:"member"});if(error&&error.code!=="23505")throw error}
   const {error}=await supabase.from("circle_invitations" as any).update({status:accept?"accepted":"declined",responded_at:new Date().toISOString()}).eq("id",inv.id);if(error)throw error;
   await Promise.all([queryClient.invalidateQueries({queryKey:["circle-invitations"]}),queryClient.invalidateQueries({queryKey:["circles"]})]);toast({title:accept?"Joined circle!":"Invitation declined"})
  }catch(e){toast({title:"Couldn't respond to invitation",description:(e as Error).message,variant:"destructive"})}finally{setBusy(null)}
 };
 const removePost=async(id:string)=>{const {error}=await supabase.from("community_group_posts").delete().eq("id",id);if(error){toast({title:"Couldn't remove post",description:error.message,variant:"destructive"});return}queryClient.invalidateQueries({queryKey:["circle-feed-posts"]});queryClient.invalidateQueries({queryKey:["circle-saved-posts"]});toast({title:"Post removed"})};
 const changeMode=(m:Mode)=>{setMode(m);setSearch("");setCategory("All");setPrivacy("all")};
 const empty=(Icon:any,title:string,desc:string,action?:()=>void,label?:string)=><div className="pc-empty"><Icon/><h3>{title}</h3><p>{desc}</p>{action&&<button className="pc-secondary" onClick={action}>{label}</button>}</div>;
 if(circleId&&activeCircle)return <InsideCirclePage key={activeCircle.id} circle={activeCircle} userId={user?.id} onBack={closeCircle} initialPostId={initialPostId||undefined}/>;
 return <MainLayout><Seo title="Circles on Prangon" description="Find communities, share ideas and connect with your circles." path="/circles"/>
  <div className="prangon-circles">
   {circleId?<>{isLoading?empty(CircleDot,"Loading circle…","Getting the circle information."):empty(Users,"Circle unavailable","It may be private, deleted or not available to your account.",closeCircle,"Back to circles")}</>:<>
   <header className="pc-directory-header"><div><p className="pc-kicker">COMMUNITIES FOR EVERY INTEREST</p><h1>Circles<span>.</span></h1><p>Your people. Your conversations. Your space.</p></div><button className="pc-primary" onClick={()=>setShowCreate(true)} aria-label="Create a circle"><Plus/><span>Create</span></button></header>
   <div className="pc-overview"><button onClick={()=>changeMode("mine")}><Users/><span><strong>{myCircles.length}</strong><small>Your circles</small></span></button><button onClick={()=>changeMode("updates")}><TrendingUp/><span><strong>{myCircles.reduce((n,c)=>n+c.recent_posts,0)}</strong><small>Posts today</small></span></button><button onClick={()=>changeMode("saved")}><Bookmark/><span><strong>{bookmarks.available?bookmarks.ids.length:"—"}</strong><small>Saved posts</small></span></button></div>
   <nav className="pc-tabs" aria-label="Circle sections">{TABS.map(({id,label,Icon})=><button key={id} aria-pressed={mode===id} onClick={()=>changeMode(id)}><Icon/><span>{label}</span></button>)}</nav>
   <div className="pc-search"><Search/><input data-glass="off" value={search} onChange={e=>setSearch(e.target.value)} placeholder={mode==="mine"||mode==="discover"?"Search circles by name or interest":"Search posts or people"} aria-label={mode==="mine"||mode==="discover"?"Search circles":"Search circle posts"}/>{search&&<button aria-label="Clear search" onClick={()=>setSearch("")}><X/></button>}</div>
   {(mode==="discover"||mode==="mine")&&<><div className="pc-category-row" aria-label="Circle categories">{CATEGORIES.map(c=><button key={c} aria-pressed={category===c} onClick={()=>setCategory(c)}>{c}</button>)}</div>
   <div className="pc-filter-row"><span><SlidersHorizontal/> Filter</span><label><span className="sr-only">Circle privacy</span><select aria-label="Circle privacy" value={privacy} onChange={e=>setPrivacy(e.target.value)}><option value="all">All circles</option><option value="public">Public</option><option value="private">Private</option></select></label><label><span className="sr-only">Sort circles</span><select aria-label="Sort circles" value={sort} onChange={e=>setSort(e.target.value as Sort)}><option value="active">Most active</option><option value="popular">Most members</option><option value="newest">Newest</option><option value="name">A–Z</option></select></label></div></>}
   {invitations.length>0&&<section className="pc-invitations"><h2><Mail/> Invitations <span>{invitations.length}</span></h2>{invitations.map((inv:any)=><article key={inv.id}><Avatar><AvatarImage src={inv.circle?.logo_url}/><AvatarFallback>{inv.circle?.name?.[0]||"C"}</AvatarFallback></Avatar><div><strong>{inv.circle?.name||"Private circle"}</strong><p>Invited by {inv.inviter?.display_name||inv.inviter?.username||"a member"}</p></div><button className="pc-primary" disabled={!!busy} aria-label="Accept invitation" onClick={()=>void respond(inv,true)}><Check/> Accept</button><button className="pc-icon" disabled={!!busy} aria-label="Decline invitation" onClick={()=>void respond(inv,false)}><X/></button></article>)}</section>}
   {isError?empty(CircleDot,"Couldn't load circles","Check your connection and try again.",()=>void refetch(),"Retry"):isLoading?empty(CircleDot,"Loading circles…","Finding your communities."):mode==="discover"||mode==="mine"?<>
   {mode==="discover"&&!search.trim()&&category==="All"&&privacy==="all"&&myCircles.length>0&&<section className="pc-your-row"><div className="pc-section-head"><div><h2>Your spaces</h2><p>Pick up where you left off.</p></div><button onClick={()=>changeMode("mine")}>View all <ArrowUpRight/></button></div><div className="pc-your-track">{myCircles.map(c=><CirclePreviewItem key={c.id} circle={c} onOpen={openCircle} variant="compact"/>)}</div></section>}
   <div className="pc-section-head"><div><h2>{mode==="mine"?"Your circles":search.trim()?"Search results":"Explore circles"}</h2><p>{filtered.length} {filtered.length===1?"community":"communities"} available</p></div></div>
   {filtered.length?<div className="pc-directory-grid">{filtered.map(c=><CircleCard key={c.id} circle={c} userId={user?.id} onOpen={openCircle} onJoin={join} busy={busy===c.id}/>)}</div>:empty(Compass,"No circles found",mode==="mine"?"Join a circle to see it here.":"Try another search or category.",()=>{setSearch("");setCategory("All");setPrivacy("all");if(mode==="mine")changeMode("discover")},mode==="mine"?"Discover circles":"Clear filters")}
   </>:<section className="pc-feed"><div className="pc-section-head"><div><h2>{mode==="saved"?"Saved posts":"From your circles"}</h2><p>{mode==="saved"?"Your private collection, synced to your account.":"Latest conversations from your communities."}</p></div></div>
    {mode==="saved"&&bookmarks.error?empty(Bookmark,"Saved posts unavailable","Try again later."):mode==="saved"&&(savedLoading||bookmarks.loading)||mode==="updates"&&feedLoading?empty(Clock,"Loading posts…","Getting your circle posts."):visiblePosts.length===0?empty(mode==="saved"?Bookmark:MessageCircle,mode==="saved"?"No saved posts":"No circle updates","Discover circles or open an existing circle to find conversations.",()=>changeMode("discover"),"Explore circles"):visiblePosts.map((post,i)=>{const circle=allCircles.find(c=>c.id===post.group_id);return circle?<div key={post.id}>{i===0&&mode==="updates"&&<SmartFeedAd placement="circles" className="mb-3"/>}<CircleFeedPost post={post} circle={circle} userId={user?.id} isAdmin={circle.created_by===user?.id} onDelete={removePost} posterProfile={profiles[post.user_id]} onOpenCircle={openCircle}/></div>:null})}
   </section>}
   </>}
   <CreateCircleDialog open={showCreate} onOpenChange={setShowCreate} userId={user?.id}/>
  </div></MainLayout>;
}
