import { createClient } from "npm:@supabase/supabase-js@2";
import { makeTurnHandler } from "./handler.ts";

const url=Deno.env.get("SUPABASE_URL")||"";
const auth=createClient(url,Deno.env.get("SUPABASE_ANON_KEY")||"",{auth:{persistSession:false,autoRefreshToken:false}});
const server=createClient(url,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")||"",{auth:{persistSession:false,autoRefreshToken:false}});
Deno.serve(makeTurnHandler({
  keyId:Deno.env.get("CLOUDFLARE_TURN_KEY_ID"),keySecret:Deno.env.get("CLOUDFLARE_TURN_KEY_SECRET"),
  async authenticate(token){
    const {data,error}=await auth.auth.getUser(token);
    return error||!data.user?null:{id:data.user.id,isAnonymous:!!data.user.is_anonymous};
  },
  async reserve(actor,call,peer){
    const {data,error}=await server.rpc("reserve_turn_credential",{p_actor:actor,p_call_id:call,p_peer:peer});
    if(error)return "unavailable";
    return data==="allowed"||data==="forbidden"||data==="limited"?data:"unavailable";
  },
  fetchProvider:fetch,
}));
