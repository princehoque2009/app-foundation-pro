import { useEffect, useRef, useState } from "react";
import { Dialog, DialogContent, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { CloseFriendsList } from "@/components/friends/CloseFriendsList";
import { useCloseFriends } from "@/hooks/useCloseFriends";
import { useStories } from "@/hooks/useStories";
import { toast } from "@/hooks/use-toast";
import { ArrowLeft, ArrowRight, Camera, ImagePlus, Video, X, Globe, Users, Lock, Loader2, Plus, Pencil, Trash2, Check, Images, Music2 } from "lucide-react";
import { StoryEditorCanvas } from "./StoryEditorCanvas";
import { StoryMedia, EMPTY_EDITS, type StoryEdits } from "./StoryMedia";
import "./StoryComposer.css";
import { MusicPicker } from "@/components/music/MusicPicker";
import { MusicClipPlayer } from "@/components/music/MusicPlayback";
import { useMusicCatalog, type StoryMusic } from "@/lib/originalMusic";

interface StoryComposerProps { open: boolean; onOpenChange: (open: boolean) => void }
interface Slide { id: string; file: File; preview: string; mediaType: "image" | "video"; editorData: StoryEdits | null; music?: StoryMusic | null; durationMs?: number }
const audiences = [{value:"public",label:"Your story",description:"Public story",icon:Globe},{value:"close_friends",label:"Close Friends",description:"Only people on your private list",icon:Lock}] as const;
type Step = "pick" | "edit" | "preview";
const MAX_SIZE=50*1024*1024;
function validateFile(file: File): Promise<Slide> {
  return new Promise((resolve,reject)=>{
    if (!/^image\//.test(file.type)&&!/^video\//.test(file.type)) {reject(new Error("Select a photo or video."));return;}
    if(file.size>MAX_SIZE){reject(new Error("Each photo or video must be 50 MB or less."));return;}
    const preview=URL.createObjectURL(file),mediaType=file.type.startsWith("image/")?"image":"video";
    let settled=false;
    const fail=(message:string)=>{if(settled)return;settled=true;clearTimeout(timer);URL.revokeObjectURL(preview);reject(new Error(message))};
    const done=(durationMs?:number)=>{if(settled)return;settled=true;clearTimeout(timer);resolve({id:crypto.randomUUID(),file,preview,mediaType,editorData:null,durationMs})};
    const timer=window.setTimeout(()=>fail("Couldn't read this media. Try another file."),10000);
    if(mediaType==="image"){
      const image=new Image();image.onload=()=>done(6000);image.onerror=()=>fail("This image format couldn't be opened.");image.src=preview;
    } else {
      const video=document.createElement("video");video.preload="metadata";
      video.onloadedmetadata=()=>{if(!Number.isFinite(video.duration)||video.duration>30)fail("Videos must be 30 seconds or less.");else done(Math.round(video.duration*1000));video.onloadedmetadata=null;video.onerror=null;video.removeAttribute("src");video.load()};
      video.onerror=()=>fail("This video format couldn't be opened.");video.src=preview;
    }
  });
}
export function StoryComposer({open,onOpenChange}:StoryComposerProps){
  const gallery=useRef<HTMLInputElement>(null),photo=useRef<HTMLInputElement>(null),video=useRef<HTMLInputElement>(null);
  const [musicOpen,setMusicOpen]=useState(false);
  const {data:musicCatalog}=useMusicCatalog();
  const [step,setStep]=useState<Step>("pick"),[slides,setSlides]=useState<Slide[]>([]),[active,setActive]=useState(0);
  const [audience,setAudience]=useState("public"),[audienceOpen,setAudienceOpen]=useState(false);
  const [loading,setLoading]=useState(false),[uploading,setUploading]=useState(false),[uploaded,setUploaded]=useState(0);
  const [dropActive,setDropActive]=useState(false),[manageClose,setManageClose]=useState(false);
  const latestSlides=useRef<Slide[]>([]);latestSlides.current=slides;
  const opening=useRef(open);opening.current=open;
  const operation=useRef(0);
  const {uploadStory}=useStories();
  const { list: closeFriends } = useCloseFriends();
  const slide=slides[active];
  const currentTrack=musicCatalog?.find(t=>t.id===slide?.music?.id);
  const reset=()=>{operation.current++;latestSlides.current.forEach(s=>URL.revokeObjectURL(s.preview));setSlides([]);setActive(0);setStep("pick");setAudience("public");setAudienceOpen(false);setMusicOpen(false);setManageClose(false);setLoading(false);setUploading(false);setUploaded(0)};
  useEffect(()=>{if(!open)return;document.body.classList.add("story-editor-open");return()=>document.body.classList.remove("story-editor-open")},[open]);
  useEffect(()=>()=>{operation.current++;latestSlides.current.forEach(s=>URL.revokeObjectURL(s.preview))},[]);
  const close=()=>{if(uploading)return;reset();onOpenChange(false)};
  async function filesChosen(files:FileList|File[]){
    if(!files.length||loading||uploading)return;
    const currentOperation=++operation.current;setLoading(true);
    const results:Slide[]=[];
    for(const file of Array.from(files)){
      try{results.push(await validateFile(file));}
      catch(err){if(opening.current&&operation.current===currentOperation)toast({title:"Couldn't add media",description:(err as Error).message,variant:"destructive"})}
    }
    if(!opening.current||operation.current!==currentOperation){results.forEach(s=>URL.revokeObjectURL(s.preview));return}
    if(results.length){const count=latestSlides.current.length;setSlides(prev=>[...prev,...results]);setActive(count);setStep("edit")}
    setLoading(false)
  }
  function input(e:React.ChangeEvent<HTMLInputElement>){const files=Array.from(e.currentTarget.files||[]);e.currentTarget.value="";void filesChosen(files)}
  function remove(index:number){
    const target=slides[index];if(!target)return;URL.revokeObjectURL(target.preview);
    const next=slides.filter((_,i)=>i!==index);setSlides(next);setActive(Math.max(0,Math.min(active-(index<active?1:0),next.length-1)));if(!next.length)setStep("pick")
  }
  async function publish(){
    if(!slides.length||uploading)return;
    if (audience === "close_friends" && (closeFriends.isLoading || closeFriends.isError)) {toast({title:"Close Friends list unavailable",description:"Try again before sharing.",variant:"destructive"});return;}
    setUploading(true);setUploaded(0);let done=0;
    try{for(const item of slides){await uploadStory.mutateAsync({file:item.file,visibility:audience,editorData:item.editorData,music:item.music});done++;setUploaded(done)}
      toast({title:`${slides.length===1?"Story":"Stories"} shared!`});reset();onOpenChange(false);
    }catch{
      if(done){const successful=slides.slice(0,done);successful.forEach(s=>URL.revokeObjectURL(s.preview));setSlides(slides.slice(done));setActive(0);toast({title:`${done} published. Retry the remaining stories.`})}
      setUploading(false);setUploaded(0)
    }
  }
  return <Dialog open={open} onOpenChange={v=>{if(!v)close();else onOpenChange(v)}}>
    <DialogContent className="prangon-story-composer" onEscapeKeyDown={e=>{if(uploading)e.preventDefault()}} onPointerDownOutside={e=>{e.preventDefault()}}>
      <DialogTitle className="sr-only">Create story</DialogTitle><DialogDescription className="sr-only">Choose media, edit and share a story.</DialogDescription>
      <input data-testid="story-gallery-input" ref={gallery} type="file" accept="image/*,video/*" multiple hidden onChange={input}/>
      <input ref={photo} type="file" accept="image/*" capture="environment" hidden onChange={input}/>
      <input ref={video} type="file" accept="video/*" capture="environment" hidden onChange={input}/>
      {step==="edit"&&slide?<StoryEditorCanvas key={slide.id} mediaSrc={slide.preview} mediaType={slide.mediaType} initialEdits={slide.editorData} onSave={editorData=>{setSlides(prev=>prev.map((s,i)=>i===active?{...s,editorData}:s));setStep("preview")}} onCancel={()=>setStep("preview")}/>:step==="pick"?<section className="psc-picker">
        <header className="psc-header"><button className="psc-icon" aria-label="Close story composer" onClick={close}><X/></button><div><strong>Create story</strong><span>Share a moment</span></div><div className="psc-header-spacer"/></header>
        <main className="psc-picker-main">
          <div className="psc-picker-copy"><p className="psc-kicker">YOUR STORY · 24 HOURS</p><h2>What’s your moment?</h2><p>Pick a photo or video, add your personality, and share.</p></div>
          <button disabled={loading} className={`psc-dropzone ${dropActive?"psc-drop-active":""}`} onClick={()=>gallery.current?.click()} onDragOver={e=>{e.preventDefault();setDropActive(true)}} onDragLeave={()=>setDropActive(false)} onDrop={e=>{e.preventDefault();setDropActive(false);void filesChosen(e.dataTransfer.files)}}>
            <div className="psc-gallery-art" aria-hidden="true"><div className="psc-art-back"><Video/></div><div className="psc-art-front"><Images/></div></div><strong>{loading?"Opening media…":"Choose photos or videos"}</strong><span>Upload multiple or drag and drop</span><span className="psc-picker-cta">{loading?<Loader2 className="animate-spin"/>:<ImagePlus/>} Open gallery <ArrowRight/></span>
          </button>
          <div className="psc-capture-row"><button disabled={loading} onClick={()=>photo.current?.click()}><Camera/><span><strong>Take photo</strong><small>Use your camera</small></span></button><button disabled={loading} onClick={()=>video.current?.click()}><Video/><span><strong>Record video</strong><small>Up to 30 seconds</small></span></button></div>
          <p className="psc-limit">Photos & videos · up to 50 MB each</p>
        </main>
      </section>:<section className="psc-review">
        <header className="psc-header"><button className="psc-icon" aria-label="Close story composer" onClick={close} disabled={uploading}><X/></button><div><strong>Share story</strong><span>{active+1} of {slides.length} {slides.length===1?"slide":"slides"}</span></div><button className="psc-icon" aria-label="Edit current story" disabled={uploading} onClick={()=>setStep("edit")}><Pencil/></button></header>
        <div className="psc-review-stage"><div className="psc-frame" data-testid="story-review-frame">{slide&&<StoryMedia src={slide.preview} mediaType={slide.mediaType} edits={slide.editorData||EMPTY_EDITS} controls/>}</div>
          {uploading&&<div className="psc-upload-overlay" role="status" aria-live="polite"><Loader2 className="animate-spin"/><strong>Sharing your story…</strong><progress value={uploaded} max={slides.length}/><span>{uploaded} of {slides.length} uploaded</span></div>}
        </div>
        <div className="psc-review-bottom">
          <div className="psc-slide-strip" aria-label="Story slides">{slides.map((item,i)=><div className={`psc-slide ${i===active?"psc-slide-active":""}`} key={item.id}><button className="psc-thumbnail" aria-label={`Preview slide ${i+1}`} aria-pressed={i===active} disabled={uploading} onClick={()=>setActive(i)}>{item.mediaType==="image"?<img src={item.preview} alt=""/>:<video muted preload="metadata" src={item.preview}/>}<span>{i+1}</span></button><button className="psc-slide-remove" aria-label={`Remove slide ${i+1}`} disabled={uploading} onClick={()=>remove(i)}><Trash2/></button></div>)}<button className="psc-add-slide" aria-label="Add more photos or videos" disabled={uploading||loading} onClick={()=>gallery.current?.click()}>{loading?<Loader2 className="animate-spin"/>:<Plus/>}<span>Add</span></button></div>
          <div className="pmusic-story-row">{currentTrack&&slide?.music&&<div className="flex-1 min-w-0 text-white">{open&&!musicOpen&&!uploading?<MusicClipPlayer track={currentTrack} offsetMs={slide.music.offsetMs} volume={slide.music.volume} clipMs={slide.durationMs||6000}/>:<span className="pmusic-story-label">{currentTrack.title}</span>}</div>}<button type="button" className="pmusic-story-button" disabled={uploading} aria-label={currentTrack?"Change music":"Add music"} onClick={()=>setMusicOpen(true)}><Music2/> {currentTrack?"Change":"Add music"}</button></div>
          <div className="psc-share-controls">
            <button className="psc-audience" disabled={uploading} aria-expanded={audienceOpen} onClick={()=>setAudienceOpen(!audienceOpen)}>{(()=>{const choice=audiences.find(a=>a.value===audience)!;return <><choice.icon/><span><small>Share with</small><strong>{choice.label}</strong></span></>})()}<ArrowRight/></button>
            <button className="psc-primary psc-share" disabled={uploading||loading||!slides.length} onClick={()=>void publish()}>{uploading?<Loader2 className="animate-spin"/>:<ArrowRight/>} {uploading?"Sharing…":slides.length>1?`Share ${slides.length} stories`:"Share story"}</button>
          </div>
          {audienceOpen&&<div className="psc-audience-options" role="radiogroup" aria-label="Story audience">{audiences.map(({value,label,description,icon:Icon})=><button role="radio" aria-checked={value===audience} key={value} disabled={value === "close_friends" && (closeFriends.isLoading || closeFriends.isError)} onClick={()=>{setAudience(value);setAudienceOpen(false)}}><Icon/><span><strong>{label}</strong><small>{description}</small></span>{value===audience&&<Check/>}</button>)}<button type="button" className="text-emerald-300 text-sm px-3 py-2" onClick={()=>setManageClose(true)}>Manage Close Friends</button></div>}
        </div>
      </section>}
      <Dialog open={musicOpen&&open} onOpenChange={setMusicOpen}>
        <DialogContent className="pmusic-story-dialog">
          <DialogTitle className="sr-only">Add story music</DialogTitle><DialogDescription className="sr-only">Choose an original track and clip.</DialogDescription>
          <MusicPicker story clipMs={slide?.durationMs||6000} selected={slide?.music} onClose={()=>setMusicOpen(false)} onSelect={music=>{setSlides(prev=>prev.map(s=>s.id===slide?.id?{...s,music}:s));setMusicOpen(false)}}/>
        </DialogContent>
      </Dialog>
      <Dialog open={manageClose} onOpenChange={setManageClose}>
        <DialogContent className="max-w-lg max-h-[85dvh] overflow-y-auto z-[200] text-foreground bg-background">
          <DialogTitle>Manage Close Friends</DialogTitle><DialogDescription>Changes apply to your restricted stories and posts.</DialogDescription>
          <CloseFriendsList />
        </DialogContent>
      </Dialog>
    </DialogContent>
  </Dialog>
}
