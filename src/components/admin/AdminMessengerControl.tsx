import { useAdminSnapshot, formatCount } from "@/lib/adminOperations";
import { MessageCircle, Phone, StickyNote } from "lucide-react";
import { AdminFeatureControls } from "./AdminFeatureControls";
export const AdminMessengerControl=()=>{
 const {data:s,isError}=useAdminSnapshot();
 return <div className="admin-stack"><div className="admin-dashboard-intro"><div><p className="admin-eyebrow">Private communications</p><h2>Messenger overview</h2><p className="text-sm text-muted-foreground">Aggregate activity only. Message text, participants, notes, call signaling and encrypted media are not exposed.</p></div></div>{isError&&<p role="alert" className="admin-warning">Secure snapshot unavailable.</p>}<div className="admin-metrics-grid">{[{label:"Messages · 24h",count:s?.messages_24h,Icon:MessageCircle},{label:"Call invitations · 24h",count:s?.calls_24h,Icon:Phone},{label:"Active notes",count:s?.active_notes,Icon:StickyNote}].map(({label,count,Icon})=><div className="admin-metric" key={label}><div className="admin-metric-top"><Icon size={18}/></div><strong>{formatCount(count)}</strong><span>{label}</span></div>)}</div><AdminFeatureControls messengerOnly/></div>;
};
