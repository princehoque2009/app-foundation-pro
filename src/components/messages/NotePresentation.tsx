import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Music2, UserRound } from "lucide-react";
import "./NotesUI.css";
import { useMusicCatalog, noteMusicLabel } from "@/lib/originalMusic";

export function NoteBubble({ text, emoji, music, placeholder = false, compact = false }: {
  text?: string | null; emoji?: string | null; music?: string | null; placeholder?: boolean; compact?: boolean;
}) {
  const {data:catalog}=useMusicCatalog();
  const label=noteMusicLabel(music,catalog);
  return <div className={`pnu-bubble ${compact ? "pnu-bubble-compact" : ""} ${placeholder ? "pnu-bubble-placeholder" : ""}`}>
    <div className="pnu-bubble-message">{emoji && <span aria-label="Note emoji">{emoji} </span>}{text}</div>
    {label && <div className="pnu-bubble-music" title={`Listening to ${label}`}><Music2 aria-hidden="true"/><span>{label}</span></div>}
  </div>;
}

export function NoteAvatar({ avatarUrl, name, own = false, closeFriend = false }: { avatarUrl?: string | null; name?: string | null; own?: boolean; closeFriend?: boolean }) {
  return <span className={`pnu-avatar-ring ${own ? "pnu-avatar-own" : ""} ${closeFriend ? "pnu-avatar-close" : ""}`}>
    <Avatar className="pnu-avatar">
      <AvatarImage src={avatarUrl || ""} alt=""/>
      <AvatarFallback>{name?.trim() ? name.trim().slice(0, 1).toUpperCase() : <UserRound aria-hidden="true"/>}</AvatarFallback>
    </Avatar>
  </span>;
}
