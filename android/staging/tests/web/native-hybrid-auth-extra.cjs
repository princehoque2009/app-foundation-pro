const {chromium}=require('/opt/codex/runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const CSP="default-src 'self'; script-src 'self'; object-src 'none'; base-uri 'self'; frame-src 'none'; frame-ancestors 'none'; form-action 'self'; connect-src 'self' https://tlknidtjixekowxmhacw.supabase.co wss://tlknidtjixekowxmhacw.supabase.co https://*.firebaseio.com wss://*.firebaseio.com https://*.firebasedatabase.app wss://*.firebasedatabase.app https://*.googleapis.com https://api.cloudinary.com https://api.microlink.io; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com data:; img-src 'self' https: data: blob:; media-src 'self' https: blob: data:; worker-src 'self' blob:; manifest-src 'self'";
const root=path.resolve(__dirname,'../dist'),origin='https://appassets.androidplatform.net';
const actor='11111111-1111-4111-8111-111111111111',friend='22222222-2222-4222-8222-222222222222',call='33333333-3333-4333-8333-333333333333';
(async()=>{const browser=await chromium.launch({executablePath:'/tmp/chromium',headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});try{
const ctx=await browser.newContext({viewport:{width:393,height:852},serviceWorkers:'block',reducedMotion:'reduce',colorScheme:'light'});
let session=null,revision=0,enabled=false,refreshes=0,restAuth=0;const rpcNames=[],nativeMethods=[],networkAuthCalls=[];
const user={id:actor,aud:'authenticated',role:'authenticated',email:'fixture@example.invalid',app_metadata:{},user_metadata:{display_name:'Fixture member'},created_at:new Date().toISOString(),is_anonymous:false};
function issue(ttl=3600){const exp=Math.floor(Date.now()/1000)+ttl;const token=['eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0',Buffer.from(JSON.stringify({sub:actor,role:'authenticated',exp,jti:'fixture-'+revision})).toString('base64url'),'mock'].join('.');return {access_token:token,user,expires_at:exp,expires_in:ttl,token_type:'bearer'};}
function result(){return {session,user:session?.user||null,revision:++revision};}
await ctx.exposeBinding('__fixtureNativeRpc',async(_source,request)=>{
const method=request.method;if(method==="bridge/hello")return {ok:true,result:{ready:true}};if(method==="bridge/ui-ready")return {ok:true,result:{}};nativeMethods.push(method);
if(method==='login'){assert.equal(request.args.email,'fixture@example.invalid');assert.equal(request.args.password,'FixturePassword1!');session=issue();return {ok:true,result:result(),emit:true};}
if(method==='session/get'||method==='getUser')return {ok:true,result:result(),emit:true};
if(method==='refresh'){refreshes++;session=issue();return {ok:true,result:result(),emit:true};}
if(method==='logout'){session=null;enabled=false;return {ok:true,result:result(),emit:true};}
if(method==='signup'){assert.equal(request.args.email,'newfixture@example.invalid');assert.equal(request.args.username,'newfixture');assert.equal(request.args.displayName,'New Fixture');assert.equal(request.args.dob,'2000-01-02');session=null;return {ok:true,result:result(),emit:true};}
if(method==='recovery/request'){assert.equal(request.args.email,'fixture@example.invalid');return {ok:true,result:{}};}
if(method==='updateUser'){assert.equal(request.args.email,'changed@example.invalid');return {ok:true,result:result(),emit:true};}
if(method==='push/status')return {ok:true,result:{available:true,enabled,permission:enabled?'granted':'default',status:enabled?'Device enrolled (fixture)':'Not enrolled (fixture)'}};
if(method==='push/enable'){assert(session,'enable must be signed in');enabled=true;return {ok:true,result:{enabled:true}};}
if(method==='push/disable'){enabled=false;return {ok:true,result:{enabled:false}};}
if(method==='push/settings'||method==='ui/theme')return {ok:true,result:{}};
return {ok:false,error:{message:'Fixture unsupported',status:400}};
});
await ctx.addInitScript(({origin})=>{
localStorage.setItem('hasCompletedOnboarding','true');sessionStorage.setItem('hasSeenSplash','true');localStorage.setItem('theme','light');
window.__fixtureConnect=()=>{
const bad=new MessageChannel();window.postMessage('wrong-token',origin,[bad.port1]);bad.port2.close();
const pair=new MessageChannel();window.__fixtureSend=value=>pair.port2.postMessage(JSON.stringify(value));
pair.port2.onmessage=async ev=>{const req=JSON.parse(ev.data);const reply=await window.__fixtureNativeRpc(req);if(reply.emit)pair.port2.postMessage(JSON.stringify({event:'session',session:reply.result.session,revision:reply.result.revision}));pair.port2.postMessage(JSON.stringify({id:req.id,ok:reply.ok,result:reply.result,error:reply.error}));};
pair.port2.start();window.postMessage('prangon-native-v2',origin,[pair.port1]);
};
},{origin});
await ctx.routeWebSocket('**/*',ws=>ws.close());
await ctx.route('**/*',async route=>{
const req=route.request(),u=new URL(req.url()),method=req.method();
if(u.origin===origin){let f=path.join(root,u.pathname);if(!f.startsWith(root))return route.abort();if(!fs.existsSync(f)||fs.statSync(f).isDirectory())f=path.join(root,'index.html');const ext=path.extname(f);return route.fulfill({headers:{'content-security-policy':CSP,'x-content-type-options':'nosniff'},body:fs.readFileSync(f),contentType:({'.html':'text/html','.js':'application/javascript','.css':'text/css','.png':'image/png','.svg':'image/svg+xml','.ttf':'font/ttf','.woff2':'font/woff2'})[ext]||'application/octet-stream'});}
if(!u.hostname.endsWith('.supabase.co'))return route.abort();
const headers={'access-control-allow-origin':origin,'access-control-allow-headers':'*','access-control-allow-methods':'*','access-control-expose-headers':'content-range','content-range':'*/0'};
if(method==='OPTIONS')return route.fulfill({status:204,headers});
if(u.pathname.startsWith('/auth/v1/')){networkAuthCalls.push(u.pathname);return route.fulfill({status:500,headers,body:'{}'});}
const auth=req.headers().authorization||'';if(session&&auth==='Bearer '+session.access_token)restAuth++;
const single=(req.headers().accept||'').includes('object');let body=[];
if(u.pathname.includes('/functions/'))body=u.pathname.endsWith('personalized-feed')?{posts:[],hasMore:false,nextCursor:null}:{allowed:true};
else if(u.pathname.includes('/rpc/')){rpcNames.push(u.pathname.split('/').at(-1));body=null;}
else if(u.pathname.endsWith('/profiles')&&(u.searchParams.has('username')||u.searchParams.has('display_name'))){body=[];}
else if(u.pathname.endsWith('/profiles')){const id=u.searchParams.get('id')?.replace('eq.','')||actor;const profile={id,username:id===actor?'fixture':'friend',display_name:id===actor?'Fixture member':'Fixture friend',avatar_url:null,account_type:'public',profile_theme:'default',is_verified:false,is_suspended:false,suspended_until:null,posting_disabled:false,messaging_disabled:false,followers_count:0,following_count:0};body=single?profile:[profile];}
else if(u.pathname.endsWith('/user_settings')){const item={user_id:actor,notifications_enabled:true,email_notifications:true};body=single?item:[item];}
else if(method==='HEAD')return route.fulfill({status:200,headers});
else if(method==='POST'||method==='PATCH'||method==='DELETE')return route.fulfill({status:204,headers});
return route.fulfill({status:200,headers,contentType:'application/json',body:JSON.stringify(body)});
});
const page=await ctx.newPage();const pageErrors=[];page.on('pageerror',e=>pageErrors.push(e.message));
await page.goto(origin+'/auth',{waitUntil:'domcontentloaded'});await page.evaluate(()=>window.__fixtureConnect());
await page.getByLabel('Email',{exact:true}).fill('fixture@example.invalid');await page.getByLabel('Password',{exact:true}).fill('FixturePassword1!');await page.getByRole('button',{name:'Sign In',exact:true}).click();
await page.waitForURL(origin+'/',{timeout:30000});await page.waitForFunction(()=>!document.body.textContent.includes('Unable to check account access'));
assert(session);assert(nativeMethods.includes('login'));assert.equal(nativeMethods.filter(x=>x==='login').length,1);
await page.waitForTimeout(500);assert(!nativeMethods.includes('push/enable'));assert(restAuth>0,'real Supabase REST client uses native access token');
const navigatePath=async url=>page.evaluate(p=>{history.pushState({},'',p);window.dispatchEvent(new PopStateEvent('popstate'));},url);
await page.evaluate(({friend})=>window.__fixtureSend({event:'navigate',path:'/notifications',recipientId:friend}),{friend});await page.waitForTimeout(150);assert.equal(page.url(),origin+'/');
await page.evaluate(actor=>window.__fixtureSend({event:'navigate',path:'//evil.invalid/',recipientId:actor}),actor);await page.waitForTimeout(150);assert.equal(page.url(),origin+'/');
await page.evaluate(actor=>window.__fixtureSend({event:'navigate',path:'/notifications',recipientId:actor}),actor);await page.waitForURL(origin+'/notifications',{timeout:15000});
await navigatePath('/settings?section=notifications');await page.getByText('Android notifications',{exact:true}).waitFor({timeout:20000});
await page.getByText('Not enrolled (fixture)',{exact:true}).waitFor({timeout:20000});
const toggle=page.getByRole('switch',{name:'Enable push notifications'});assert.equal(await toggle.getAttribute('aria-checked'),'false');await toggle.click();await page.getByText('Device enrolled (fixture)',{exact:true}).waitFor({timeout:15000});assert(enabled);assert(nativeMethods.includes('push/enable'));
await toggle.click();await page.getByText('Not enrolled (fixture)',{exact:true}).waitFor({timeout:15000});assert(!enabled);
await page.getByRole('button',{name:'Android notification settings'}).click();await page.waitForTimeout(150);assert(nativeMethods.includes('push/settings'));
session=issue(20);revision++;await page.evaluate(({session,revision})=>window.__fixtureSend({event:'session',session,revision}),{session,revision});
await navigatePath('/notifications');await page.waitForTimeout(800);assert(refreshes>0,'native refresh authority called near expiry');
await page.evaluate(({actor,friend,call})=>window.__fixtureSend({event:'navigate',path:'/messages?friend='+friend+'&call='+call,recipientId:actor}),{actor,friend,call});await page.waitForURL(new RegExp('/messages\\?'),{timeout:15000});await page.waitForTimeout(200);assert(!rpcNames.includes('create_call_invite'),'never auto-place/answer call from native notification tap');
const local=await page.evaluate(()=>({local:Object.entries(localStorage),session:Object.entries(sessionStorage)}));assert(!JSON.stringify(local).includes('refresh_token'));assert(!JSON.stringify(local).includes(session.access_token));assert(!JSON.stringify(local).includes('fixturePassword1!'));
await navigatePath('/settings?section=account');await page.getByLabel('Change Email',{exact:true}).fill('changed@example.invalid');await page.getByRole('button',{name:'Update',exact:true}).click();await page.getByText('Verification email sent',{exact:true}).waitFor({timeout:10000});assert(nativeMethods.includes('updateUser'));
const oldSession=session,oldRevision=revision;await navigatePath('/settings?section=account-control');await page.getByRole('button',{name:'Log Out',exact:true}).click();await page.waitForURL(origin+'/auth',{timeout:20000});assert(!session);assert(nativeMethods.includes('logout'));
await page.evaluate(({session,revision})=>window.__fixtureSend({event:'session',session,revision}),{session:oldSession,revision:oldRevision});await page.waitForTimeout(300);assert.equal(page.url(),origin+'/auth','stale event cannot resurrect logged out user');
await page.getByRole('button',{name:'Forgot password?'}).click();await page.getByLabel('Email Address',{exact:true}).fill('fixture@example.invalid');await page.getByRole('button',{name:'Send Reset Link'}).click();await page.getByRole('heading',{name:'Check Your Email'}).waitFor({timeout:10000});assert(nativeMethods.includes('recovery/request'));await page.getByRole('button',{name:'Back to Login'}).click();
await page.getByText('Sign up',{exact:true}).click();await page.locator('input[type=email]').fill('newfixture@example.invalid');await page.locator('input[type=password]').fill('FixturePassword1!');await page.getByRole('button',{name:'Continue with Email'}).click();await page.getByPlaceholder('Your full name').fill('New Fixture');await page.getByPlaceholder('username',{exact:true}).fill('newfixture');await page.getByRole('button',{name:'Continue',exact:true}).click();await page.locator('input[type=date]').fill('2000-01-02');await page.getByRole('button',{name:'Create Account'}).click();await page.getByRole('heading',{name:'Account Created!'}).waitFor({timeout:15000});assert(nativeMethods.includes('signup'));assert.equal(session,null);
assert.equal(networkAuthCalls.length,0,'browser never directly invokes GoTrue');assert.equal(pageErrors.length,0,pageErrors.join('\n'));
console.log('PASS actual Android-mode React auth login, user JWT Data API, explicit native enrollment/settings/disable, native refresh, recipient+safe route/call guard, no browser GoTrue/session token persistence, logout/stale-event denial, native email update, recovery request and verification-required signup');
await ctx.close();
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1)});
