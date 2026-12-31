import { Plus, Pencil, Clock3 } from "lucide-react";
import type { UserNote } from "@/hooks/useNotes";
import { NoteAvatar, NoteBubble } from "./NotePresentation";

interface NoteFriend { id: string; username?: string; display_name?: string; avatar_url?: string }
interface NotesBarProps {
  self?: { avatar_url?: string | null; display_name?: string | null; username?: string | null } | null;
  myNote?: UserNote | null;
  friends: NoteFriend[];
  notes: Record<string, UserNote>;
  mutedIds?: string[];
  onCreateNote: () => void;
  onOpenNote: (friend: NoteFriend, note: UserNote) => void;
}

export const NotesBar = ({ self, myNote, friends, notes, mutedIds = [], onCreateNote, onOpenNote }: NotesBarProps) => {
  const friendsWithNotes = friends.filter(f => notes[f.id] && !mutedIds.includes(f.id));
  const selfName = self?.display_name || self?.username || "You";
  return <section className="prangon-notes" aria-label="Messenger notes">
    <div className="pnu-row-head"><strong>Notes</strong><span><Clock3 aria-hidden="true"/> 24h updates</span></div>
    <div className="pnu-note-row" aria-label="Active notes">
      <button type="button" className="pnu-note-card pnu-note-self" onClick={onCreateNote} aria-label={myNote ? "Edit your note" : "Create a note"}>
        <div className="pnu-card-bubble"><NoteBubble compact text={myNote?.content || "Share a thought…"} emoji={myNote?.emoji} music={myNote?.music} placeholder={!myNote}/></div>
        <span className="pnu-note-photo"><NoteAvatar avatarUrl={self?.avatar_url} name={selfName} own closeFriend={myNote?.audience === "close_friends"}/><span className="pnu-own-action" aria-hidden="true">{myNote ? <Pencil/> : <Plus/>}</span></span>
        <span className="pnu-note-name">Your note</span>
      </button>
      {friendsWithNotes.map(friend => {
        const note = notes[friend.id], name = friend.display_name || friend.username || "Friend";
        return <button type="button" className="pnu-note-card" key={friend.id} onClick={()=>onOpenNote(friend,note)} aria-label={`Read ${note.audience === "close_friends" ? "Close Friends " : ""}note from ${name}: ${note.content}`}>
          <div className="pnu-card-bubble"><NoteBubble compact text={note.content} emoji={note.emoji} music={note.music}/></div>
          <NoteAvatar avatarUrl={friend.avatar_url} name={name} closeFriend={note.audience === "close_friends"}/>
          <span className="pnu-note-name">{name.split(" ")[0]}</span>
        </button>;
      })}
      {!friendsWithNotes.length && <div className="pnu-row-empty"><p>No new notes.</p><span>Notes from friends appear here.</span></div>}
    </div>
  </section>;
};
