const {chromium}=require('/opt/codex/runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const http=require('http'),fs=require('fs'),path=require('path'),assert=require('node:assert/strict'),{webcrypto}=require('node:crypto');
const port=8893,root=path.resolve(__dirname,'../dist'),origin='http://127.0.0.1:'+port;
const server=http.createServer((req,res)=>{if(req.url==='/sw.js'){
const script=fs.readFileSync(path.join(root,'sw.js'),'utf8');
res.setHeader('Content-Type','application/javascript');
res.end(`const handlers={};let captured=[];self.registration.showNotification=async(title,options)=>{captured=[{title,...options}];};const add=self.addEventListener.bind(self);self.addEventListener=(type,fn)=>{handlers[type]=fn;add(type,fn)};`+script+`
add('message',e=>{if(!e.data?.testRich)return;let task;const fake={data:{json:()=>e.data.payload},notification:{data:e.data.notice,close(){}},action:e.data.action,waitUntil(p){task=p}};
handlers[e.data.testRich](fake);e.waitUntil(Promise.resolve(task).then(()=>e.ports[0].postMessage({ok:true,captured})).catch(err=>e.ports[0].postMessage('error: '+err.name+' '+err.message)));});`);return;}
let p=path.join(root,new URL(req.url,'http://localhost').pathname);if(!p.startsWith(root)){res.writeHead(400);res.end();return}if(!fs.existsSync(p)||fs.statSync(p).isDirectory())p=path.join(root,'index.html');res.setHeader('Content-Type',({'.js':'application/javascript','.html':'text/html','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.woff2':'font/woff2'})[path.extname(p)]||'application/octet-stream');fs.createReadStream(p).pipe(res)}).listen(port,'127.0.0.1');
const a='11111111-1111-4111-8111-111111111111',b='22222222-2222-4222-8222-222222222222',c='33333333-3333-4333-8333-333333333333',d='44444444-4444-4444-8444-444444444444';
const conv='55555555-5555-4555-8555-555555555555',convC='66666666-6666-4666-8666-666666666666',convD='77777777-7777-4777-8777-777777777777';
const profiles={[a]:{id:a,username:'alice',display_name:'Alice Example'},[b]:{id:b,username:'bob',display_name:'Bob Example'},[c]:{id:c,username:'cara',display_name:'Cara Example'},[d]:{id:d,username:'dan',display_name:'Dan Example'}};
const msgId=i=>'aaaaaaaa-aaaa-4aaa-8aaa-'+String(i).padStart(12,'0'),base=Date.now()-300*60*1000;
const messages=Array.from({length:205},(_,i)=>({id:msgId(i),conversation_id:conv,sender_id:i%2?a:b,content:'Synthetic line '+i+' · normal chat history',media_url:null,media_type:null,message_type:'text',created_at:new Date(base+(i===4?5:i)*60000).toISOString(),is_read:true,is_deleted:false}));
const replace=(i,fields)=>Object.assign(messages[i],fields);
replace(3,{content:'needle from old history'});replace(120,{content:'needle (x+y) mid chat'});replace(199,{content:'needle latest message'});
replace(191,{content:'',media_type:'file',media_url:origin+'/synthetic.pdf'});
replace(192,{content:'',media_type:'audio',media_url:origin+'/synthetic.mp3'});
replace(193,{content:'',media_type:'image',media_url:origin+'/pwa-icon-192.png'});
replace(194,{content:'Private hidden https://hidden.example.invalid/nope'});
replace(195,{content:'Deleted https://deleted.example.invalid/nope',is_deleted:true});
replace(196,{content:'Saved starred message'});
const extra=[{...messages[204],id:msgId(300),conversation_id:convC,sender_id:c,content:'Cara chat'},{...messages[204],id:msgId(301),conversation_id:convD,sender_id:d,content:'Dan unread chat',is_read:false}];
let olderRequests=0, signed=[],uploads=[],sent=[],contexts=0,likes=0;const notice="99999999-9999-4999-8999-999999999999";let cipher;
const ref=(i,name)=>'chat-media://direct/'+conv+'/'+messages[i].sender_id+'/'+messages[i].id+'/'+name;
replace(191,{media_url:ref(191,'fixture.pdf')});replace(192,{media_url:ref(192,'voice.m4a')});replace(193,{media_url:ref(193,'photo.png')});
async function encrypt(plaintext){
 const enc=new TextEncoder(),base=await webcrypto.subtle.importKey('raw',enc.encode(conv),'PBKDF2',false,['deriveKey']);
 const key=await webcrypto.subtle.deriveKey({name:'PBKDF2',salt:enc.encode('prangon-messenger-v1'),iterations:100000,hash:'SHA-256'},base,{name:'AES-GCM',length:256},false,['encrypt']);
 const iv=webcrypto.getRandomValues(new Uint8Array(12)),ct=await webcrypto.subtle.encrypt({name:'AES-GCM',iv},key,enc.encode(plaintext));
 return 'enc:v1:'+Buffer.concat([Buffer.from(iv),Buffer.from(ct)]).toString('base64')
}
async function context(browser,w,h){
 const ctx=await browser.newContext({viewport:{width:w,height:h},serviceWorkers:'allow',permissions:['notifications'],reducedMotion:'reduce'});
 const token=['eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0',Buffer.from(JSON.stringify({sub:a,exp:Math.floor(Date.now()/1000)+86400,role:'authenticated'})).toString('base64url'),'mock'].join('.');
 await ctx.addInitScript(({a,b,c,d,token,hidden,starred})=>{
  localStorage.setItem('sb-tlknidtjixekowxmhacw-auth-token',JSON.stringify({access_token:token,refresh_token:'mock',expires_at:Math.floor(Date.now()/1000)+86400,expires_in:86400,token_type:'bearer',user:{id:a,aud:'authenticated',role:'authenticated',email:'fixture@example.invalid',user_metadata:{},app_metadata:{},created_at:new Date().toISOString()}}));localStorage.setItem('hasCompletedOnboarding','true');sessionStorage.setItem('hasSeenSplash','true');localStorage.setItem('theme','light');
  localStorage.setItem('chat_flags_'+a+'_'+b,JSON.stringify({pinned:true}));localStorage.setItem('chat_flags_'+a+'_'+c,JSON.stringify({favourite:true}));localStorage.setItem('chat_flags_'+a+'_'+d,JSON.stringify({markedUnread:true}));localStorage.setItem('chat_hidden_'+a,JSON.stringify([hidden]));localStorage.setItem('starred_messages_'+a,JSON.stringify([starred]));
 },{a,b,c,d,token,hidden:msgId(194),starred:msgId(196)});
 await ctx.routeWebSocket('**/*',ws=>ws.close());
 await ctx.route('**/*',async route=>{
   const req=route.request(),u=new URL(req.url()),method=req.method(),headers={'access-control-allow-origin':'*','access-control-allow-headers':'*','access-control-allow-methods':'*','access-control-expose-headers':'content-range','content-range':'0-0/1'};
   if(u.hostname==='127.0.0.1')return route.continue();if(!u.hostname.endsWith('.supabase.co'))return route.abort();
   if(method==='OPTIONS')return route.fulfill({status:204,headers});
   const single=(req.headers().accept||'').includes('object');let body=[];
   const byId=u.searchParams.get('id')?.replace('eq.','');
   if(u.pathname.includes('/auth/v1/user'))body={id:a,aud:'authenticated',email:'fixture@example.invalid',user_metadata:{},app_metadata:{}};
   else if(u.pathname.includes('/functions/'))body={allowed:true,sent:0};
   else if(u.pathname==='/storage/v1/object/sign/chat-media'&&method==='POST'){
     const reqBody=req.postDataJSON();for(const path of reqBody.paths){assert(path.startsWith('direct/'+conv+'/'));signed.push(path);}body=reqBody.paths.map(path=>({path,signedURL:'/object/sign/chat-media/'+path+'?token=synthetic',error:null}));
   }
   else if(u.pathname.startsWith('/storage/v1/object/sign/chat-media/')&&method==='GET')return route.fulfill({status:200,headers,contentType:'image/png',body:fs.readFileSync(root+'/pwa-icon-192.png')});
   else if(u.pathname.startsWith('/storage/v1/object/chat-media/')&&method==='POST'){uploads.push(u.pathname);body={Key:u.pathname};}
   else if(u.pathname.endsWith('/rpc/get_native_chat_notification_context')){contexts++;assert.equal(req.postDataJSON().p_notification_id,notice);body={notification_id:notice,message_id:msgId(3),conversation_id:conv,recipient_id:a,sender_id:b,is_group:false,sender_name:'Bob Example',group_name:null,content:cipher,media_type:null,read:false};}
   else if(u.pathname.endsWith('/rpc/like_native_chat_notification')){likes++;assert.equal(req.postDataJSON().p_notification_id,notice);body=true;}
   else if(u.pathname.endsWith('/rpc/get_or_create_direct_conversation'))body=conv;
   else if(u.pathname.endsWith('/profiles'))body=single?{...(profiles[byId||a]||profiles[a]),avatar_url:null,is_verified:false,account_type:'public',profile_theme:'default',followers_count:0,following_count:0,bio:'Synthetic fixture profile'}:[];
   else if(u.pathname.endsWith('/friendships'))body=[b,c,d].map(id=>({friend:{...profiles[id],avatar_url:null,is_verified:false},friend_id:id}));
   else if(u.pathname.endsWith('/conversation_participants'))body=u.searchParams.get('conversation_id')==='eq.'+conv?[{conversation_id:conv,user_id:a},{conversation_id:conv,user_id:b}]:u.searchParams.get('user_id')?.startsWith('eq.')?[conv,convC,convD].map(conversation_id=>({conversation_id,user_id:a})):[{conversation_id:conv,user_id:b},{conversation_id:convC,user_id:c},{conversation_id:convD,user_id:d}];
   else if(u.pathname.endsWith('/messages')){
      if(method==='PATCH')return route.fulfill({status:204,headers});
      if(method==='POST'){const draft=req.postDataJSON();sent.push(draft);body={...draft,created_at:new Date().toISOString(),is_read:false,is_deleted:false,message_type:'text'};return route.fulfill({status:200,headers,contentType:'application/json',body:JSON.stringify(body)});}
      const eq=u.searchParams.get('conversation_id')?.startsWith('eq.')?u.searchParams.get('conversation_id').replace('eq.',''):null;
      body=(eq?[...messages,...extra].filter(m=>m.conversation_id===eq):[...messages,...extra]);
      const cursor=u.searchParams.get('or');if(cursor){olderRequests++;const ts=cursor.match(/created_at\.lt\.([^,]+)/)?.[1],id=cursor.match(/id\.lt\.([^\)]+)/)?.[1];assert(ts&&id);body=body.filter(m=>m.created_at<ts||(m.created_at===ts&&m.id<id));}
      if(byId)body=body.filter(m=>m.id===byId);
      body.sort((x,y)=>y.created_at.localeCompare(x.created_at)||y.id.localeCompare(x.id));body=body.slice(0,Number(u.searchParams.get('limit')||500));if(single)body=body[0]||null;
   }
   else if(u.pathname.endsWith('/call_invites')||u.pathname.endsWith('/user_notes')||u.pathname.endsWith('/message_reactions'))body=[];
   else if(method==='HEAD')return route.fulfill({status:200,headers:{...headers,'content-range':'*/0'}});
   else if(method==='POST'||method==='PATCH'||method==='DELETE')return route.fulfill({status:204,headers});
   else if(single)body=null;
   return route.fulfill({status:200,headers,contentType:'application/json',body:JSON.stringify(body)});
 });
 return ctx;
}

