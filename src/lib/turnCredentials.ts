import { supabase } from "@/integrations/supabase/client";
import { parseRelayResponse,fallback,type RelayConfig } from "./turnConfig";
export { relayUnavailableMessage,type RelayState } from "./turnConfig";
export async function fetchRelayConfig(callId:string,peerId:string):Promise<RelayConfig>{
 const controller=new AbortController();const timeout=setTimeout(()=>controller.abort(),7500);
 try{
  // Supabase invokes with the current signed-in user JWT.
  const {data,error}=await supabase.functions.invoke("turn-credentials",{body:{callId,peerId},signal:controller.signal});
  if(error){
   // 403/429 returns a FunctionsHttpError with a bounded response. Never log raw.
   const status=(error as {context?:{status?:number}}).context?.status;
   return fallback(status===403?"forbidden":status===429?"rate_limited":"unavailable");
  }
  return parseRelayResponse(data);
 }catch{return fallback();}finally{clearTimeout(timeout);}
}
