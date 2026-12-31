const {chromium}=require('/opt/codex/runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const http=require('http'),fs=require('fs'),path=require('path'),assert=require('node:assert/strict'),{webcrypto}=require('node:crypto');
const port=8892,root=path.resolve(__dirname,'../dist'),origin='http://127.0.0.1:'+port;
const server=http.createServer((req,res)=>{let p=path.join(root,new URL(req.url,'http://localhost').pathname);if(!p.startsWith(root)){res.writeHead(400);res.end();return}if(!fs.existsSync(p)||fs.statSync(p).isDirectory())p=path.join(root,'index.html');res.setHeader('Content-Type',({'.js':'application/javascript','.html':'text/html','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.woff2':'font/woff2'})[path.extname(p)]||'application/octet-stream');fs.createReadStream(p).pipe(res)}).listen(port,'127.0.0.1');
const a='11111111-1111-4111-8111-111111111111',b='22222222-2222-4222-8222-222222222222',c='33333333-3333-4333-8333-333333333333',d='44444444-4444-4444-8444-444444444444';

const conv='55555555-5555-4555-8555-555555555555',profiles={[a]:{id:a,username:'alice',display_name:'Alice Example'},[b]:{id:b,username:'bob',display_name:'Bob Example'}};
const msgId=i=>'aaaaaaaa-aaaa-4aaa-8aaa-'+String(i).padStart(12,'0'),base=Date.now()-300*60*1000;
let group={id:conv,name:'Fixture group',description:'Synthetic group',created_by:a,updated_at:new Date().toISOString()},messages=[],reactions=[],sent=[],signed=[],uploads=[],olderRequests=0;
async function encrypt(plaintext){
 const enc=new TextEncoder(),base=await webcrypto.subtle.importKey('raw',enc.encode(conv),'PBKDF2',false,['deriveKey']);
 const key=await webcrypto.subtle.deriveKey({name:'PBKDF2',salt:enc.encode('prangon-messenger-v1'),iterations:100000,hash:'SHA-256'},base,{name:'AES-GCM',length:256},false,['encrypt']);
 const iv=webcrypto.getRandomValues(new Uint8Array(12)),ct=await webcrypto.subtle.encrypt({name:'AES-GCM',iv},key,enc.encode(plaintext));
 return 'enc:v1:'+Buffer.concat([Buffer.from(iv),Buffer.from(ct)]).toString('base64')
}
async function context(browser,w,h){
 const ctx=await browser.newContext({viewport:{width:w,height:h},serviceWorkers:'block',reducedMotion:'reduce'});
 const token=['eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0',Buffer.from(JSON.stringify({sub:a,exp:Math.floor(Date.now()/1000)+86400,role:'authenticated'})).toString('base64url'),'mock'].join('.');
 await ctx.addInitScript(({a,b,c,d,token,hidden,starred})=>{
  localStorage.setItem('sb-tlknidtjixekowxmhacw-auth-token',JSON.stringify({access_token:token,refresh_token:'mock',expires_at:Math.floor(Date.now()/1000)+86400,expires_in:86400,token_type:'bearer',user:{id:a,aud:'authenticated',role:'authenticated',email:'fixture@example.invalid',user_metadata:{},app_metadata:{},created_at:new Date().toISOString()}}));localStorage.setItem('hasCompletedOnboarding','true');sessionStorage.setItem('hasSeenSplash','true');localStorage.setItem('theme','light');
  localStorage.setItem('chat_flags_'+a+'_'+b,JSON.stringify({pinned:true}));localStorage.setItem('chat_flags_'+a+'_'+c,JSON.stringify({favourite:true}));localStorage.setItem('chat_flags_'+a+'_'+d,JSON.stringify({markedUnread:true}));localStorage.setItem('chat_hidden_'+a,JSON.stringify([hidden]));localStorage.setItem('starred_messages_'+a,JSON.stringify([starred]));
 },{a,b,c,d,token,hidden:'none',starred:'none'});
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
     const reqBody=req.postDataJSON();for(const path of reqBody.paths){assert(path.startsWith('group/'+conv+'/'));signed.push(path);}body=reqBody.paths.map(path=>({path,signedURL:'/object/sign/chat-media/'+path+'?token=synthetic',error:null}));
   }
   else if(u.pathname.startsWith('/storage/v1/object/sign/chat-media/')&&method==='GET')return route.fulfill({status:200,headers,contentType:'image/png',body:fs.readFileSync(root+'/pwa-icon-192.png')});
   else if(u.pathname.startsWith('/storage/v1/object/chat-media/')&&method==='POST'){uploads.push(u.pathname);body={Key:u.pathname};}

   else if(u.pathname.endsWith('/rpc/create_chat_group')){const v=req.postDataJSON();assert(v.p_name==="New fixture group");assert(v.p_members.includes(b));group={...group,id:v.p_id,name:v.p_name};body=v.p_id;}
   else if(u.pathname.endsWith('/rpc/toggle_chat_reaction')){const v=req.postDataJSON();assert.equal(v.p_group,true);reactions=[{message_id:v.p_message,user_id:a,reaction:v.p_reaction}];body=null;}
   else if(u.pathname.endsWith('/profiles'))body=single?{...profiles[a],account_type:"public",profile_theme:"default",followers_count:0,following_count:0}:u.searchParams.get("id")?.startsWith("in.")?Object.values(profiles):byId?[profiles[byId]||profiles[a]]:Object.values(profiles);
   else if(u.pathname.endsWith('/friendships'))body=[{friend:profiles[b],friend_id:b}];
   else if(u.pathname.endsWith('/chat_group_members')){const q=u.searchParams.get('group_id');body=q&&q!=="eq."+group.id?[]: [{user_id:a,role:"admin",chat_groups:group},{user_id:b,role:"member",chat_groups:group}];}
   else if(u.pathname.endsWith('/chat_groups'))body=single?group:[group];
   else if(u.pathname.endsWith('/chat_group_messages')){
     if(method==='POST'){const draft=req.postDataJSON();assert(draft.content.startsWith('enc:v1:'));assert(!draft.content.includes('My reply'));sent.push(draft);messages.push({...draft,created_at:new Date().toISOString(),is_deleted:false});return route.fulfill({status:201,headers,body:''});}
     body=messages.filter(m=>m.group_id===group.id);if(byId){body=body.filter(m=>m.id===byId);console.log('Exact group lookup',u.search,body.length,single);}
     const cursor=u.searchParams.get('or');if(cursor){olderRequests++;const ts=cursor.match(/created_at\.lt\.([^,]+)/)?.[1],id=cursor.match(/id\.lt\.([^\)]+)/)?.[1];assert(ts&&id);body=body.filter(m=>m.created_at<ts||(m.created_at===ts&&m.id<id));}
     body=body.sort((x,y)=>y.created_at.localeCompare(x.created_at)||y.id.localeCompare(x.id)).slice(0,Number(u.searchParams.get('limit')||500));if(single)body=body[0]||null;
   }
   else if(u.pathname.endsWith('/chat_group_message_reactions'))body=reactions;
   else if(method==='HEAD')return route.fulfill({status:200,headers:{...headers,'content-range':'*/0'}});
   else if(method==='POST'||method==='PATCH'||method==='DELETE')return route.fulfill({status:204,headers});
   else if(single)body=null;
   return route.fulfill({status:200,headers,contentType:'application/json',body:JSON.stringify(body)});
 });
 return ctx;
}
(async()=>{const browser=await chromium.launch({executablePath:'/tmp/chromium',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});try{
messages=await Promise.all(Array.from({length:50},async(_,i)=>({id:msgId(i),group_id:conv,sender_id:i%2?a:b,content:await encrypt('Synthetic line '+i),media_url:null,media_type:null,reply_to_id:null,created_at:new Date(base+i*60000).toISOString(),is_deleted:i===2})));
for(const [w,h] of [[390,844],[1280,900]]){
const ctx=await context(browser,w,h),p=await ctx.newPage(),errs=[];p.on('pageerror',e=>errs.push(e.message));
await p.goto(origin+'/groups/'+conv+'?message='+msgId(0)+'&reply=1');await p.getByText('Replying to Bob Example',{exact:true}).waitFor({timeout:20000}).catch(async(e)=>{console.error('body', (await p.locator('body').innerText()).slice(-2400),'errors',errs);throw e});
await p.getByText('Synthetic line 0',{exact:true}).waitFor();
await p.getByRole('textbox',{name:'Message',exact:true}).fill('My reply');await p.getByRole('button',{name:'Send message'}).click();
await p.getByText('My reply',{exact:true}).waitFor({timeout:45000});assert.equal(sent.at(-1).reply_to_id,msgId(0));
await p.goto(origin+'/groups/'+conv+'?message='+msgId(2)+'&reply=1');await p.getByText('The linked message is no longer available.',{exact:true}).waitFor({timeout:45000});
await p.goto(origin+'/groups/'+d+'?message='+msgId(0)+'&reply=1');await p.getByRole('alert').filter({hasText:'You do not have access'}).waitFor({timeout:45000});
assert(await p.getByRole('button',{name:'Send message'}).isDisabled());assert.equal(errs.length,0,errs.join('\n'));await ctx.close();}
console.log('PASS actual group mobile and desktop exact older reply, deleted target and nonmember denial');
}finally{await browser.close();server.close();}})().catch(e=>{console.error(e);server.close();process.exit(1)})
