import { useMemo, useState } from "react";
import { Search, Music2, Check, ArrowLeft } from "lucide-react";
import { clampClip, fmtMusicTime, useMusicCatalog, type MusicTrack, type StoryMusic } from "@/lib/originalMusic";
import { MusicClipPlayer } from "./MusicPlayback";
import "./MusicUI.css";

export function MusicPicker({selected,onSelect,onClose,story=false,clipMs=6000}:{selected?:StoryMusic|null;onSelect:(m:StoryMusic|null)=>void;onClose?:()=>void;story?:boolean;clipMs?:number}){
  const {data:tracks,isPending,isError,refetch}=useMusicCatalog();
  const [search,setSearch]=useState(""),[category,setCategory]=useState("All"),[editing,setEditing]=useState<MusicTrack|null>(null),[offset,setOffset]=useState(0),[volume,setVolume]=useState(.65);
  const categories=useMemo(()=>["All",...new Set((tracks||[]).map(t=>t.category))],[tracks]);
  const visible=(tracks||[]).filter(t=>(category==="All"||t.category===category)&&[t.title,t.artist,t.category].some(v=>v.toLowerCase().includes(search.toLowerCase().trim())));
  function choose(t:MusicTrack){if(!story){onSelect({id:t.id,offsetMs:0,volume:1});return;}setEditing(t);setOffset(selected?.id===t.id?selected.offsetMs:0);setVolume(selected?.id===t.id?selected.volume:.65);}
  const clip=editing?clampClip(editing,{id:editing.id,offsetMs:offset,volume},clipMs):null;
  return <section className="pmusic-picker" aria-label="Original music picker">
    <header><div><strong>{editing?"Choose clip":"Add music"}</strong><p>Original Prangon music</p></div>{onClose&&<button className="pmusic-done" type="button" onClick={onClose}>Done</button>}</header>
    {editing&&clip?<><button type="button" className="pmusic-back" onClick={()=>setEditing(null)}><ArrowLeft/> All tracks</button><MusicClipPlayer track={editing} offsetMs={clip.offsetMs} volume={volume} clipMs={clipMs}/>
      <label className="pmusic-slider">Start at <strong>{fmtMusicTime(clip.offsetMs)}</strong><input type="range" aria-label="Music clip start" min={0} max={Math.max(0,editing.durationMs-clipMs)} step={250} value={clip.offsetMs} onChange={e=>setOffset(Number(e.target.value))}/><small>{fmtMusicTime(clip.offsetMs)} – {fmtMusicTime(Math.min(editing.durationMs,clip.offsetMs+clipMs))}</small></label>
      <label className="pmusic-slider">Music volume <strong>{Math.round(volume*100)}%</strong><input aria-label="Music volume" type="range" min="0" max="1" step=".05" value={volume} onChange={e=>setVolume(Number(e.target.value))}/></label>
      <button type="button" className="pmusic-confirm" onClick={()=>onSelect(clip)}><Check/> Use this clip</button>
    </>:<>
      <label className="pmusic-search"><Search aria-hidden="true"/><input aria-label="Search music" value={search} onChange={e=>setSearch(e.target.value)} placeholder="Search tracks, artists, moods"/></label>
      <div className="pmusic-categories" aria-label="Music categories">{categories.map(c=><button type="button" key={c} aria-pressed={category===c} onClick={()=>setCategory(c)}>{c}</button>)}</div>
      {isPending?<p className="pmusic-status">Loading music…</p>:isError?<p className="pmusic-status" role="alert">Music unavailable. <button type="button" onClick={()=>refetch()}>Retry</button></p>:!visible.length?<p className="pmusic-status">{tracks?.length?"No matching tracks.":"Original music is not available yet."}</p>:<div className="pmusic-list">{visible.map(t=><div className="pmusic-row" key={t.id}><MusicClipPlayer track={t} clipMs={15000}/><button className="pmusic-select" type="button" aria-label={selected?.id===t.id?`Selected ${t.title}`:`Choose ${t.title}`} onClick={()=>choose(t)}>{selected?.id===t.id?<Check/>:"Use"}</button></div>)}</div>}
      {selected&&<button type="button" className="pmusic-remove" onClick={()=>onSelect(null)}>Remove music</button>}
    </>}
  </section>;
}
