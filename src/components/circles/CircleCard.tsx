import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Lock, Globe, Users, ArrowUpRight, Plus, Clock3, Check } from "lucide-react";
interface CircleCardProps{circle:any;userId?:string;onJoin:(circle:any)=>void;onOpen:(circle:any)=>void;compact?:boolean;busy?:boolean}
export const formatCircleCount=(n:number)=>n>=10000?(n/1000).toFixed(0)+"K":n>=1000?(n/1000).toFixed(1)+"K":String(n);
export const CircleCard=({circle,onJoin,onOpen,busy}:CircleCardProps)=><article className="pc-circle-card">
 <button className="pc-card-banner" aria-label={`Open ${circle.name}`} onClick={()=>onOpen(circle)}>{circle.banner_url&&<img src={circle.banner_url} alt="" loading="lazy" onError={e=>e.currentTarget.style.display="none"}/>}<span className="pc-privacy">{circle.privacy==="private"?<><Lock/> Private</>:<><Globe/> Public</>}</span></button>
 <div className="pc-card-body"><Avatar className="pc-circle-logo"><AvatarImage src={circle.logo_url}/><AvatarFallback>{circle.name?.charAt(0)||"C"}</AvatarFallback></Avatar>
  <span className="pc-category">{circle.category||"General"}</span><button className="pc-card-title" onClick={()=>onOpen(circle)}>{circle.name}</button><p className="pc-card-desc">{circle.description||"A space to connect and share."}</p>
  <div className="pc-card-meta"><span><Users/> {formatCircleCount(circle.members_count||0)} members</span>{circle.recent_posts>0&&<span><Clock3/> {circle.recent_posts} today</span>}</div>
  <div className="pc-card-actions"><button className="pc-secondary" onClick={()=>onOpen(circle)}>{circle.is_member?<Check/>:<ArrowUpRight/>} {circle.is_member?"Open":"View"}</button>{!circle.is_member&&circle.privacy!=="private"&&<button className="pc-primary" disabled={busy} onClick={()=>onJoin(circle)} aria-label={`Join ${circle.name}`}><Plus/> Join</button>}</div>
 </div></article>;
