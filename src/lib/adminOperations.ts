import { useQuery } from "@tanstack/react-query";
import { useAuth } from "@/contexts/AuthContext";
import { supabase } from "@/integrations/supabase/client";

export interface AdminSnapshot {
  as_of:string; users:number; verified:number; suspended:number; posts:number; reels:number; circles:number;
  active_stories:number; active_notes:number; messages_24h:number; calls_24h:number; pending_reports:number;
  pending_verifications:number; open_support:number; active_ads:number; push_registrations:number;
  push_backlog:number; push_accepted_24h:number; push_not_sent_24h:number;
  series:{date:string;users:number;posts:number}[]; report_types:{type:string;count:number}[];
}
export const adminRpc = async <T,>(name:string,args?:Record<string,unknown>):Promise<T>=>{
  // These server-side, explicitly admin-authorized RPCs are newer than the generated client snapshot.
  const {data,error}=await (supabase as any).rpc(name,args);
  if(error)throw new Error(error.message);
  return data as T;
};
export const useAdminSnapshot=()=>{const {user}=useAuth();return useQuery({
  queryKey:["admin-operations-snapshot",user?.id],
  enabled:!!user?.id,
  queryFn:()=>adminRpc<AdminSnapshot>("admin_operations_snapshot"),
  staleTime:20_000,refetchInterval:45_000,retry:1,
});};
export const formatCount=(n:number|undefined)=>typeof n==="number"?n.toLocaleString():"N/A";
