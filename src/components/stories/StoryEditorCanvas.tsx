import { useRef, useState, type PointerEvent } from "react";
import { ArrowLeft, Check, Type, Smile, Paintbrush, Sparkles, Undo2, Redo2, Bold, Italic, Square, X } from "lucide-react";
import { EMPTY_EDITS, STORY_FILTERS, STORY_FONTS, StoryLayers, storyFilter, type DrawingPath, type StoryEdits } from "./StoryMedia";
export type { TextElement, StickerElement, DrawingPath } from "./StoryMedia";

const COLORS = ["#FFFFFF", "#000000", "#FF4F5A", "#FF9500", "#FFCC00", "#34C759", "#007AFF", "#AF52DE", "#FF2D55"];
const EMOJIS = ["😂", "❤️", "🔥", "✨", "🎉", "💯", "🥰", "😎", "🤩", "💀", "👀", "🙌"];
type Tool = "none" | "text" | "stickers" | "draw" | "filters";
const tools = [{ id: "text", icon: Type, label: "Text" }, { id: "stickers", icon: Smile, label: "Stickers" }, { id: "draw", icon: Paintbrush, label: "Draw" }, { id: "filters", icon: Sparkles, label: "Filters" }] as const;

interface Props { mediaSrc: string; mediaType: "image" | "video"; initialEdits?: StoryEdits | null; onSave: (data: StoryEdits) => void; onCancel: () => void }
const uid = () => crypto.randomUUID();

