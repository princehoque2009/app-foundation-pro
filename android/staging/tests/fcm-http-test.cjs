const assert=require('node:assert/strict');
const {generateKeyPairSync,createVerify}=require('node:crypto');
const {parseCredential,createFcmSender}=require('../supabase/functions/send-native-push/fcm.ts');
const {privateKey,publicKey}=generateKeyPairSync('rsa',{modulusLength:2048});
const raw=JSON.stringify({type:'service_account',project_id:'prangon-official',client_email:'synthetic@example.iam.gserviceaccount.com',private_key:privateKey.export({format:'pem',type:'pkcs8'})});
assert.equal(parseCredential('{"type":"service_account","project_id":"other"}'),null);
let tokenCalls=0,sendCalls=0,fail="";const payload={notification_id:'id-test',recipient_id:'user-test',type:'message',expires_at:'1000'};
const mock=async(url,opts)=>{
 if(url==='https://oauth2.googleapis.com/token'){tokenCalls++;const claims=opts.body.get('assertion'),parts=claims.split('.');assert.equal(parts.length,3);
  const decoded=JSON.parse(Buffer.from(parts[1],'base64url').toString());assert.equal(decoded.scope,'https://www.googleapis.com/auth/firebase.messaging');assert.equal(decoded.aud,url);
  assert.ok(createVerify('RSA-SHA256').update(parts[0]+'.'+parts[1]).verify(publicKey,Buffer.from(parts[2],'base64url')));
  return new Response(JSON.stringify({access_token:'synthetic-short-lived-token',expires_in:3600}),{status:200});
 }
 assert.equal(url,'https://fcm.googleapis.com/v1/projects/prangon-official/messages:send');assert.equal(opts.headers.Authorization,'Bearer synthetic-short-lived-token');sendCalls++;
 const sent=JSON.parse(opts.body).message;assert.equal(sent.token,'synthetic-device-token');assert.deepEqual(sent.data,payload);assert.equal(sent.notification,undefined);assert.equal(sent.android.priority,'HIGH');assert.equal(sent.android.ttl,'55s');
 if(fail==='unregistered')return new Response(JSON.stringify({error:{details:[{'@type':'type.googleapis.com/google.firebase.fcm.v1.FcmError',errorCode:'UNREGISTERED'}]}}),{status:404});
 if(fail==='retry')return new Response('{}',{status:503});
 if(fail==='invalid')return new Response('{}',{status:400});
 return new Response('{"name":"mock"}',{status:200});
};
(async()=>{const f=createFcmSender(parseCredential(raw),mock);let r=await f.send('synthetic-device-token',payload,55);assert.ok(r.accepted);r=await f.send('synthetic-device-token',payload,55);assert.ok(r.accepted);assert.equal(tokenCalls,1);fail='unregistered';assert.ok((await f.send('synthetic-device-token',payload,55)).stale);fail='retry';assert.ok((await f.send('synthetic-device-token',payload,55)).retry);fail='invalid';assert.equal((await f.send('synthetic-device-token',payload,55)).stale,false);assert.equal(sendCalls,5);console.log('PASS FCM OAuth RSA JWT verified, scope/audience, access-token reuse, HTTP v1 data-only payload, bounded TTL/high priority, stale token classification and retry. No external requests or credentials.');})().catch(e=>{console.error(e);process.exitCode=1});
