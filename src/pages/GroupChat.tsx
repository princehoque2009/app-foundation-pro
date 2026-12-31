import { useEffect, useRef, useState } from "react";
import { useNavigate, useParams, useSearchParams } from "react-router-dom";
import { useInfiniteQuery, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowLeft, Info, Send, Reply, Smile, X, Users } from "lucide-react";
import { MainLayout } from "@/components/layout/MainLayout";
import { useAuth } from "@/contexts/AuthContext";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Textarea } from "@/components/ui/textarea";
import { supabase } from "@/integrations/supabase/client";
import { useChatMediaUrls } from "@/lib/chatMedia";
import { cn } from "@/lib/utils";
import { groupInfo, groupError, readGroupPage, readGroupMessage, groupReactions, groupAttachment, sendGroupText, toggleGroupReaction, UUID, PAGE_SIZE, type GroupMessage } from "@/lib/groupChat";

const EMOJIS = ["❤️","😂","😮","😢","👍","🔥"];
function Chat({id,viewer}:{id:string;viewer:string}) {
  const navigate=useNavigate(), qc=useQueryClient(), [params]=useSearchParams();
  const messageId=params.get("message"), exactMessage=messageId&&UUID.test(messageId)?messageId:null;
  const wantsReply=params.get("reply")==="1";
  const composer=useRef<HTMLTextAreaElement>(null);
  const [dismissed,setDismissed]=useState<string|null>(null);
  const lastTarget=useRef<string|null>(null);
  const [draft,setDraft]=useState(""), [reply,setReply]=useState<GroupMessage|null>(null), [sending,setSending]=useState(false), [actionError,setActionError]=useState(""), [infoOpen,setInfoOpen]=useState(false), [reacting,setReacting]=useState<string|null>(null), [busy,setBusy]=useState(false);
  const request=useRef<{id:string;draft:string;reply:string|null}|null>(null), scroll=useRef<HTMLDivElement>(null), lastId=useRef<string|null>(null);
  const info=useQuery({queryKey:["group-info",viewer,id],queryFn:()=>groupInfo(id,viewer),retry:false,refetchInterval:10000});
  const allowed=!!info.data&&!info.isError;
  const historyKey=["group-history",viewer,id];
  const history=useInfiniteQuery({queryKey:historyKey,enabled:allowed,initialPageParam:undefined as {created_at:string;id:string}|undefined,queryFn:({pageParam})=>readGroupPage(id,pageParam),getNextPageParam:(page)=>page.length===PAGE_SIZE?{id:page[page.length-1].id,created_at:page[page.length-1].created_at}:undefined,retry:false,refetchInterval:10000});
  const rows=allowed&&!history.isError?Array.from(new Map((history.data?.pages.flat()||[]).map(m=>[m.id,m])).values()).reverse():[];
  const ready=allowed&&!history.isError&&history.isSuccess;
  const linked=useQuery({queryKey:["group-linked-message",viewer,id,exactMessage],enabled:ready&&!!exactMessage,
    queryFn:()=>readGroupMessage(id,exactMessage!),retry:false,refetchInterval:10000});
  const linkedMessage=ready&&!linked.isError?linked.data:null;
  const loadedLink=linkedMessage&&rows.some(m=>m.id===linkedMessage.id);
  useEffect(()=>{
    if(!linkedMessage||linkedMessage.id===lastTarget.current)return;
    lastTarget.current=linkedMessage.id;
    if(wantsReply){setReply(linkedMessage);requestAnimationFrame(()=>composer.current?.focus());}
    if(loadedLink)requestAnimationFrame(()=>document.getElementById("group-msg-"+linkedMessage.id)?.scrollIntoView({block:"center"}));
  },[linkedMessage?.id,loadedLink,wantsReply]);
  useEffect(()=>{if(!ready){setReply(null);setDismissed(null);}else if(exactMessage&&linked.isSuccess&&!linkedMessage)setReply(r=>r?.id===exactMessage?null:r);},[ready,exactMessage,linked.isSuccess,linkedMessage?.id]);
  const ids=rows.map(m=>m.id);
  const reactions=useQuery({queryKey:["group-reactions",viewer,id,ids],enabled:ready&&ids.length>0,queryFn:()=>groupReactions(ids),retry:false,refetchInterval:10000});
  const resolve=useChatMediaUrls(ready?rows.map(groupAttachment):[],ready?viewer:undefined);
  const newest=rows[rows.length-1]?.id;
  useEffect(()=>{const el=scroll.current;if(el&&newest&&newest!==lastId.current){if(!lastId.current||el.scrollHeight-el.clientHeight-el.scrollTop<200)el.scrollTop=el.scrollHeight;lastId.current=newest;}},[newest]);
  const name=(sender:string)=>{const p=info.data?.members.find((m:any)=>m.user_id===sender)?.profile;return sender===viewer?"You":p?.display_name||p?.username||"Member";};
  const loadOlder=async()=>{const el=scroll.current, before=el?.scrollHeight||0;await history.fetchNextPage();requestAnimationFrame(()=>{if(el)el.scrollTop+=el.scrollHeight-before;});};
  const send=async()=>{if(!ready||sending||!draft.trim())return;setSending(true);setActionError("");
    const payload=draft.trim(), replyId=reply?.id||null;
    if(request.current?.draft!==payload||request.current?.reply!==replyId)request.current={id:crypto.randomUUID(),draft:payload,reply:replyId};
    try{await sendGroupText(id,viewer,request.current.id,payload,replyId||undefined);request.current=null;setDraft("");setReply(null);await qc.invalidateQueries({queryKey:historyKey});requestAnimationFrame(()=>{if(scroll.current)scroll.current.scrollTop=scroll.current.scrollHeight;});}catch(error){setActionError(groupError(error));}finally{setSending(false);}
  };
  const react=async(message:string,emoji:string)=>{if(!ready||busy)return;setBusy(true);setActionError("");try{await toggleGroupReaction(message,emoji);await qc.invalidateQueries({queryKey:["group-reactions",viewer,id]});setReacting(null);}catch(error){setActionError(groupError(error));}finally{setBusy(false);}};
  const leave=async()=>{if(!window.confirm("Leave this group?"))return;setBusy(true);try{const {error}=await supabase.from("chat_group_members").delete().eq("group_id",id).eq("user_id",viewer);if(error)throw error;qc.removeQueries({queryKey:historyKey});qc.removeQueries({queryKey:["group-info",viewer,id]});qc.removeQueries({queryKey:["group-reactions",viewer,id]});await qc.invalidateQueries({queryKey:["user-groups",viewer]});navigate("/groups",{replace:true});}catch(e){setActionError(groupError(e));setInfoOpen(false);}finally{setBusy(false);}};
  const group=allowed?info.data.group:null;
  return <MainLayout showHeader={false} showBottomNav={false}>
    <section className="mx-auto max-w-4xl h-[100dvh] flex flex-col bg-background">
      <header className="flex items-center gap-3 px-3 py-2 border-b bg-card min-h-16 shrink-0">
        <Button variant="ghost" size="icon" aria-label="Back to groups" onClick={()=>navigate("/groups")}><ArrowLeft/></Button>
        <Avatar className="h-11 w-11 rounded-xl"><AvatarImage src={group?.avatar_url||""}/><AvatarFallback className="rounded-xl bg-primary/10 text-primary">{group?.name?.[0]||<Users/>}</AvatarFallback></Avatar>
        <div className="flex-1 min-w-0"><h1 className="font-semibold truncate">{group?.name||"Group chat"}</h1>{allowed&&<p className="text-xs text-muted-foreground">{info.data.members.length} members</p>}</div>
        <Button variant="ghost" size="icon" aria-label="Group information" disabled={!allowed} onClick={()=>setInfoOpen(true)}><Info/></Button>
      </header>
      <Sheet open={allowed&&infoOpen} onOpenChange={setInfoOpen}><SheetContent className="w-full sm:max-w-sm overflow-y-auto"><SheetHeader><SheetTitle>{group?.name||"Group information"}</SheetTitle></SheetHeader><div className="space-y-4 mt-5"><p className="text-sm text-muted-foreground whitespace-pre-wrap break-words">{group?.description}</p><h2 className="font-medium">Members</h2>{allowed&&info.data.members.map((m:any)=><div className="flex items-center gap-3" key={m.user_id}><Avatar className="h-10 w-10"><AvatarImage src={m.profile?.avatar_url||""}/><AvatarFallback>{name(m.user_id)[0]}</AvatarFallback></Avatar><div className="flex-1 min-w-0 truncate">{name(m.user_id)}</div><span className="text-xs text-muted-foreground">{m.role==="admin"?"Admin":""}</span></div>)}<Button variant="outline" className="w-full text-destructive" disabled={busy} onClick={leave}>Leave group</Button></div></SheetContent></Sheet>
      <div ref={scroll} className="flex-1 min-h-0 overflow-y-auto px-4 py-5 space-y-3" aria-label="Group messages">
        {info.isPending||allowed&&history.isPending?<p className="text-center text-sm text-muted-foreground">Loading messages…</p>:!ready?<div role="alert" className="text-center space-y-3 py-8"><p>{groupError(info.error||history.error)}</p><Button variant="outline" onClick={()=>{void info.refetch();if(allowed)void history.refetch();}}>Retry</Button></div>:<>
          {history.hasNextPage&&<div className="text-center"><Button variant="ghost" disabled={history.isFetchingNextPage} onClick={loadOlder}>{history.isFetchingNextPage?"Loading…":"Load earlier messages"}</Button></div>}
          {!rows.length&&<p className="text-center text-sm text-muted-foreground py-8">No messages yet. Start the conversation.</p>}
          {rows.map(m=>{const own=m.sender_id===viewer, quoted=rows.find(r=>r.id===m.reply_to_id), ref=groupAttachment(m), url=ref?resolve(ref):null, rs=(reactions.isError?[]:reactions.data||[]).filter(r=>r.message_id===m.id);
            return <article id={"group-msg-"+m.id} key={m.id} className={cn("flex gap-2 items-end rounded-xl", m.id===exactMessage&&"ring-2 ring-primary/70",own?"justify-end":"justify-start")}>
              {!own&&<Avatar className="h-8 w-8 shrink-0"><AvatarImage src={info.data?.members.find((v:any)=>v.user_id===m.sender_id)?.profile?.avatar_url||""}/><AvatarFallback>{name(m.sender_id)[0]}</AvatarFallback></Avatar>}
              <div className="max-w-[82%] sm:max-w-[70%] min-w-0">
                {!own&&<p className="text-xs text-muted-foreground px-1 mb-1">{name(m.sender_id)}</p>}
                <div className={cn("rounded-2xl px-3 py-2 break-words",own?"rounded-br-md bg-primary text-primary-foreground":"rounded-bl-md bg-muted")}>
                {m.reply_to_id&&<blockquote className="text-xs border-l-2 pl-2 mb-2 opacity-80 truncate">{quoted?name(quoted.sender_id)+": "+(quoted.text||"Attachment"):"Earlier message"}</blockquote>}
                {m.text&&<p className="text-sm whitespace-pre-wrap break-words">{m.text}</p>}
                {m.media_url&&!m.is_deleted&&(url?(m.media_type==="image"?<img src={url} alt="Message attachment" className="max-h-64 rounded-lg object-contain"/>:m.media_type==="video"?<video src={url} controls playsInline className="max-h-64 rounded-lg"/>:m.media_type==="audio"?<audio src={url} controls className="max-w-full"/>:<a className="underline text-sm" href={url} target="_blank" rel="noopener noreferrer">Open attachment</a>):<p className="text-xs">Attachment unavailable</p>)}
                <time className="block text-[10px] text-right opacity-75 mt-1">{new Date(m.created_at).toLocaleTimeString([],{hour:"numeric",minute:"2-digit"})}</time>
                </div>
                {!m.is_deleted&&<div className="flex flex-wrap items-center gap-1 mt-0.5">
                  {EMOJIS.filter(e=>rs.some(r=>r.reaction===e)).map(e=><button key={e} disabled={busy} aria-pressed={rs.some(r=>r.reaction===e&&r.user_id===viewer)} onClick={()=>react(m.id,e)} className="rounded-full bg-muted px-2 py-1 text-xs">{e} {rs.filter(r=>r.reaction===e).length}</button>)}
                  <Button size="icon" variant="ghost" aria-label="Reply to message" className="h-9 w-9" disabled={sending} onClick={()=>setReply(m)}><Reply className="h-4 w-4"/></Button>
                  <Button size="icon" variant="ghost" aria-label="React to message" aria-expanded={reacting===m.id} className="h-9 w-9" onClick={()=>setReacting(reacting===m.id?null:m.id)}><Smile className="h-4 w-4"/></Button>
                  {reacting===m.id&&<div className="flex flex-wrap border rounded-2xl bg-card p-1">{EMOJIS.map(e=><button className="h-10 w-10 hover:bg-muted rounded-full" disabled={busy} key={e} aria-label={`React ${e}`} onClick={()=>react(m.id,e)}>{e}</button>)}</div>}
                </div>}
              </div>
            </article>;})}
        </>}
      </div>
      <footer className="shrink-0 border-t bg-card px-3 pt-2 pb-[max(0.75rem,env(safe-area-inset-bottom))]">
        {actionError&&<p role="alert" className="text-destructive text-sm pb-2">{actionError}</p>}
        {ready&&exactMessage&&(linked.isError||linked.isSuccess&&!linkedMessage)&&<p role="status" className="text-xs text-muted-foreground py-1">The linked message is no longer available.</p>}
        {ready&&linkedMessage&&!loadedLink&&!reply&&dismissed!==linkedMessage.id&&<div className="flex items-center gap-2 rounded-xl bg-muted p-2 mb-2"><div className="flex-1 min-w-0"><p className="text-xs font-medium">Linked earlier message · {name(linkedMessage.sender_id)}</p><p className="text-xs line-clamp-3 break-words">{linkedMessage.text||"Attachment"}</p></div><Button size="sm" variant="outline" onClick={()=>{setReply(linkedMessage);composer.current?.focus();}}>Reply</Button><Button size="icon" variant="ghost" aria-label="Dismiss linked message" onClick={()=>setDismissed(linkedMessage.id)}><X className="h-4 w-4"/></Button></div>}
        {reply&&ready&&<div className="flex items-center gap-2 rounded-xl bg-muted px-3 py-1 mb-2"><div className="flex-1 min-w-0"><p className="text-xs font-medium">Replying to {name(reply.sender_id)}</p><p className="text-xs truncate">{reply.text||"Attachment"}</p></div><Button variant="ghost" size="icon" aria-label="Cancel reply" onClick={()=>setReply(null)} disabled={sending}><X className="h-4 w-4"/></Button></div>}
        <form className="flex items-end gap-2" onSubmit={e=>{e.preventDefault();void send();}}><Textarea ref={composer} aria-label="Message" placeholder={ready?"Message…":"Messaging unavailable"} value={draft} onChange={e=>setDraft(e.target.value)} maxLength={8000} disabled={!ready||sending} rows={1} className="min-h-11 max-h-28 rounded-2xl resize-none bg-muted" onKeyDown={e=>{if(e.key==="Enter"&&!e.shiftKey&&!e.nativeEvent.isComposing){e.preventDefault();void send();}}}/><Button size="icon" type="submit" disabled={!ready||sending||!draft.trim()} aria-label="Send message" className="rounded-full h-11 w-11 shrink-0"><Send className="h-5 w-5"/></Button></form>
      </footer>
    </section>
  </MainLayout>;
}
export default function GroupChat(){const {groupId}=useParams();const {user}=useAuth();return user?.id&&groupId&&UUID.test(groupId)?<Chat key={user.id+":"+groupId} id={groupId} viewer={user.id}/>:<MainLayout><div role="alert" className="p-8 text-center">Group unavailable.</div></MainLayout>;}