(async()=>{cipher=await encrypt('Synthetic secure preview');const browser=await chromium.launch({executablePath:'/tmp/chromium',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});try{
const ctx=await context(browser,390,844),p=await ctx.newPage();await p.goto(origin+'/messages');await p.getByText('Bob Example',{exact:true}).first().waitFor({timeout:45000});
await p.evaluate(async()=>{await navigator.serviceWorker.register('/sw.js',{scope:'/'});await navigator.serviceWorker.ready;});await p.reload();await p.waitForFunction(()=>navigator.serviceWorker.controller!==null);
const run=async(type,payload,action,noticeData)=>p.evaluate(async({type,payload,action,noticeData})=>{
const channel=new MessageChannel();return await new Promise((resolve,reject)=>{channel.port1.onmessage=e=>e.data?.ok?resolve(e.data.captured):reject(new Error('worker failed: '+e.data));navigator.serviceWorker.controller.postMessage({testRich:type,payload,action,notice:noticeData},[channel.port2]);});
},{type,payload,action,noticeData});
const payload={type:'message',notificationId:notice,tag:notice,title:'Unsafe old title',body:'Unsafe old body',url:'/messages?conversation='+conv+'&message='+msgId(3)};
let ns=await run('push',payload);assert.equal(contexts,0);assert.equal(ns.at(-1).body,'Open Prangon to read your new message.');
await p.evaluate(a=>localStorage.setItem('prangon-web-push-preview:'+a,'1'),a);
ns=await run('push',payload);assert(contexts>0);assert.equal(ns.at(-1).body,'Synthetic secure preview');assert.equal(ns.at(-1).title,'Bob Example');assert(!JSON.stringify(ns.at(-1).data).includes('Synthetic secure preview'));
await run('notificationclick',null,'like-message',ns.at(-1).data);assert.equal(likes,1);
await p.evaluate(a=>localStorage.removeItem('prangon-web-push-preview:'+a),a);ns=await run('push',payload);assert.equal(ns.at(-1).body,'Open Prangon to read your new message.');
await ctx.close();console.log('PASS real Chromium SW and app MessageChannel + opt-in exact encrypted fixture decryption, scoped Like RPC, opt-out generic; no bearer/cipher payload');
}finally{await browser.close();server.close();}})().catch(e=>{console.error(e);server.close();process.exit(1)})
