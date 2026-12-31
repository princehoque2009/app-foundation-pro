import { useEffect, useRef, useState } from "react";
import * as Dialog from "@radix-ui/react-dialog";
import { X, Trash2, Music2, Globe2, Users, Lock, Clock3, ChevronDown, Check, Loader2 } from "lucide-react";
import { NOTE_MAX_LENGTH, useSaveNote, useDeleteNote, type UserNote, type NoteAudience } from "@/hooks/useNotes";
import { toast } from "sonner";
import { NoteAvatar, NoteBubble } from "./NotePresentation";
import { MusicPicker } from "@/components/music/MusicPicker";
import { MusicClipPlayer } from "@/components/music/MusicPlayback";
import { useMusicCatalog, noteMusicId, noteMusicLabel, musicRef } from "@/lib/originalMusic";

const NOTE_EMOJIS = ["❤️", "😂", "🔥", "✨", "🥹", "😎", "🎧"];
type Audience = NoteAudience | "close_friends";
const audienceOptions = [
  { id: "followers" as const, label: "Followers", icon: Users, description: "Your Messenger connections" },
  { id: "everyone" as const, label: "Everyone", icon: Globe2, description: "Any signed-in member" },
  { id: "close_friends" as const, label: "Close Friends", icon: Lock, description: "Your chosen close friends" },
];
interface NoteComposerModalProps {
  open: boolean; onOpenChange: (v: boolean) => void; avatarUrl?: string | null; name?: string;
  existingNote?: string | null; existing?: UserNote | null;
  /** Enable only when the Close Friends notes RLS and retrieval are deployed. */
  closeFriendsEnabled?: boolean;
}

const describe = (e: unknown) => {
  const err = e as { message?: string; details?: string; hint?: string; code?: string };
  return err?.message || err?.details || err?.hint || (err?.code ? `Error ${err.code}` : "Something went wrong. Try again.");
};

