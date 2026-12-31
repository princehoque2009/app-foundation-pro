const {chromium}=require(process.env.PLAYWRIGHT_MODULE || 'playwright');
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const CSP="default-src 'self'; script-src 'self'; object-src 'none'; base-uri 'self'; frame-src 'none'; frame-ancestors 'none'; form-action 'self'; connect-src 'self' https://tlknidtjixekowxmhacw.supabase.co wss://tlknidtjixekowxmhacw.supabase.co https://*.firebaseio.com wss://*.firebaseio.com https://*.firebasedatabase.app wss://*.firebasedatabase.app https://*.googleapis.com https://api.cloudinary.com https://api.microlink.io; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com data:; img-src 'self' https: data: blob:; media-src 'self' https: blob: data:; worker-src 'self' blob:; manifest-src 'self'";
const root=path.resolve(process.env.PRANGON_TEST_DIST || path.resolve(__dirname,'../../dist')),origin='https://appassets.androidplatform.net';
const actor='11111111-1111-4111-8111-111111111111',friend='22222222-2222-4222-8222-222222222222',call='33333333-3333-4333-8333-333333333333';
(async()=>{const browser=await chromium.launch({...(process.env.CHROMIUM_PATH ? {executablePath:process.env.CHROMIUM_PATH} : {}),headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});try{
const ctx=await browser.newContext({viewport:{width:393,height:852},serviceWorkers:'block',reducedMotion:'reduce',colorScheme:'light'});
let versionCode=17,available=true,snoozed=false,opened=0,reads=0,loginAt=0,session=null,revision=0,enabled=true,refreshes=0,restAuth=0;const rpcNames=[],nativeMethods=[],networkAuthCalls=[];
const user={id:actor,aud:'authenticated',role:'authenticated',email:'fixture@example.invalid',app_metadata:{},user_metadata:{display_name:'Fixture member'},created_at:new Date().toISOString(),is_anonymous:false};
function issue(ttl=3600){const exp=Math.floor(Date.now()/1000)+ttl;const token=['eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0',Buffer.from(JSON.stringify({sub:actor,role:'authenticated',exp,jti:'fixture-'+revision})).toString('base64url'),'mock'].join('.');return {access_token:token,user,expires_at:exp,expires_in:ttl,token_type:'bearer'};}
function result(){let rev=++revision, now=Date.now(); return {session,user:session?.user||null,revision:rev,accountAccess:session?{userId:actor,isSuspended:false,suspendedUntil:null,checkedAt:now,expiresAt:now+10000,revision:rev}:null};}
await ctx.exposeBinding('__fixtureNativeRpc',async(_source,request)=>{
const method=request.method;if(method==="bridge/hello")return {ok:true,result:{ready:true}};if(method==="bridge/ui-ready")return {ok:true,result:{}};nativeMethods.push(method);
if(method==='login'){assert.equal(request.args.email,'fixture@example.invalid');assert.equal(request.args.password,'FixturePassword1!');loginAt=Date.now();session=issue();return {ok:true,result:result(),emit:true};}
if(method==='session/get'||method==='getUser')return {ok:true,result:result(),emit:true};
if(method==='refresh'){refreshes++;session=issue();return {ok:true,result:result(),emit:true};}
if(method==='logout'){session=null;enabled=false;return {ok:true,result:result(),emit:true};}
if(method==='update/check')return {ok:true,result:available&&!snoozed?{versionCode,versionName:'1.4.0',sizeBytes:9599395,releaseNotes:['Improved performance']}:null};
if(method==='update/open'){assert.deepEqual(request.args,{versionCode});opened++;return {ok:true,result:{ok:true}};}
if(method==='update/snooze'){assert.deepEqual(request.args,{versionCode});snoozed=true;return {ok:true,result:{ok:true}};}
if(method==='push/status')return {ok:true,result:{available:true,enabled,permission:enabled?'granted':'default',status:enabled?'Device enrolled (fixture)':'Not enrolled (fixture)'}};
if(method==='push/enable'){assert(session,'enable must be signed in');enabled=true;return {ok:true,result:{enabled:true}};}
if(method==='push/disable'){enabled=false;return {ok:true,result:{enabled:false}};}
if(method==='push/settings'||method==='ui/theme')return {ok:true,result:{}};
return {ok:false,error:{message:'Fixture unsupported',status:400}};
});
await ctx.addInitScript(({origin})=>{
localStorage.setItem('hasCompletedOnboarding','true');sessionStorage.setItem('hasSeenSplash','true');localStorage.setItem('theme','light');
Object.defineProperty(crypto,'randomUUID',{value:undefined,configurable:true});
window.__fixtureStaleOffer=()=>{
 const old=new MessageChannel();
 old.port2.onmessage=ev=>{const req=JSON.parse(ev.data);window.__fixtureOldHello=req.method;old.port2.postMessage(JSON.stringify({event:'session',session:null,revision:9000}));};
 old.port2.start();window.postMessage('prangon-native-v2',origin,[old.port1]);
};
window.__fixtureConnect=()=>{
const bad=new MessageChannel();window.postMessage('wrong-token',origin,[bad.port1]);bad.port2.close();
const pair=new MessageChannel();window.__fixtureSend=value=>pair.port2.postMessage(JSON.stringify(value));
pair.port2.onmessage=async ev=>{const req=JSON.parse(ev.data);const reply=await window.__fixtureNativeRpc(req);if(reply.emit)pair.port2.postMessage(JSON.stringify({event:'session',session:reply.result.session,revision:reply.result.revision,accountAccess:reply.result.accountAccess}));pair.port2.postMessage(JSON.stringify({id:req.id,ok:reply.ok,result:reply.result,error:reply.error}));};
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
else if(u.pathname.endsWith('/app_settings')){body=[{setting_key:'maintenance_mode',setting_value:false}];}
else if(u.pathname.endsWith('/profiles')){if(u.searchParams.get('select')==='id,is_suspended,suspended_until'){reads++;await new Promise(r=>setTimeout(r,4000));}const id=u.searchParams.get('id')?.replace('eq.','')||actor;const profile={id,username:id===actor?'fixture':'friend',display_name:id===actor?'Fixture member':'Fixture friend',avatar_url:null,account_type:'public',profile_theme:'default',is_verified:false,is_suspended:false,suspended_until:null,posting_disabled:false,messaging_disabled:false,followers_count:0,following_count:0};body=single?profile:[profile];}
else if(u.pathname.endsWith('/user_settings')){const item={user_id:actor,notifications_enabled:true,email_notifications:true};body=single?item:[item];}
else if(method==='HEAD')return route.fulfill({status:200,headers});
else if(method==='POST'||method==='PATCH'||method==='DELETE')return route.fulfill({status:204,headers});
return route.fulfill({status:200,headers,contentType:'application/json',body:JSON.stringify(body)});
});
const page=await ctx.newPage();const pageErrors=[];page.on('pageerror',e=>{pageErrors.push(e.message);console.log("PAGE ERROR",e.message);});
await page.goto(origin+'/auth',{waitUntil:'domcontentloaded'});
await page.waitForFunction(()=>window.__prangonNativeBridgeReady===true);
await page.evaluate(()=>window.__fixtureStaleOffer());
await page.waitForFunction(()=>window.__fixtureOldHello==='bridge/hello');
await page.waitForTimeout(1500);
assert.equal(await page.getByRole('button',{name:'Sign In',exact:true}).count(),0,'no premature session from unacknowledged port');
await page.evaluate(()=>window.__fixtureConnect());
await page.getByLabel('Email',{exact:true}).fill('fixture@example.invalid');await page.getByLabel('Password',{exact:true}).fill('FixturePassword1!');await page.getByRole('button',{name:'Sign In',exact:true}).click();
await page.waitForURL(origin+'/',{timeout:30000});await page.waitForFunction(()=>!document.body.textContent.includes('Unable to check account access'));
await page.getByText(/What's on your mind/i).first().waitFor({timeout:6000}).catch(()=>{});assert.equal(reads,0,'fresh native proof avoids duplicate account-access request');assert(Date.now()-loginAt<8000);console.log('PASS fresh authoritative snapshot skipped slow profile request');assert(session);assert(nativeMethods.includes('login'));assert.equal(nativeMethods.filter(x=>x==='login').length,1);
const notice=page.getByRole('dialog').filter({hasText:'Prangon update available'});await notice.waitFor({timeout:15000});assert(await notice.getByText('Improved performance').isVisible());assert.equal(opened,0);await notice.getByRole('button',{name:'Later',exact:true}).click();assert.equal(await notice.count(),0);await page.waitForTimeout(400);assert(snoozed);console.log('PASS exact Home update notice, no download before explicit button, Later persisted');
const navigatePath=async url=>page.evaluate(p=>{history.pushState({},'',p);window.dispatchEvent(new PopStateEvent('popstate'));},url);await navigatePath('/messages');await page.waitForTimeout(2500);assert.equal(await notice.count(),0);await navigatePath('/');await page.waitForTimeout(3000);assert.equal(await notice.count(),0,'native snooze hides after route return');snoozed=false;versionCode=18;await navigatePath('/messages');await navigatePath('/');await notice.waitFor({timeout:15000});await notice.getByRole('button',{name:'Download update'}).click();await page.waitForTimeout(500);assert.equal(opened,1);assert(snoozed);assert.equal(await notice.count(),0);console.log('PASS newer update only, correct version passed to explicit native download, no arbitrary URL');await ctx.close();
}catch(e){console.error('fixture failure',e.message);const pages=browser.contexts()[0]?.pages();if(pages?.[0])console.error('BODY:',(await pages[0].locator('body').innerText().catch(()=>'' )).slice(0,1000));throw e;}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1)});
