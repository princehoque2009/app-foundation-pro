import { useState, useMemo, useEffect } from "react";
import { useQuery,useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { supabase } from "@/integrations/supabase/client";
import { Avatar,AvatarFallback,AvatarImage } from "@/components/ui/avatar";
import { Dialog,DialogContent,DialogTitle,DialogDescription } from "@/components/ui/dialog";
import { toast } from "@/hooks/use-toast";
import { ArrowLeft, Lock, Globe, Users, Search, Pin, MessageCircle, Bookmark, UserPlus, Images, Info, X, ArrowUpRight, Settings, Video } from "lucide-react";
import { CircleOptionsMenu } from "./CircleOptionsMenu";
import {useCircleMedia,cleanupPrivateCircleAttachment} from "./circleMedia";
import { CircleFeedPost } from "./CircleFeedPost";
import { CircleComposer } from "./CircleComposer";
import { CircleAdminDialog } from "./CircleAdminDialog";
import { InviteMembersDialog } from "./InviteMembersDialog";
import { ImageViewer } from "@/components/ui/ImageViewer";
import { SmartFeedAd } from "@/components/ads/SmartFeedAd";
import { useCircleBookmarks } from "@/hooks/useCircleBookmarks";
import { formatDistanceToNow } from "date-fns";
import { circleTone } from "./CircleCard";
import "./CirclesUI.css";
interface Props{circle:any;userId?:string;onBack:()=>void;initialPostId?:string}
function GalleryTile({post,circle,userId,onOpen}:{post:any;circle:any;userId?:string;onOpen:()=>void}){
 const {url}=useCircleMedia(post,circle,userId);
 return <button aria-label={post.media_type==="video"?"Play video":"View photo"} disabled={!url} onClick={onOpen}>{!url?<span>Attachment unavailable</span>:post.media_type==="video"?<><video src={url} muted preload="metadata"/><span><Video/></span></>:<img src={url} alt="" loading="lazy"/>}</button>;
}
const TABS=[{id:"posts",label:"Posts",Icon:MessageCircle},{id:"media",label:"Media",Icon:Images},{id:"members",label:"Members",Icon:Users},{id:"about",label:"About",Icon:Info}] as const;
export const InsideCirclePage=({circle:initialCircle,userId,onBack,initialPostId}:Props)=>{
 const queryClient=useQueryClient(),navigate=useNavigate(),bookmarks=useCircleBookmarks(userId);
 const [tab,setTab]=useState("posts"),[postSearch,setPostSearch]=useState(""),[showPostSearch,setShowPostSearch]=useState(false),[postFilter,setPostFilter]=useState("all"),[sort,setSort]=useState("newest"),[memberSearch,setMemberSearch]=useState(""),[roleFilter,setRoleFilter]=useState("all"),[mediaFilter,setMediaFilter]=useState("all"),[showAdmin,setShowAdmin]=useState(false),[showInvite,setShowInvite]=useState(false),[image,setImage]=useState<string|null>(null),[video,setVideo]=useState<string|null>(null),[joining,setJoining]=useState(false),[bannerFailed,setBannerFailed]=useState(false),[selectedMedia,setSelectedMedia]=useState<any|null>(null);
 const {data:live}=useQuery({queryKey:["circle-detail",initialCircle.id,userId],initialData:initialCircle,queryFn:async()=>{const {data,error}=await supabase.from("community_groups").select("*").eq("id",initialCircle.id).single();if(error)throw error;return data||initialCircle}});
 const circle=live||initialCircle,isAdmin=circle.created_by===userId;
 const {url:selectedMediaUrl}=useCircleMedia(selectedMedia,circle,userId);
 useEffect(()=>setBannerFailed(false),[circle.banner_url]);
 const {data:members=[],isLoading:membersLoading}=useQuery({queryKey:["circle-members",circle.id,userId],queryFn:async()=>{
  const {data:rows,error}=await supabase.from("community_group_members").select("*").eq("group_id",circle.id);if(error)throw error;if(!rows?.length)return [];
  const {data:profiles}=await supabase.from("profiles").select("id,avatar_url,display_name,username,is_verified").in("id",rows.map(r=>r.user_id));return rows.map(m=>({...m,profiles:profiles?.find(p=>p.id===m.user_id)}));
 }});
 const isMember=isAdmin||members.some(m=>m.user_id===userId)||(membersLoading&&initialCircle.is_member),memberCount=Math.max(members.length,circle.members_count||0);
 const {data:posts=[],isLoading:loading,isError:postsError}=useQuery({queryKey:["circle-posts",circle.id,userId],queryFn:async()=>{const {data,error}=await supabase.from("community_group_posts").select("*").eq("group_id",circle.id).order("created_at",{ascending:false});if(error)throw error;return data||[]}});
 const authorIds=[...new Set(posts.map(p=>p.user_id))];
 const {data:authors={}}=useQuery({queryKey:["circle-poster-profiles",circle.id,userId,authorIds.join(",")],enabled:authorIds.length>0,queryFn:async()=>{const {data}=await supabase.from("profiles").select("id,avatar_url,display_name,username,is_verified").in("id",authorIds);return Object.fromEntries((data||[]).map(p=>[p.id,p]))}});
 const filteredPosts=useMemo(()=>posts.filter(p=>(postFilter==="all"||postFilter==="pinned"&&p.is_pinned||postFilter==="saved"&&bookmarks.ids.includes(p.id))&&(!postSearch.trim()||[p.caption,authors[p.user_id]?.display_name,authors[p.user_id]?.username].some(x=>x?.toLowerCase().includes(postSearch.trim().toLowerCase())))).sort((a,b)=>{
  if(postFilter==="all"&&!!a.is_pinned!==!!b.is_pinned)return Number(!!b.is_pinned)-Number(!!a.is_pinned);
  if(sort==="liked")return (b.likes_count||0)-(a.likes_count||0);if(sort==="discussed")return (b.comments_count||0)-(a.comments_count||0);if(sort==="trending")return ((b.likes_count||0)+2*(b.comments_count||0))-((a.likes_count||0)+2*(a.comments_count||0));return Date.parse(b.created_at||"")-Date.parse(a.created_at||"")
 }),[posts,postSearch,postFilter,sort,bookmarks.ids,authors]);
 const filteredMembers=members.filter(m=>(roleFilter==="all"||roleFilter===(m.user_id===circle.created_by?"admin":m.role))&&(!memberSearch.trim()||[m.profiles?.display_name,m.profiles?.username].some(v=>v?.toLowerCase().includes(memberSearch.trim().toLowerCase())))).sort((a,b)=>Number(b.user_id===circle.created_by)-Number(a.user_id===circle.created_by));
 const media=posts.filter(p=>p.media_url&&(mediaFilter==="all"||mediaFilter===p.media_type));
 const pinned=posts.filter(p=>p.is_pinned).length;
 useEffect(()=>{if(initialPostId&&posts.length){const id=setTimeout(()=>document.getElementById(`circle-post-${initialPostId}`)?.scrollIntoView({block:"center",behavior:"smooth"}),150);return()=>clearTimeout(id)}},[initialPostId,posts.length]);
 const invalidate=()=>{queryClient.invalidateQueries({queryKey:["circle-posts",circle.id]});queryClient.invalidateQueries({queryKey:["circle-feed-posts"]});queryClient.invalidateQueries({queryKey:["circle-saved-posts"]});queryClient.invalidateQueries({queryKey:["circles"]})};
 const remove=async(id:string)=>{const target=posts.find(p=>p.id===id);const {data,error}=await supabase.from("community_group_posts").delete().eq("id",id).eq("group_id",circle.id).select("id").maybeSingle();if(error||!data){toast({title:"Couldn't remove post",description:error?.message,variant:"destructive"});return}invalidate();try{await cleanupPrivateCircleAttachment(target,userId);toast({title:"Post removed"})}catch{toast({title:"Post removed; attachment cleanup not confirmed",variant:"destructive"})}};
 const pin=async(id:string,value:boolean)=>{if(!isAdmin)return;const {error}=await (supabase.rpc as any)("set_circle_post_pin",{p_post_id:id,p_pinned:value});if(error){toast({title:"Couldn't update pinned post",description:error.message,variant:"destructive"});return}invalidate();toast({title:value?"Post pinned":"Post unpinned"})};
 const join=async()=>{if(joining||!userId||circle.privacy==="private")return;setJoining(true);try{const {error}=await supabase.from("community_group_members").insert({group_id:circle.id,user_id:userId,role:"member"});if(error)throw error;await queryClient.invalidateQueries({queryKey:["circle-members",circle.id]});queryClient.invalidateQueries({queryKey:["circles"]});toast({title:"Joined circle!"})}catch(e){toast({title:"Couldn't join circle",description:(e as Error).message,variant:"destructive"})}finally{setJoining(false)}};
 const empty=(_Icon:any,title:string,desc:string)=><div className="pc-empty"><h3>{title}</h3><p>{desc}</p></div>;
 const searchField=(value:string,set:(s:string)=>void,label:string)=><div className="pc-search"><Search/><input data-glass="off" value={value} onChange={e=>set(e.target.value)} placeholder={label} aria-label={label}/>{value&&<button aria-label="Clear search" onClick={()=>set("")}><X/></button>}</div>;
 return <div className="prangon-circles pc-inside">
  <div className="pc-inside-top"><button className="pc-back" onClick={onBack}><ArrowLeft/> Circles</button><CircleOptionsMenu circle={circle} userId={userId} isAdmin={isAdmin} isMember={!!isMember} onOpenAdmin={()=>setShowAdmin(true)} onBack={onBack}/></div>
  <section className="pc-hero">
   {circle.privacy==="public"&&circle.banner_url&&!bannerFailed&&<div className="pc-hero-banner"><button aria-label="View circle banner" onClick={()=>setImage(circle.banner_url)}><img src={circle.banner_url} alt="" onError={()=>setBannerFailed(true)}/></button></div>}
   <div className="pc-hero-body">
    <div className="pc-hero-main"><button className="pc-logo-button" disabled={circle.privacy!=="public"||!circle.logo_url} onClick={()=>setImage(circle.logo_url)} aria-label="View circle logo"><Avatar className="pc-hero-logo" data-tone={circleTone(circle.category)}><AvatarImage src={circle.privacy==="public"?circle.logo_url:undefined}/><AvatarFallback>{circle.name?.charAt(0)||"C"}</AvatarFallback></Avatar></button>
      <div className="pc-hero-heading"><h1>{circle.name}</h1><div className="pc-hero-meta">{circle.privacy==="private"?<Lock/>:<Globe/>}<span>{circle.privacy==="private"?"Private":"Public"} · {circle.category||"General"}</span></div></div></div>
    {circle.description&&<p className="pc-hero-description">{circle.description}</p>}
    <div className="pc-hero-actions">{isAdmin&&<><button className="pc-secondary" onClick={()=>setShowAdmin(true)}><Settings/> Manage</button><button className="pc-primary" onClick={()=>setShowInvite(true)}><UserPlus/> Invite</button></>}{!isMember&&!membersLoading&&circle.privacy==="public"&&<button className="pc-primary" disabled={joining} onClick={()=>void join()}><UserPlus/> Join circle</button>}{!isMember&&circle.privacy==="private"&&<span className="pc-private-note"><Lock/> Invitation required</span>}</div>
    <div className="pc-hero-stats"><button onClick={()=>setTab("members")}><strong>{memberCount}</strong> Members</button><button onClick={()=>{setTab("posts");setPostFilter("all")}}><strong>{posts.length}</strong> Posts</button><button onClick={()=>{setTab("posts");setPostFilter("pinned")}}><strong>{pinned}</strong> Pinned</button></div>
   </div>
  </section>
  <nav className="pc-tabs" aria-label="Inside circle sections">{TABS.map(({id,label})=><button key={id} aria-pressed={tab===id} onClick={()=>setTab(id)}><span>{label}</span></button>)}</nav>
  <main className="pc-inside-content">
   {tab==="posts"&&<>
    {isMember&&userId&&<CircleComposer circleId={circle.id} circleName={circle.name} privacy={circle.privacy} userId={userId} onPostCreated={invalidate}/>}
    <section className="pc-post-tools"><div className="pc-post-filter"><div className="pc-category-row" aria-label="Post type">{[{id:"all",label:"All posts"},{id:"pinned",label:"Pinned"},{id:"saved",label:"Saved"}].map(f=><button key={f.id} aria-pressed={postFilter===f.id} onClick={()=>setPostFilter(f.id)}>{f.label}{f.id==="pinned"?` (${pinned})`:""}</button>)}</div><select aria-label="Sort posts" value={sort} onChange={e=>setSort(e.target.value)}><option value="newest">Newest</option><option value="trending">Trending</option><option value="liked">Most liked</option><option value="discussed">Most discussed</option></select><button className="pc-filter-toggle" aria-label="Search posts" aria-expanded={showPostSearch} onClick={()=>{setShowPostSearch(!showPostSearch);if(showPostSearch)setPostSearch("")}}>{showPostSearch?<X/>:<Search/>}</button></div>{showPostSearch&&searchField(postSearch,setPostSearch,"Search circle posts")}</section>
    {postsError?empty(MessageCircle,"Couldn't load posts","Try refreshing the circle."):loading?empty(MessageCircle,"Loading posts…",""):postFilter==="saved"&&bookmarks.error?empty(Bookmark,"Saved posts unavailable","Try again later."):filteredPosts.length===0?empty(postFilter==="pinned"?Pin:postFilter==="saved"?Bookmark:MessageCircle,"No matching posts",postFilter==="saved"?"Save a post from its menu to find it here.":"Try another filter or share a new post."):filteredPosts.map((p,i)=><article id={`circle-post-${p.id}`} className="pc-post-anchor" key={p.id}>{p.is_pinned&&<span className="pc-pinned"><Pin/> Pinned</span>}<CircleFeedPost post={p} circle={circle} userId={userId} isAdmin={isAdmin} onDelete={remove} posterProfile={authors[p.user_id]} onPin={isAdmin?()=>void pin(p.id,!p.is_pinned):undefined}/>{(i+1)%6===0&&i<filteredPosts.length-1&&<SmartFeedAd placement="circles" className="my-3"/>}</article>)}
   </>}
   {tab==="media"&&<><div className="pc-section-head"><div><h2>Media gallery</h2><p>{media.length} items</p></div><div className="pc-category-row">{[{id:"all",label:"All"},{id:"image",label:"Photos"},{id:"video",label:"Videos"}].map(f=><button key={f.id} aria-pressed={mediaFilter===f.id} onClick={()=>setMediaFilter(f.id)}>{f.label}</button>)}</div></div>{media.length?<div className="pc-media-grid">{media.map(p=><GalleryTile key={p.id} post={p} circle={circle} userId={userId} onOpen={()=>setSelectedMedia(p)}/>)}</div>:empty(Images,"No media yet","Photos and videos from circle posts appear here.")}</>}
   {tab==="members"&&<><div className="pc-section-head"><div><h2>Member directory</h2><p>{memberCount} members</p></div>{isAdmin&&<button className="pc-secondary" onClick={()=>setShowAdmin(true)}><Settings/> Manage</button>}</div>{searchField(memberSearch,setMemberSearch,"Search members")}<div className="pc-category-row" aria-label="Member roles">{[{id:"all",label:"All roles"},{id:"admin",label:"Owners"},{id:"moderator",label:"Moderators"},{id:"member",label:"Members"}].map(f=><button key={f.id} aria-pressed={roleFilter===f.id} onClick={()=>setRoleFilter(f.id)}>{f.label}</button>)}</div><div className="pc-member-list">{filteredMembers.map(m=><button key={m.id} onClick={()=>navigate(`/profile/${m.user_id}`)}><Avatar><AvatarImage src={m.profiles?.avatar_url||""}/><AvatarFallback>{(m.profiles?.display_name||m.profiles?.username||"M")[0]}</AvatarFallback></Avatar><span><strong>{m.profiles?.display_name||m.profiles?.username||"Member"}</strong><small>@{m.profiles?.username||"member"}{m.joined_at?` · joined ${formatDistanceToNow(new Date(m.joined_at),{addSuffix:true})}`:""}</small></span><span className="pc-role">{m.user_id===circle.created_by?"Owner":m.role||"Member"}</span><ArrowUpRight/></button>)}</div>{!filteredMembers.length&&empty(Users,"No members found","Try another search or role filter.")}</>}
   {tab==="about"&&<section className="pc-about"><h2>About {circle.name}</h2><p>{circle.description||"No description has been added."}</p><dl><div><dt>Category</dt><dd>{circle.category||"General"}</dd></div><div><dt>Privacy setting</dt><dd>{circle.privacy}</dd></div><div><dt>Created</dt><dd>{circle.created_at?new Date(circle.created_at).toLocaleDateString():"Unknown"}</dd></div><div><dt>Members</dt><dd>{memberCount}</dd></div><div><dt>Posts</dt><dd>{posts.length}</dd></div></dl></section>}
  </main>
  {isAdmin&&<CircleAdminDialog circle={circle} open={showAdmin} onOpenChange={setShowAdmin}/>}
  {isAdmin&&userId&&<InviteMembersDialog open={showInvite} onOpenChange={setShowInvite} circleId={circle.id} circleName={circle.name} privacy={circle.privacy} userId={userId} existingMemberIds={members.map(m=>m.user_id)}/>}
  <ImageViewer src={image||(selectedMedia?.media_type!=="video"?selectedMediaUrl:"")||""} open={!!image||!!(selectedMediaUrl&&selectedMedia?.media_type!=="video")} onOpenChange={v=>{if(!v){setImage(null);setSelectedMedia(null)}}}/><Dialog open={!!video||!!(selectedMediaUrl&&selectedMedia?.media_type==="video")} onOpenChange={v=>{if(!v){setVideo(null);setSelectedMedia(null)}}}><DialogContent className="pc-video-dialog"><DialogTitle className="sr-only">Circle video</DialogTitle><DialogDescription className="sr-only">Play video from a circle post.</DialogDescription>{(video||(selectedMedia?.media_type==="video"&&selectedMediaUrl))&&<video src={video||selectedMediaUrl!} controls autoPlay playsInline/>}</DialogContent></Dialog>
 </div>;
};
