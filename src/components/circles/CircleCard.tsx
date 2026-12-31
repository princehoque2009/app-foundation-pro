import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Lock, ChevronRight } from "lucide-react";

interface CircleCardProps {
  circle: any;
  userId?: string;
  onJoin: (circle: any) => void;
  onOpen: (circle: any) => void;
  compact?: boolean;
  busy?: boolean;
}
export const circleTone=(category?:string)=>{
  const value=(category||"").toLowerCase();
  if (["technology","science","education"].includes(value)) return "blue";
  if (["gaming","music"].includes(value)) return "violet";
  if (["art","lifestyle"].includes(value)) return "rose";
  if (["sports","health"].includes(value)) return "green";
  if (["travel","business"].includes(value)) return "amber";
  return "neutral";
};
export const formatCircleCount=(n:number)=>n>=10000?(n/1000).toFixed(0)+"K":n>=1000?(n/1000).toFixed(1)+"K":String(n);
export const CircleCard=({circle,onJoin,onOpen,busy}:CircleCardProps)=>{
  const canJoin=!circle.is_member&&circle.privacy!=="private";
  return <article className="pc-circle-row">
    <button className="pc-circle-open" aria-label={`Open ${circle.name}`} onClick={()=>onOpen(circle)}>
      <Avatar className="pc-circle-logo" data-tone={circleTone(circle.category)}><AvatarImage src={circle.logo_url||circle.banner_url}/><AvatarFallback>{circle.name?.charAt(0)||"C"}</AvatarFallback></Avatar>
      <span className="pc-circle-copy">
        <span className="pc-circle-title">{circle.name}{circle.privacy==="private"&&<Lock aria-label="Private circle"/>}</span>
        <span className="pc-circle-meta">{formatCircleCount(circle.members_count||0)} {circle.members_count===1?"member":"members"}{circle.category&&` · ${circle.category}`}{circle.recent_posts>0&&<span className="pc-circle-activity"> · {circle.recent_posts} today</span>}</span>
        {circle.description&&<span className="pc-circle-description">{circle.description}</span>}
      </span>
    </button>
    {canJoin?<button className="pc-join" aria-label={`Join ${circle.name}`} disabled={busy} onClick={()=>onJoin(circle)}>{busy?"Joining…":"Join"}</button>:
      <span className="pc-circle-end">{circle.is_member&&<span>Joined</span>}<ChevronRight aria-hidden="true"/></span>}
  </article>;
};
