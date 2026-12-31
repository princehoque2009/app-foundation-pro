import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';
import {MessageChannel} from 'node:worker_threads';
const noticeId='11111111-1111-4111-8111-111111111111', msg='22222222-2222-4222-8222-222222222222',conv='33333333-3333-4333-8333-333333333333';
const origin='https://fixture.invalid', exact='/messages?conversation='+conv+'&message='+msg;
let callbacks={},opened=[],displayed=[],requests=[],pageMode='none',likeResult=true;
const client={url:origin+'/messages',visibilityState:'visible',postMessage(req,ports){
 requests.push(req); ports[0].postMessage(req.type==='prangon-message-preview'?{ok:pageMode==='preview',title:'Synthetic sender',body:'Synthetic exact preview',url:exact}:{ok:likeResult});
 ports[0].close();
 },async navigate(path){opened.push(path);return this},async focus(){}};
const self={location:{origin},addEventListener(type,fn){callbacks[type]=fn},skipWaiting(){},clients:{claim(){},async matchAll(){return pageMode==='none'?[]:[client]},async openWindow(path){opened.push(path)}},
 registration:{async showNotification(title,options){displayed.push({title,...options})}}};
vm.runInNewContext(fs.readFileSync('public/sw.js','utf8'),{self,Notification:{maxActions:2},URL,MessageChannel,setTimeout,clearTimeout,Date});
async function push(payload){let p;callbacks.push({data:{json:()=>payload},waitUntil(v){p=v}});await p;return displayed.at(-1)}
async function click(n,action){let p;callbacks.notificationclick({notification:{data:n.data,close(){}},action,waitUntil(v){p=v}});await p}
let n=await push({type:'message',title:'DO NOT SHOW',body:'DO NOT SHOW',notificationId:noticeId,url:exact,tag:noticeId});
assert.equal(n.title,'New message');assert.equal(n.body,'Open Prangon to read your new message.');assert.equal(requests.length,0);assert.equal(n.actions[0].action,'reply-message');
await click(n,'reply-message');assert.equal(opened.at(-1),exact+'&reply=1');
pageMode='preview';n=await push({type:'message',notificationId:noticeId,url:exact});assert.equal(n.body,'Synthetic exact preview');assert.equal(n.actions.length,2);assert.equal(requests[0].notificationId,noticeId);
assert.equal(Object.keys(n.data).includes('body'),false);const before=opened.length;await click(n,'like-message');assert.equal(opened.length,before);assert.equal(requests.at(-1).type,'prangon-message-like');
pageMode='none';await click(n,'like-message');assert.equal(opened.at(-1),exact);
n=await push({type:'message',notificationId:noticeId,url:'https://evil.invalid/' });await click(n,'reply-message');assert.equal(opened.at(-1),'/notifications');
n=await push({type:'incoming_call',url:'/messages?call='+msg,expiresAt:Date.now()-10});assert.equal(n.title,'Missed call');await click(n,'');assert.equal(opened.at(-1),'/messages');
console.log('PASS worker generic closed-tab alert, opt-in foreground exact, no private notification data, idempotent action bridge, safe exact Reply fallback, expired call + external URL guard');
