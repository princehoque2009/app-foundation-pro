import { RefObject, useEffect, useRef } from "react";

/** Mark only rows actually visible for a short reading interval in the active
 * foreground tab. Never infer that opening the inbox read offscreen rows. */
export function useViewedNotifications(root:RefObject<HTMLDivElement>,owner:string|undefined,unreadIds:string[],tab:string,commit:(owner:string,ids:string[])=>Promise<unknown>){
  const actor=useRef(owner);actor.current=owner;
  const commitRef=useRef(commit);commitRef.current=commit;
  const state=useRef({owner,seen:new Set<string>(),inFlight:new Set<string>()});
  if(state.current.owner!==owner)state.current={owner,seen:new Set(),inFlight:new Set()};
  const send=(ids:string[])=>{
    const current=state.current;if(!owner||actor.current!==owner||current.owner!==owner)return;
    const selected=[...new Set(ids)].filter(id=>!current.seen.has(id)&&!current.inFlight.has(id));if(!selected.length)return;
    selected.forEach(id=>current.inFlight.add(id));
    void commitRef.current(owner,selected).then(()=>{if(state.current===current)selected.forEach(id=>current.seen.add(id));}).catch(()=>{/* Next genuine view may retry; no repeated background spam. */}).finally(()=>selected.forEach(id=>current.inFlight.delete(id)));
  };
  const sendRef=useRef(send);sendRef.current=send;
  const idsKey=unreadIds.join(",");
  useEffect(()=>{
    const container=root.current;if(!container||!owner||typeof IntersectionObserver!=="function")return;
    const allowed=new Set(unreadIds),visible=new Map<string,HTMLElement>(),dwell=new Map<string,ReturnType<typeof setTimeout>>(),pending=new Set<string>();let flushTimer:ReturnType<typeof setTimeout>|undefined;
    const foreground=()=>document.visibilityState==="visible"&&document.hasFocus()&&actor.current===owner;
    const genuinelyVisible=(el:HTMLElement)=>{
      if(!foreground()||!container.contains(el)||!el.isConnected||el.closest('[hidden],[aria-hidden="true"]'))return false;
      const r=el.getBoundingClientRect();const h=Math.max(0,Math.min(r.bottom,window.innerHeight)-Math.max(r.top,0)),w=Math.max(0,Math.min(r.right,window.innerWidth)-Math.max(r.left,0));
      return r.width>0&&r.height>0&&w>=r.width*.6&&h>=Math.min(r.height*.6,window.innerHeight*.6);
    };
    const cancel=(id:string)=>{const timer=dwell.get(id);if(timer!==undefined)clearTimeout(timer);dwell.delete(id);pending.delete(id);};
    const flush=()=>{flushTimer=undefined;if(!foreground()){pending.clear();return;}const ids=[...pending].filter(id=>{const el=visible.get(id);return !!el&&genuinelyVisible(el);});pending.clear();sendRef.current(ids);};
    const observeRead=(id:string,el:HTMLElement)=>{
      const current=state.current;if(!allowed.has(id)||current.seen.has(id)||current.inFlight.has(id)||dwell.has(id)||!genuinelyVisible(el))return;
      dwell.set(id,setTimeout(()=>{dwell.delete(id);if(!genuinelyVisible(el)||visible.get(id)!==el)return;pending.add(id);if(flushTimer===undefined)flushTimer=setTimeout(flush,90);},450));
    };
    const observer=new IntersectionObserver(entries=>{for(const entry of entries){const el=entry.target as HTMLElement,id=el.dataset.notificationId;if(!id||!allowed.has(id))continue;
      if(entry.isIntersecting&&entry.intersectionRatio>=.6&&genuinelyVisible(el)){visible.set(id,el);observeRead(id,el);}else{visible.delete(id);cancel(id);}
    }},{threshold:[0,.6,1]});
    const rows=[...container.querySelectorAll<HTMLElement>("[data-notification-id][data-unread='true']")];rows.forEach(el=>{if(allowed.has(el.dataset.notificationId??""))observer.observe(el);});
    const reset=()=>{for(const id of dwell.keys())cancel(id);pending.clear();if(flushTimer!==undefined){clearTimeout(flushTimer);flushTimer=undefined;}visible.clear();observer.disconnect();if(foreground())rows.forEach(el=>observer.observe(el));};
    document.addEventListener("visibilitychange",reset);window.addEventListener("focus",reset);window.addEventListener("blur",reset);
    return()=>{observer.disconnect();for(const timer of dwell.values())clearTimeout(timer);if(flushTimer!==undefined)clearTimeout(flushTimer);pending.clear();document.removeEventListener("visibilitychange",reset);window.removeEventListener("focus",reset);window.removeEventListener("blur",reset);};
  },[root,owner,idsKey,tab]);
  return (id:string)=>{if(owner&&unreadIds.includes(id))send([id]);};
}
