import { useQuery } from "@tanstack/react-query";
export type MusicTrack = {id:string;title:string;artist:string;category:string;durationMs:number;file:string;color?:string};
export type StoryMusic = {id:string;offsetMs:number;volume:number};
const VALID_ID=/^[a-z0-9][a-z0-9_-]{0,63}$/;
const FILE=/^[a-zA-Z0-9][a-zA-Z0-9._-]{0,119}\.mp3$/i;
const PREFIX="prangon-music:";
export function normalizeCatalog(raw:unknown):MusicTrack[]{
  if(!Array.isArray(raw))return [];
  const seen=new Set<string>();
  return raw.flatMap((x):MusicTrack[]=>{
    if(!x||typeof x!=="object"||typeof x.id!=="string"||!VALID_ID.test(x.id)||seen.has(x.id)||typeof x.file!=="string"||!FILE.test(x.file)||typeof x.title!=="string"||typeof x.artist!=="string"||typeof x.category!=="string"||!Number.isFinite(x.durationMs)||x.durationMs<1000||x.durationMs>3600000)return [];
    seen.add(x.id);
    return [{id:x.id,title:x.title.slice(0,100),artist:x.artist.slice(0,100),category:x.category.slice(0,50),file:x.file,durationMs:Math.round(x.durationMs),color:typeof x.color==="string"&&/^#[a-f0-9]{6}$/i.test(x.color)?x.color:undefined}];
  });
}
export function useMusicCatalog(){return useQuery({queryKey:["prangon-original-music"],queryFn:async()=>{const result=await fetch("/music/catalog.json",{credentials:"same-origin"});if(!result.ok)throw new Error("Music unavailable");return normalizeCatalog(await result.json());},staleTime:60*60*1000,retry:1});}
export const trackUrl=(track:MusicTrack)=>"/music/"+encodeURIComponent(track.file);
export const musicRef=(id:string)=>VALID_ID.test(id)?PREFIX+id:"";
export const noteMusicId=(ref?:string|null)=>ref?.startsWith(PREFIX)&&VALID_ID.test(ref.slice(PREFIX.length))?ref.slice(PREFIX.length):null;
export const noteMusicLabel=(ref:string|null|undefined,catalog:MusicTrack[]|undefined)=>{if(!ref?.trim())return "";const id=noteMusicId(ref);return id?(catalog?.find(t=>t.id===id)?.title||"Original music"):ref.startsWith(PREFIX)?"Music unavailable":ref;};
export function normalizeStoryMusic(value:unknown):StoryMusic|null{
  if(!value||typeof value!=="object")return null;
  const x=value as Partial<StoryMusic>;
  return typeof x.id==="string"&&VALID_ID.test(x.id)&&typeof x.offsetMs==="number"&&Number.isFinite(x.offsetMs)&&x.offsetMs>=0&&x.offsetMs<=3600000&&typeof x.volume==="number"&&Number.isFinite(x.volume)&&x.volume>=0&&x.volume<=1?{id:x.id,offsetMs:Math.round(x.offsetMs),volume:x.volume}:null;
}
export function clampClip(track:MusicTrack,music:StoryMusic,clipMs:number):StoryMusic{return {...music,offsetMs:Math.max(0,Math.min(music.offsetMs,Math.max(0,track.durationMs-clipMs)))};}
export function fmtMusicTime(ms:number){const s=Math.max(0,Math.floor(ms/1000));return Math.floor(s/60)+":"+String(s%60).padStart(2,"0");}
