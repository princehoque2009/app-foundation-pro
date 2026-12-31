import { useEffect, useState, type CSSProperties, type PointerEvent } from "react";

export const STORY_FONTS = [
  { id: "modern", label: "Modern", font: "'Work Sans', sans-serif", weight: 700 },
  { id: "serif", label: "Serif", font: "'Lora', serif", weight: 600 },
  { id: "mono", label: "Mono", font: "'Inconsolata', monospace", weight: 700 },
  { id: "handwritten", label: "Script", font: "cursive", weight: 400 },
];
export const STORY_FILTERS = [
  { id: "none", label: "Original", css: "" },
  { id: "warm", label: "Warm", css: "brightness(1.1) saturate(1.3) sepia(0.15)" },
  { id: "cool", label: "Cool", css: "brightness(1.05) saturate(0.9) hue-rotate(15deg)" },
  { id: "vintage", label: "Vintage", css: "sepia(0.4) contrast(1.1) brightness(0.95)" },
  { id: "dramatic", label: "Drama", css: "contrast(1.4) saturate(1.2) brightness(0.9)" },
  { id: "fade", label: "Fade", css: "contrast(0.85) brightness(1.1) saturate(0.8)" },
  { id: "bw", label: "B&W", css: "grayscale(1) contrast(1.2)" },
  { id: "vivid", label: "Vivid", css: "saturate(1.6) contrast(1.1)" },
];
export interface TextElement { id: string; text: string; x: number; y: number; color: string; bgColor: string | null; fontStyle: string; fontSize: number; bold: boolean; italic: boolean }
export interface StickerElement { id: string; type: "emoji" | "poll" | "question" | "countdown" | "mention" | "location"; x: number; y: number; scale: number; data: any }
export interface DrawingPath { points: { x: number; y: number }[]; color: string; width: number }
export interface StoryEdits { texts: TextElement[]; stickers: StickerElement[]; drawings: DrawingPath[]; filter: string }
export const EMPTY_EDITS: StoryEdits = { texts: [], stickers: [], drawings: [], filter: "none" };
export const storyFilter = (id: string) => STORY_FILTERS.find(f => f.id === id)?.css || "";
export const storyFont = (id: string) => STORY_FONTS.find(f => f.id === id) || STORY_FONTS[0];

function Countdown({ endTime }: { endTime?: string }) {
  const [now,setNow]=useState(Date.now());
  useEffect(()=>{const timer=window.setInterval(()=>setNow(Date.now()),1000);return()=>window.clearInterval(timer)},[]);
  const seconds=Math.max(0,Math.floor(((endTime ? Date.parse(endTime) : now)-now)/1000));
  if(!Number.isFinite(seconds))return <span>00:00:00</span>;
  return <span>{[Math.floor(seconds/3600),Math.floor(seconds/60)%60,seconds%60].map(n=>String(n).padStart(2,"0")).join(":")}</span>;
}

export function StoryLayers({ edits, currentPath, selected, onPointerDown, onSelect, onRemove }: {
  edits: StoryEdits; currentPath?: DrawingPath | null; selected?: string | null;
  onPointerDown?: (e: PointerEvent<HTMLDivElement>, type: "text" | "sticker", id: string, x: number, y: number) => void;
  onSelect?: (type: "text" | "sticker", id: string) => void;
  onRemove?: (type: "text" | "sticker", id: string) => void;
}) {
  const position = (x: number, y: number, scale = 1): CSSProperties => ({ left: `${x}%`, top: `${y}%`, transform: `translate(-50%, -50%) scale(${scale})` });
  const items = [...edits.texts.map(text => ({ ...text, kind: "text" as const })), ...edits.stickers.map(sticker => ({ ...sticker, kind: "sticker" as const }))];
  return <div className="psc-layers" aria-label="Story overlays">
    <svg className="psc-drawings" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
      {[...edits.drawings, ...(currentPath ? [currentPath] : [])].map((path, i) => <polyline key={i} points={path.points.map(p => `${p.x},${p.y}`).join(" ")} fill="none" stroke={path.color} strokeWidth={path.width / 10} strokeLinecap="round" strokeLinejoin="round" />)}
    </svg>
    {items.map(item => <div key={item.id} data-overlay-id={item.id} className={`psc-layer ${onPointerDown ? "psc-layer-editable" : ""} ${selected === item.id ? "psc-layer-selected" : ""}`}
      style={position(item.x, item.y, item.kind === "sticker" ? item.scale || 1 : 1)}
      onPointerDown={e => onPointerDown?.(e, item.kind, item.id, item.x, item.y)}
      tabIndex={onSelect ? 0 : undefined}
      role={onSelect ? "button" : undefined}
      aria-label={onSelect ? `Select ${item.kind === "text" ? item.text : item.type} overlay` : undefined}
      onKeyDown={e => { if (onSelect && (e.key === "Enter" || e.key === " ")) { e.preventDefault(); onSelect(item.kind, item.id); } }}>
      {item.kind === "text" ? <p className="psc-text-overlay" style={{ color: item.color, backgroundColor: item.bgColor || "transparent", fontFamily: storyFont(item.fontStyle).font, fontWeight: item.bold ? storyFont(item.fontStyle).weight : 400, fontStyle: item.italic ? "italic" : "normal", fontSize: `${item.fontSize}px` }}>{item.text}</p> :
        item.type === "emoji" ? <span className="psc-emoji-overlay">{item.data?.emoji}</span> :
        item.type === "poll" || item.type === "question" || item.type === "countdown" ? <div className={`psc-sticker-overlay psc-sticker-${item.type}`}>
          <strong>{item.type === "countdown" ? item.data?.label || "Countdown" : item.data?.question}</strong>
          {item.type === "poll" ? (item.data?.options || []).map((opt: string, i: number) => <span key={i}>{opt}</span>) : item.type === "question" ? <span>Type your answer…</span> : <Countdown endTime={item.data?.endTime}/>}
        </div> : null}
      {onRemove && selected === item.id && <button className="psc-remove-layer" aria-label="Remove selected overlay" onPointerDown={e => e.stopPropagation()} onClick={e => { e.stopPropagation(); onRemove(item.kind, item.id); }}>×</button>}
    </div>)}
  </div>;
}
export function StoryMedia({ src, mediaType, edits = EMPTY_EDITS, controls = false }: { src: string; mediaType: "image" | "video"; edits?: StoryEdits; controls?: boolean }) {
  return <>
    {mediaType === "image" ? <img className="psc-media" src={src} alt="Story preview" draggable={false} style={{ filter: storyFilter(edits.filter) }} /> :
      <video className="psc-media" src={src} muted={!controls} controls={controls} autoPlay={!controls} loop={!controls} playsInline preload="metadata" style={{ filter: storyFilter(edits.filter) }} />}
    <StoryLayers edits={edits} />
  </>;
}
