import { useCallback, useEffect, useRef, useState } from "react";
import { Music2, Play, Pause } from "lucide-react";
import { fmtMusicTime, trackUrl, type MusicTrack } from "@/lib/originalMusic";
import "./MusicUI.css";

let activeAudio:HTMLAudioElement|null=null;
function activate(audio:HTMLAudioElement){if(activeAudio&&activeAudio!==audio)activeAudio.pause();activeAudio=audio;}
function stop(audio:HTMLAudioElement){audio.pause();if(activeAudio===audio)activeAudio=null;}
export function useClipAudio(track:MusicTrack|undefined,offsetMs=0,volume=1,clipMs=30000){
  const ref=useRef<HTMLAudioElement|null>(null), generation=useRef(0), [playing,setPlaying]=useState(false), [error,setError]=useState(false);
  const key=track?.id+":"+offsetMs+":"+volume+":"+clipMs;
  useEffect(()=>{
    const g=++generation.current;setPlaying(false);setError(false);
    if(!track){ref.current=null;return;}
    const a=new Audio();ref.current=a;a.preload="metadata";a.volume=volume;a.src=trackUrl(track);
    const ended=()=>{stop(a);setPlaying(false)},paused=()=>setPlaying(false),played=()=>setPlaying(true),failed=()=>setError(true);
    const tick=()=>{if(a.currentTime*1000>=offsetMs+clipMs)ended();};
    a.addEventListener("playing",played);a.addEventListener("pause",paused);a.addEventListener("ended",ended);a.addEventListener("error",failed);a.addEventListener("timeupdate",tick);
    const hidden=()=>{if(document.hidden)stop(a)};document.addEventListener("visibilitychange",hidden);
    return ()=>{if(g===generation.current)generation.current++;stop(a);a.removeEventListener("playing",played);a.removeEventListener("pause",paused);a.removeEventListener("ended",ended);a.removeEventListener("error",failed);a.removeEventListener("timeupdate",tick);document.removeEventListener("visibilitychange",hidden);a.removeAttribute("src");a.load();if(ref.current===a)ref.current=null;};
  },[key]);
  const pause=useCallback(()=>{if(ref.current)stop(ref.current);},[]);
  const play=useCallback(async(relativeMs=0)=>{
    const a=ref.current,g=generation.current;if(!a||document.hidden)return false;
    activate(a);setError(false);
    const target=Math.max(0,(offsetMs+relativeMs)/1000);
    // Setting currentTime before metadata can be ignored, particularly for
    // a freshly opened story. Reapply the requested clip once metadata exists.
    const seek=()=>{if(g!==generation.current||ref.current!==a||activeAudio!==a)return;try{a.currentTime=Number.isFinite(a.duration)?Math.min(target,Math.max(0,a.duration-.01)):target;}catch{}};
    const initial=()=>{if(Math.abs(a.currentTime-target)>.2)seek();};
    if(a.readyState>=1)seek();else a.addEventListener("loadedmetadata",seek,{once:true});
    a.addEventListener("canplay",initial,{once:true});
    try{await a.play();if(g!==generation.current||activeAudio!==a){stop(a);return false;}return true;}
    catch{if(g===generation.current)setError(true);return false;}
    finally{a.removeEventListener("loadedmetadata",seek);a.removeEventListener("canplay",initial);}
  },[offsetMs,key]);
  const sync=useCallback((relativeMs:number)=>{const a=ref.current;if(!a)return;if(relativeMs>=clipMs){stop(a);return;}const target=(offsetMs+Math.max(0,relativeMs))/1000;if(a.readyState>=2&&!a.seeking&&Math.abs(a.currentTime-target)>.35){try{a.currentTime=target;}catch{}}},[offsetMs,clipMs]);
  return {playing,error,play,pause,sync};
}
export function MusicClipPlayer({track,offsetMs=0,volume=1,clipMs=15000,label="Preview"}:{track:MusicTrack;offsetMs?:number;volume?:number;clipMs?:number;label?:string}){
  const audio=useClipAudio(track,offsetMs,volume,clipMs);
  return <div className="pmusic-player">
    <div className="pmusic-art" style={{backgroundColor:track.color||undefined}}><Music2 aria-hidden="true"/></div>
    <div className="pmusic-track-copy"><strong>{track.title}</strong><small>{track.artist} · {fmtMusicTime(Math.min(clipMs,track.durationMs-offsetMs))}</small>{audio.error&&<small role="alert">Audio unavailable. Try again.</small>}</div>
    <button type="button" aria-label={audio.playing?`Pause ${track.title}`:`${label} ${track.title}`} className="pmusic-play" onClick={()=>audio.playing?audio.pause():void audio.play()}>{audio.playing?<Pause/>:<Play/>}</button>
  </div>;
}
