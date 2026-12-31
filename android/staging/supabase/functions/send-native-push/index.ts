import {createClient} from "npm:@supabase/supabase-js@2";
import {createFcmSender,parseCredential,type FcmData} from "./fcm.ts";
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const secret=parseCredential(Deno.env.get("PRANGON_FCM_SERVICE_ACCOUNT_JSON"));
const sender=secret?createFcmSender(secret):null;
const respond=(data:unknown,status=200)=>new Response(JSON.stringify(data),{status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
type Job={notification_id:string;attempt:number;recipient_id:string;sender_id:string|null;notification_type:string;action_url:string|null};
Deno.serve(async req=>{
  if(req.method!=="POST")return respond({error:"Method not allowed"},405);
  const proof=req.headers.get("X-Prangon-Native-Dispatch");
  if(!proof||!/^v1\.[0-9]{10}\.[a-f0-9]{32}\.[a-f0-9]{64}$/.test(proof))return respond({error:"Unauthorized"},401);
  const body=await req.json().catch(()=>null);
  if(body?.background!==true)return respond({error:"Unauthorized"},401);
  if(!sender)return respond({error:"Native FCM configuration unavailable"},503);
  const admin=createClient(Deno.env.get("SUPABASE_URL")!,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const {data,error}=await admin.rpc("claim_native_push_jobs",{p_dispatch_proof:proof,p_limit:20});
  if(error)return respond({error:"Dispatch failed"},error.code==="42501"?403:500);
  const jobs=(data||[]) as Job[];
  const finish=async(j:Job,retry:boolean,code:string)=>{
    const {error}=await admin.rpc("finish_native_push_job",{p_notification_id:j.notification_id,p_attempt:j.attempt,p_retry:retry,p_code:code});
    if(error)console.error("[native-push] finish failed",{code:error.code||"unknown"});
  };
  let accepted=0,failed=0;
  const deliver=async(j:Job)=>{
    try{
      const n=await admin.from("notifications").select("id,is_read").eq("id",j.notification_id).eq("user_id",j.recipient_id).maybeSingle();
      if(n.error){await finish(j,true,"notification_lookup");return;}
      if(!n.data||n.data.is_read){await finish(j,false,"read_or_removed");return;}
      const setting=await admin.from("user_settings").select("notifications_enabled").eq("user_id",j.recipient_id).maybeSingle();
      if(setting.error){await finish(j,true,"settings_lookup");return;}
      if(setting.data?.notifications_enabled===false){await finish(j,false,"disabled");return;}
      const path=typeof j.action_url==="string"&&/^\/(?![\\/])/.test(j.action_url)?j.action_url:"/notifications";
      const postId=path.match(/^\/post\/([0-9a-fA-F-]{36})(?:$|[?#])/)?.[1];
      if(postId&&uuid.test(postId)){
        const p=await admin.from("posts").select("user_id,visibility,is_archived").eq("id",postId).maybeSingle();
        if(p.error){await finish(j,true,"post_lookup");return;}
        if(!p.data||(p.data.is_archived&&p.data.user_id!==j.recipient_id)){await finish(j,false,"post_unavailable");return;}
        if(p.data.visibility==="close_friends"&&p.data.user_id!==j.recipient_id){
          const [member,follow,block]=await Promise.all([
            admin.from("close_friends").select("owner_id").eq("owner_id",p.data.user_id).eq("friend_id",j.recipient_id).maybeSingle(),
            admin.from("friendships").select("id").eq("user_id",p.data.user_id).eq("friend_id",j.recipient_id).maybeSingle(),
            admin.from("blocked_users").select("id").or(`and(user_id.eq.${p.data.user_id},blocked_user_id.eq.${j.recipient_id}),and(user_id.eq.${j.recipient_id},blocked_user_id.eq.${p.data.user_id})`).limit(1)
          ]);
          if(member.error||follow.error||block.error){await finish(j,true,"audience_lookup");return;}
          if(!member.data||!follow.data||block.data?.length){await finish(j,false,"audience_revoked");return;}
        }
      }
      let expires=Date.now()+3600_000;
      if(j.notification_type==="incoming_call"){
        const callId=new URL(path,"https://prangon.lovable.app").searchParams.get("call");
        if(!callId||!uuid.test(callId)){await finish(j,false,"invalid_call");return;}
        const call=await admin.from("call_invites").select("caller_id,receiver_id,status,expires_at").eq("id",callId).maybeSingle();
        if(call.error){await finish(j,true,"call_lookup");return;}
        if(!call.data||call.data.status!=="ringing"||call.data.caller_id!==j.sender_id||call.data.receiver_id!==j.recipient_id||Date.parse(call.data.expires_at)<=Date.now()){await finish(j,false,"call_expired");return;}
        expires=Date.parse(call.data.expires_at);
      }
      const devices=await admin.from("native_push_devices").select("installation_id,token").eq("user_id",j.recipient_id).gte("updated_at",new Date(Date.now()-45*86400_000).toISOString());
      if(devices.error){await finish(j,true,"device_lookup");return;}
      if(!devices.data?.length){await finish(j,false,"no_devices");return;}
      // No message text, sender identity or URL are transmitted. The app
      // fetches the authorized notification via RLS before routing.
      const payload:FcmData={notification_id:j.notification_id,recipient_id:j.recipient_id,type:j.notification_type.slice(0,64),expires_at:String(expires)};
      let any=false,retry=false;
      for(const device of devices.data){
        const ttl=Math.floor((expires-Date.now())/1000);if(ttl<=0)break;
        try{
          const result=await sender.send(device.token,payload,ttl);
          if(result.accepted){accepted++;any=true;}else{failed++;retry||=result.retry;}
          if(result.stale)await admin.from("native_push_devices").delete().eq("installation_id",device.installation_id).eq("token",device.token);
        }catch{failed++;retry=true;}
      }
      await finish(j,!any&&retry&&j.notification_type!=="incoming_call",any?"accepted":retry?"retry":"not_accepted");
    }catch{await finish(j,true,"worker_error");}
  };
  // Bound delivery concurrency independently from browser push worker.
  for(let i=0;i<jobs.length;i+=4)await Promise.all(jobs.slice(i,i+4).map(deliver));
  return respond({jobs:jobs.length,accepted,failed});
});
