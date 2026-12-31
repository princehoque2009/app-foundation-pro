import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ArrowUpRight, Zap } from "lucide-react";
interface Props{circle:any;onOpen:(circle:any)=>void;variant?:"compact"|"list"}
export const CirclePreviewItem=({circle,onOpen}:Props)=><button className="pc-preview-item" onClick={()=>onOpen(circle)}><Avatar><AvatarImage src={circle.logo_url}/><AvatarFallback>{circle.name?.charAt(0)||"C"}</AvatarFallback></Avatar><span><strong>{circle.name}</strong><small>{circle.recent_posts>0?<><Zap/> {circle.recent_posts} today</>:`${circle.members_count||0} members`}</small></span><ArrowUpRight/></button>;
