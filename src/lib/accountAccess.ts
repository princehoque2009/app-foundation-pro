import { useEffect, useState } from "react";
import { queryOptions, QueryClient, useQuery, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { StartupRequestError, retryStartup, retryStartupDelay, startupDeadline, startupHttpError } from "./startupRequests";
export type AccountAccess = {id:string;is_suspended:boolean;suspended_until:string|null;checkedAt:number;source:"api"|"native";expiresAt?:number};
export const accountAccessKey=(id:string|null|undefined)=>["account-access",id] as const;
const ownId=(id:unknown):id is string=>typeof id==="string"&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id);
/** NULL is valid legacy DB default false; missing/other values are not. */
export function validatedAccountAccess(row:unknown,id:string,now=Date.now()):AccountAccess {
  if(!row||typeof row!=="object"||!ownId(id))throw new StartupRequestError("Account access could not be verified");
  const r=row as Record<string,unknown>;
  if(r.id!==id || (r.is_suspended!==null&&typeof r.is_suspended!=="boolean") ||
     (r.suspended_until!==null&&(typeof r.suspended_until!=="string"||!Number.isFinite(Date.parse(r.suspended_until)))))throw new StartupRequestError("Account access could not be verified");
  return {id,is_suspended:r.is_suspended===true,suspended_until:r.suspended_until as string|null,checkedAt:now,source:"api"};
}
export function accountAccessOptions(id:string|null|undefined){return queryOptions({
  queryKey:accountAccessKey(id),enabled:!!id,
  queryFn:({signal})=>startupDeadline(signal,6500,async abort=>{
    if(!ownId(id))throw new StartupRequestError("Account access could not be verified");
    const {data,error,status}=await supabase.from("profiles").select("id,is_suspended,suspended_until").eq("id",id).abortSignal(abort).maybeSingle();
    if(error)throw startupHttpError(status,"Account access could not be verified");return validatedAccountAccess(data,id);
  }),staleTime:10000,refetchOnWindowFocus:"always",refetchOnReconnect:"always",networkMode:"always",retry:retryStartup,retryDelay:retryStartupDelay,
  refetchInterval:query=>query.state.data?.source==="native"?8000:30000,
});}
export function seedAccountAccess(client:QueryClient,snapshot:AccountAccess|null,id:string){
  if(!snapshot||snapshot.source!=="native"||snapshot.id!==id||!snapshot.expiresAt||snapshot.expiresAt<=Date.now()||snapshot.expiresAt-snapshot.checkedAt>10000||snapshot.checkedAt>Date.now()+1000)return;
  const previous=client.getQueryState<AccountAccess>(accountAccessKey(id));
  if(previous&&previous.dataUpdatedAt>snapshot.checkedAt)return;
  client.setQueryData(accountAccessKey(id),snapshot,{updatedAt:snapshot.checkedAt});
}
export function useAccountAccess(id:string|null|undefined){
  const client=useQueryClient();const query=useQuery(accountAccessOptions(id));const [,tick]=useState(0);
  useEffect(()=>{
    if(!id)return;
    const channel=supabase.channel(`account-access-${id}`).on("postgres_changes",{event:"*",schema:"public",table:"profiles",filter:`id=eq.${id}`},()=>{void client.invalidateQueries({queryKey:accountAccessKey(id),exact:true});}).subscribe();
    return()=>{void supabase.removeChannel(channel);};
  },[client,id]);
  const deadline=query.data?.source==="native"?query.data.expiresAt:undefined;
  useEffect(()=>{
    if(!id||!deadline)return;const now=Date.now();
    const refresh=setTimeout(()=>{void client.invalidateQueries({queryKey:accountAccessKey(id),exact:true});},Math.max(0,deadline-now-2000));
    const expire=setTimeout(()=>tick(v=>v+1),Math.max(0,deadline-now+1));
    return()=>{clearTimeout(refresh);clearTimeout(expire);};
  },[client,id,deadline]);
  const expired=!!deadline&&deadline<=Date.now();
  return {...query,data:expired?undefined:query.data,isLoading:!query.isError&&(query.isLoading||expired)};
}
export const activelySuspended=(access:AccountAccess)=>access.is_suspended&&(access.suspended_until===null||Date.parse(access.suspended_until)>Date.now());