export function StoryEditorCanvas({ mediaSrc, mediaType, initialEdits, onSave, onCancel }: Props) {
  const [edits, setEdits] = useState<StoryEdits>(() => initialEdits || EMPTY_EDITS);
  const [tool, setTool] = useState<Tool>("none");
  const [selected, setSelected] = useState<string | null>(null);
  const [text, setText] = useState("");
  const [textColor, setTextColor] = useState("#FFFFFF");
  const [textBg, setTextBg] = useState(false), [bold, setBold] = useState(true), [italic, setItalic] = useState(false);
  const [font, setFont] = useState("modern");
  const [fontSize, setFontSize] = useState(24);
  const [drawColor, setDrawColor] = useState("#FFFFFF"), [drawWidth, setDrawWidth] = useState(4);
  const [undo, setUndo] = useState<DrawingPath[][]>([]), [redo, setRedo] = useState<DrawingPath[][]>([]);
  const [path, setPath] = useState<DrawingPath | null>(null);
  const drawing = useRef<DrawingPath | null>(null);
  const drag = useRef<{ kind: "text" | "sticker"; id: string; x: number; y: number; originX: number; originY: number } | null>(null);
  const frame = useRef<HTMLDivElement>(null);
  const [stickerTab, setStickerTab] = useState<"emoji" | "interactive">("emoji");
  const [pollQuestion, setPollQuestion] = useState(""), [pollOptions, setPollOptions] = useState(["", ""]);
  const [question, setQuestion] = useState("");
  function relative(e: PointerEvent) { const r = frame.current!.getBoundingClientRect(); return { x: Math.max(0, Math.min(100, (e.clientX-r.left)/r.width*100)), y: Math.max(0, Math.min(100, (e.clientY-r.top)/r.height*100)) }; }
  function start(e: PointerEvent<HTMLDivElement>) {
    if (e.button !== 0 || tool !== "draw") { if (e.target === e.currentTarget) setSelected(null); return; }
    e.preventDefault(); frame.current?.setPointerCapture(e.pointerId);
    const next = { points: [relative(e)], color: drawColor, width: drawWidth };
    drawing.current = next; setPath(next); setSelected(null);
  }
  function move(e: PointerEvent<HTMLDivElement>) {
    if (drawing.current) { const next = { ...drawing.current, points: [...drawing.current.points, relative(e)] }; drawing.current = next; setPath(next); }
    else if (drag.current) {
      const d = drag.current, pos = relative(e);
      const x = Math.max(5, Math.min(95,d.originX+pos.x-d.x)), y = Math.max(5,Math.min(95,d.originY+pos.y-d.y));
      setEdits(prev => d.kind === "text" ? {...prev,texts:prev.texts.map(t=>t.id===d.id?{...t,x,y}:t)} : {...prev,stickers:prev.stickers.map(s=>s.id===d.id?{...s,x,y}:s)});
    }
  }
  function end() {
    if (drawing.current) {
      const finished = drawing.current; drawing.current = null; setPath(null);
      if (finished.points.length > 1) { setUndo(prev=>[...prev,edits.drawings]); setRedo([]); setEdits(prev=>({...prev,drawings:[...prev.drawings,finished]})); }
    }
    drag.current = null;
  }
  function selectOverlay(kind: "text" | "sticker", id: string) {
    setSelected(id);
    if (kind === "text") { const t = edits.texts.find(t=>t.id===id); if (t) { setText(t.text); setTextColor(t.color); setTextBg(!!t.bgColor); setBold(t.bold); setItalic(t.italic); setFont(t.fontStyle); setFontSize(t.fontSize); } }
  }
  function dragStart(e: PointerEvent<HTMLDivElement>, kind: "text" | "sticker", id: string, x: number, y: number) {
    if (tool==="draw") return;
    e.stopPropagation(); frame.current?.setPointerCapture(e.pointerId); selectOverlay(kind,id);
    const point = relative(e); drag.current={kind,id,x:point.x,y:point.y,originX:x,originY:y};
  }
  function withText(): StoryEdits {
    if (!text.trim()) return edits;
    const exist = edits.texts.find(t=>t.id===selected);
    const t={id:exist?.id||uid(),text:text.trim(),x:exist?.x??50,y:exist?.y??50,color:textColor,bgColor:textBg?"rgba(0,0,0,.65)":null,fontStyle:font,fontSize,bold,italic};
    return {...edits,texts:exist?edits.texts.map(e=>e.id===t.id?t:e):[...edits.texts,t]};
  }
  function addText() { if (!text.trim()) return; const next=withText(); setEdits(next); setSelected(null); setText(""); setTool("none"); }
  function addSticker(type: "emoji"|"poll"|"question"|"countdown", data: any) {
    const id = uid(); setEdits(prev=>({...prev,stickers:[...prev.stickers,{id,type,data,x:50,y:50,scale:1}]})); setSelected(id); setTool("none");
  }
  function remove(kind: "text" | "sticker", id: string) { setEdits(prev=>kind==="text"?{...prev,texts:prev.texts.filter(t=>t.id!==id)}:{...prev,stickers:prev.stickers.filter(s=>s.id!==id)}); setSelected(null); setText(""); }
  function chooseTool(id: Tool) {
    if (tool === id) { setTool("none"); return; }
    if (id === "text") { if (selected && edits.texts.some(t=>t.id===selected)) selectOverlay("text",selected); else { setText(""); setSelected(null); } }
    setTool(id);
  }
  const palette = (color: string, change: (color: string)=>void) => <div className="psc-colors">{COLORS.map(c=><button key={c} type="button" aria-label={`Color ${c}`} aria-pressed={c===color} onClick={()=>change(c)}><i style={{backgroundColor:c}}/></button>)}</div>;
  return <section className="psc-editor" aria-label="Story editor">
    <header className="psc-header"><button className="psc-icon" aria-label="Back to media" onClick={onCancel}><ArrowLeft/></button><div><strong>Edit story</strong><span>Make it yours</span></div><button className="psc-primary psc-done" onClick={()=>onSave(tool==="text"&&text.trim()?withText():edits)}><Check/> Next</button></header>
    <div className="psc-editor-stage">
      <div className="psc-frame psc-editor-frame" ref={frame} data-testid="story-editor-frame" onPointerDown={start} onPointerMove={move} onPointerUp={end} onPointerCancel={end}>
        {mediaType==="image"?<img src={mediaSrc} alt="Story media" className="psc-media" draggable={false} style={{filter:storyFilter(edits.filter)}}/>:<video src={mediaSrc} className="psc-media" autoPlay loop muted playsInline style={{filter:storyFilter(edits.filter)}}/>}
        <StoryLayers edits={edits} currentPath={path} selected={tool==="draw"?null:selected} onPointerDown={dragStart} onSelect={selectOverlay} onRemove={remove}/>
      </div>
      <div className="psc-toolrail" role="toolbar" aria-label="Editing tools">
        {tools.map(({id,icon:Icon,label})=><button key={id} aria-label={label} aria-pressed={tool===id} className="psc-tool" onClick={()=>chooseTool(id)}><Icon/><span>{label}</span></button>)}
      </div>
      {tool==="none"&&<span className="psc-stage-hint">Tap a tool to edit • drag overlays to move</span>}
    </div>
    {tool!=="none"&&<div className="psc-toolsheet">
      <div className="psc-sheet-head"><strong>{tools.find(t=>t.id===tool)?.label}</strong><button className="psc-icon" aria-label="Close tools" onClick={()=>setTool("none")}><X/></button></div>
      {tool==="text"&&<div className="psc-tool-content">
        {edits.texts.some(t=>t.id===selected)&&<button className="psc-secondary" onClick={()=>{setSelected(null);setText("")}}>+ New text</button>}
        <div className="psc-text-entry"><textarea autoFocus aria-label="Story text" value={text} maxLength={500} placeholder="Write something…" onChange={e=>setText(e.target.value)} rows={2}/><button className="psc-primary" disabled={!text.trim()} onClick={addText}>{edits.texts.some(t=>t.id===selected)?"Update":"Add"}</button></div>
        <div className="psc-fonts">{STORY_FONTS.map(f=><button key={f.id} aria-pressed={font===f.id} style={{fontFamily:f.font}} onClick={()=>setFont(f.id)}>{f.label}</button>)}</div>
        <div className="psc-format"><button aria-label="Bold" aria-pressed={bold} onClick={()=>setBold(!bold)}><Bold/></button><button aria-label="Italic" aria-pressed={italic} onClick={()=>setItalic(!italic)}><Italic/></button><button aria-label="Text background" aria-pressed={textBg} onClick={()=>setTextBg(!textBg)}><Square/></button><label>Size <input type="range" min={14} max={48} value={fontSize} onChange={e=>setFontSize(Number(e.target.value))}/></label></div>{palette(textColor,setTextColor)}
      </div>}
      {tool==="stickers"&&<div className="psc-tool-content">
        <div className="psc-tabs"><button aria-pressed={stickerTab==="emoji"} onClick={()=>setStickerTab("emoji")}>Emoji</button><button aria-pressed={stickerTab==="interactive"} onClick={()=>setStickerTab("interactive")}>Polls & questions</button></div>
        {stickerTab==="emoji"?<div className="psc-emojis">{EMOJIS.map(emoji=><button key={emoji} aria-label={`Add ${emoji} sticker`} onClick={()=>addSticker("emoji",{emoji})}>{emoji}</button>)}</div>:<>
          <p>Poll and question cards appear on the story. Responses aren’t collected yet.</p><div className="psc-interactive"><strong>Poll</strong><input aria-label="Poll question" placeholder="Ask a question" value={pollQuestion} onChange={e=>setPollQuestion(e.target.value)}/>{pollOptions.map((opt,i)=><input key={i} aria-label={`Poll option ${i+1}`} value={opt} placeholder={`Option ${i+1}`} onChange={e=>setPollOptions(prev=>prev.map((v,j)=>j===i?e.target.value:v))}/>)}<div className="psc-row">{pollOptions.length<4&&<button className="psc-secondary" onClick={()=>setPollOptions([...pollOptions,""])}>+ Option</button>}<button className="psc-primary" disabled={!pollQuestion.trim()||pollOptions.filter(v=>v.trim()).length<2} onClick={()=>addSticker("poll",{question:pollQuestion.trim(),options:pollOptions.map(v=>v.trim()).filter(Boolean)})}>Add poll</button></div></div>
          <div className="psc-interactive"><strong>Question</strong><input aria-label="Question sticker" placeholder="Ask me anything" value={question} onChange={e=>setQuestion(e.target.value)}/><button className="psc-primary" onClick={()=>addSticker("question",{question:question.trim()||"Ask me a question"})}>Add question</button></div>
          <button className="psc-secondary" onClick={()=>addSticker("countdown",{label:"Countdown",endTime:new Date(Date.now()+86400000).toISOString()})}>Add countdown</button>
        </>}
      </div>}
      {tool==="draw"&&<div className="psc-tool-content"><p>Draw directly on the story.</p><div className="psc-format"><button aria-label="Undo drawing" disabled={!undo.length} onClick={()=>{setRedo(prev=>[...prev,edits.drawings]);setEdits(prev=>({...prev,drawings:undo[undo.length-1]}));setUndo(prev=>prev.slice(0,-1))}}><Undo2/></button><button aria-label="Redo drawing" disabled={!redo.length} onClick={()=>{setUndo(prev=>[...prev,edits.drawings]);setEdits(prev=>({...prev,drawings:redo[redo.length-1]}));setRedo(prev=>prev.slice(0,-1))}}><Redo2/></button><label>Brush <input type="range" min={1} max={20} value={drawWidth} onChange={e=>setDrawWidth(Number(e.target.value))}/></label></div>{palette(drawColor,setDrawColor)}</div>}
      {tool==="filters"&&<div className="psc-filters">{STORY_FILTERS.map(f=><button key={f.id} aria-pressed={edits.filter===f.id} onClick={()=>setEdits(prev=>({...prev,filter:f.id}))}>{mediaType==="image"?<img src={mediaSrc} alt="" style={{filter:f.css}}/>:<video src={mediaSrc} muted preload="metadata" style={{filter:f.css}}/>}<span>{f.label}</span></button>)}</div>}
    </div>}
  </section>;
}
