import { useEffect, useRef, useState } from "react";
import * as Dialog from "@radix-ui/react-dialog";
import { X, ArrowRight, BellOff, Bell, Clock3 } from "lucide-react";
import { formatDistanceToNowStrict } from "date-fns";
import { useAuth } from "@/contexts/AuthContext";
import { NOTE_REACTIONS, useNoteReactions, useReactToNote, useToggleNoteMute, type UserNote } from "@/hooks/useNotes";
import { toast } from "sonner";
import { NoteAvatar, NoteBubble } from "./NotePresentation";
import { MusicClipPlayer } from "@/components/music/MusicPlayback";
import { useMusicCatalog, noteMusicId } from "@/lib/originalMusic";

interface NoteViewModalProps {
  open: boolean; onOpenChange: (v: boolean) => void;
  friend?: { id: string; display_name?: string; username?: string; avatar_url?: string } | null;
  note?: string; noteData?: UserNote | null; muted?: boolean; onReply: (friendId: string, message: string) => void;
}
export const NoteViewModal = ({ open, onOpenChange, friend, note, noteData, muted = false, onReply }: NoteViewModalProps) => {
  const [reply,setReply]=useState("");
  const {data:musicCatalog}=useMusicCatalog();
  const track=musicCatalog?.find(t=>t.id===noteMusicId(noteData?.music));
  const {user}=useAuth();
  const {data:reactions,isLoading:loadingReactions,isError:reactionError,refetch:retryReactions}=useNoteReactions(open?noteData?.id:undefined);
  const react=useReactToNote(),toggleMute=useToggleNoteMute();
  const prior=useRef<HTMLElement|null>(null);
  const myReaction=reactions?.find(r=>r.user_id===user?.id)?.emoji??null;
  useEffect(()=>{if(open)setReply("")},[open,friend?.id]);
  if(!friend)return null;
  const name=friend.display_name||friend.username||"Friend", content=noteData?.content??note??"";
  const created=noteData?.created_at?new Date(noteData.created_at):null;
  const timestamp=created&&!isNaN(created.getTime())?formatDistanceToNowStrict(created,{addSuffix:true}):"Active note";
  const send=()=>{if(!reply.trim())return;onReply(friend.id,reply.trim());onOpenChange(false)};
  const handleReact=async(emoji:string)=>{if(!noteData?.id||react.isPending||loadingReactions||reactionError)return;try{await react.mutateAsync({noteId:noteData.id,emoji:myReaction===emoji?null:emoji})}catch(error){const code=(error as {code?:string})?.code;toast.error(code==="42501"?"This note has expired or is no longer shared with you.":"Couldn't save reaction. Please try again.");void retryReactions()}};
  const handleMute=async()=>{if(toggleMute.isPending)return;try{await toggleMute.mutateAsync({userId:friend.id,mute:!muted});toast.success(muted?`Notes from ${name} unmuted`:`Notes from ${name} muted`);if(!muted)onOpenChange(false)}catch{toast.error("Couldn't update mute setting")}};
  return <Dialog.Root open={open} onOpenChange={onOpenChange}>
    <Dialog.Portal><Dialog.Overlay className="pnu-dialog-overlay"/>
      <Dialog.Content className="prangon-note-dialog pnu-view" onOpenAutoFocus={e=>{e.preventDefault();prior.current=document.activeElement as HTMLElement|null;document.getElementById("pnu-view-close")?.focus()}} onCloseAutoFocus={e=>{e.preventDefault();if(prior.current?.isConnected)prior.current.focus()}}>
        <div className="pnu-sheet-grip" aria-hidden="true"/>
        <header className="pnu-dialog-header"><div><Dialog.Title>{name.split(" ")[0]}’s note</Dialog.Title><Dialog.Description><Clock3 aria-hidden="true"/> {timestamp}</Dialog.Description></div><button className="pnu-mute-button" disabled={toggleMute.isPending} onClick={()=>void handleMute()}>{muted?<Bell/>:<BellOff/>}{muted?"Unmute":"Mute"}</button><Dialog.Close id="pnu-view-close" className="pnu-icon-button" aria-label="Close note"><X/></Dialog.Close></header>
        <div className="pnu-composer-scroll">
          <div className="pnu-preview pnu-peer-preview"><NoteBubble text={content} emoji={noteData?.emoji} music={noteData?.music}/><NoteAvatar avatarUrl={friend.avatar_url} name={name} closeFriend={noteData?.audience === "close_friends"}/><span className="pnu-preview-name">{name}</span>{friend.username&&<span className="pnu-username">@{friend.username}</span>}{noteData?.audience === "close_friends" && <span className="pnu-close-label">Close Friends</span>}</div>
          {open&&track&&<MusicClipPlayer key={noteData?.id} track={track} clipMs={15000} label="Play"/>}
          {noteData?.id&&<div className="pnu-group"><span className="pnu-field-label">React to this note</span><div className="pnu-reaction-row" role="group" aria-label="Reactions">{NOTE_REACTIONS.map(e=>{const count=reactions?.filter(r=>r.emoji===e).length??0;return <button key={e} type="button" aria-label={`React ${e}${count?`, ${count} reaction${count===1?"":"s"}`:""}`} aria-pressed={myReaction===e} disabled={react.isPending||loadingReactions||reactionError} onClick={()=>void handleReact(e)}><span>{e}</span>{count>0&&<small>{count}</small>}</button>})}</div>{reactionError&&<button type="button" className="text-sm text-muted-foreground underline" onClick={()=>void retryReactions()}>Could not load reactions. Retry</button>}</div>}
        </div>
        <footer className="pnu-dialog-footer pnu-reply-footer"><label className="pnu-field-label" htmlFor="pnu-note-reply">Reply in Messenger</label><div className="pnu-reply-row"><input data-glass="off" id="pnu-note-reply" value={reply} placeholder={`Reply to ${name.split(" ")[0]}…`} onChange={e=>setReply(e.target.value)} onKeyDown={e=>{if(e.key==="Enter"&&!e.nativeEvent.isComposing)send()}}/><button className="pnu-send-button" aria-label="Continue to chat with reply" disabled={!reply.trim()} onClick={send}><ArrowRight/></button></div><p className="pnu-reply-hint">Opens your chat with this reply ready to send.</p></footer>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
};