export const NoteComposerModal = ({ open, onOpenChange, avatarUrl, name, existingNote, existing, closeFriendsEnabled = false }: NoteComposerModalProps) => {
  const [text, setText] = useState(""), [emoji, setEmoji] = useState<string | null>(null);
  const [music, setMusic] = useState(""), [musicOpen, setMusicOpen] = useState(false);
  const {data:musicCatalog}=useMusicCatalog();
  const selectedId=noteMusicId(music);
  const selectedTrack=musicCatalog?.find(t=>t.id===selectedId);
  const [audience, setAudience] = useState<Audience>("followers"), [audienceOpen, setAudienceOpen] = useState(false);
  const [error, setError] = useState<string | null>(null), [confirmDelete, setConfirmDelete] = useState(false);
  const saveNote = useSaveNote(), deleteNote = useDeleteNote();
  const hasExisting = !!(existing || existingNote), busy = saveNote.isPending || deleteNote.isPending;
  const opened = useRef(false);
  const previousFocus = useRef<HTMLElement | null>(null);
  useEffect(()=>{
    if(open && !opened.current){
      setText(existing?.content ?? existingNote ?? "");
      setMusic(existing?.music ?? "");
      setMusicOpen(false);
      setEmoji(existing?.emoji ?? null);
      const original = existing?.audience as Audience | undefined;
      setAudience(original && audienceOptions.some(a=>a.id===original) ? original : "followers");
      setError(null); setConfirmDelete(false); setAudienceOpen(false);
    }
    opened.current=open;
  },[open,existing,existingNote]);
  const unsupportedAudience = audience === "close_friends" && !closeFriendsEnabled;
  const availableAudiences = audienceOptions.filter(a=>a.id!=="close_friends" || closeFriendsEnabled);
  const currentAudience = audienceOptions.find(a=>a.id===audience)!;
  const valid = !!text.trim() && text.length <= NOTE_MAX_LENGTH && !unsupportedAudience;

  const handleShare = async () => {
    if(!valid || busy)return;
    setError(null);
    try{
      await saveNote.mutateAsync({content:text,emoji,music:music.trim()||null,audience:audience as NoteAudience});
      toast.success(hasExisting?"Note updated":"Note shared");
      onOpenChange(false);
    }catch(e){const msg=describe(e);setError(msg);toast.error("Couldn't save your note",{description:msg})}
  };
  const handleDelete = async () => {
    if(busy)return;setError(null);
    try{await deleteNote.mutateAsync();toast.success("Note removed");onOpenChange(false)}
    catch(e){const msg=describe(e);setError(msg);toast.error("Couldn't remove note",{description:msg})}
  };

  return <Dialog.Root open={open} onOpenChange={v=>{if(!busy)onOpenChange(v)}}>
    <Dialog.Portal>
      <Dialog.Overlay className="pnu-dialog-overlay"/>
      <Dialog.Content className="prangon-note-dialog pnu-composer" onEscapeKeyDown={e=>{if(busy)e.preventDefault()}} onPointerDownOutside={e=>{if(busy)e.preventDefault()}}
        onOpenAutoFocus={e=>{e.preventDefault();previousFocus.current=document.activeElement as HTMLElement | null;document.getElementById("pnu-composer-close")?.focus()}}
        onCloseAutoFocus={e=>{e.preventDefault();if(previousFocus.current?.isConnected)previousFocus.current.focus()}}>
        <div className="pnu-sheet-grip" aria-hidden="true"/>
        <header className="pnu-dialog-header"><div><Dialog.Title>{hasExisting?"Edit note":"New note"}</Dialog.Title><Dialog.Description><Clock3 aria-hidden="true"/> Visible for 24 hours</Dialog.Description></div><Dialog.Close id="pnu-composer-close" className="pnu-icon-button" aria-label="Close note composer" disabled={busy}><X/></Dialog.Close></header>
        <div className="pnu-composer-scroll">
          <div className="pnu-preview" aria-label="Live note preview"><span className="pnu-preview-label">Preview</span><NoteBubble text={text.trim() || "Your thoughts go here…"} emoji={emoji} music={music.trim()} placeholder={!text.trim()}/><NoteAvatar avatarUrl={avatarUrl} name={name} own/><span className="pnu-preview-name">{name||"You"}</span></div>
          <label className="pnu-field-label" htmlFor="pnu-note-text">Your note</label>
          <div className={`pnu-textfield ${text.length>=NOTE_MAX_LENGTH?"pnu-limit-reached":""}`}>
            <textarea data-glass="off" id="pnu-note-text" value={text} maxLength={NOTE_MAX_LENGTH} rows={2} onChange={e=>setText(e.target.value)} placeholder="What's on your mind?" aria-describedby="pnu-note-count" disabled={busy}/>
            <span id="pnu-note-count" className="pnu-count" aria-live="polite">{text.length}/{NOTE_MAX_LENGTH}</span>
          </div>
          <div className="pnu-group"><span className="pnu-field-label">Add a little feeling</span><div className="pnu-emoji-row" role="group" aria-label="Note emoji">{NOTE_EMOJIS.map(e=><button key={e} type="button" aria-label={`Emoji ${e}`} aria-pressed={emoji===e} disabled={busy} onClick={()=>setEmoji(emoji===e?null:e)}>{e}</button>)}</div></div>
          <div className="pnu-extras">
            <button type="button" className="pnu-setting" aria-expanded={musicOpen} disabled={busy} onClick={()=>setMusicOpen(!musicOpen)}><span className="pnu-setting-icon"><Music2/></span><span><strong>{music.trim()?"Music":"Add music"}</strong><small>{noteMusicLabel(music,musicCatalog)||"Browse original tracks"}</small></span><ChevronDown className={musicOpen?"pnu-rotate":""}/></button>
            {musicOpen&&<MusicPicker selected={selectedId?{id:selectedId,offsetMs:0,volume:1}:null} onSelect={m=>{setMusic(m?musicRef(m.id):"");setMusicOpen(false)}} onClose={()=>setMusicOpen(false)}/>}
            {open&&!musicOpen&&selectedTrack&&<MusicClipPlayer track={selectedTrack} clipMs={15000}/>}
            {music&&!selectedId&&<div className="pnu-music-field"><p>Previously saved song label · no attached audio</p><button type="button" disabled={busy} className="pmusic-remove" onClick={()=>setMusic("")}>Remove song label</button></div>}
            <button type="button" className="pnu-setting" aria-expanded={audienceOpen} onClick={()=>setAudienceOpen(!audienceOpen)} disabled={busy}><span className="pnu-setting-icon"><currentAudience.icon/></span><span><strong>Share with {currentAudience.label}</strong><small>{unsupportedAudience?"This audience isn't available yet":currentAudience.description}</small></span><ChevronDown className={audienceOpen?"pnu-rotate":""}/></button>
            {audienceOpen&&<div className="pnu-audience-options" role="radiogroup" aria-label="Note audience">{availableAudiences.map(({id,label,icon:Icon,description})=><button key={id} type="button" role="radio" aria-checked={audience===id} disabled={busy} onClick={()=>{setAudience(id);setAudienceOpen(false)}}><Icon/><span><strong>{label}</strong><small>{description}</small></span>{audience===id&&<Check/>}</button>)}</div>}
          </div>
          {unsupportedAudience&&<p role="status" className="pnu-note-error">Close Friends is not available yet. Choose a supported audience if you want to update this note.</p>}
          {error&&<p role="alert" className="pnu-note-error">{error}</p>}
        </div>
        <footer className="pnu-dialog-footer">
          {confirmDelete?<div className="pnu-delete-confirm"><strong>Remove your note?</strong><p>It will disappear immediately for everyone.</p><div><button className="pnu-secondary-button" disabled={busy} onClick={()=>setConfirmDelete(false)}>Keep note</button><button className="pnu-danger-button" disabled={busy} onClick={()=>void handleDelete()}>{deleteNote.isPending?<Loader2 className="animate-spin"/>:<Trash2/>} Remove note</button></div></div>:<><button className="pnu-primary-button" disabled={!valid||busy} onClick={()=>void handleShare()}>{saveNote.isPending?<><Loader2 className="animate-spin"/> Saving…</>:hasExisting?"Update note":"Share note"}</button>{hasExisting&&<button className="pnu-remove-button" disabled={busy} onClick={()=>setConfirmDelete(true)}><Trash2/> Remove note</button>}</>}
        </footer>
      </Dialog.Content>
    </Dialog.Portal>
  </Dialog.Root>;
};
