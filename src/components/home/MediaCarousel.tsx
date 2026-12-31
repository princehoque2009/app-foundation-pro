import { memo, useCallback, useEffect, useRef, useState, type PointerEvent } from "react";
import { useCloseFriendsMedia } from "@/hooks/useCloseFriendsMedia";
import { cn } from "@/lib/utils";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { PrangonVideoPlayer } from "@/components/video/PrangonVideoPlayer";
import "./MediaCarousel.css";

interface MediaItem {
  id: string;
  media_url: string;
  media_type: string;
  display_order: number;
}

interface MediaCarouselProps {
  media: MediaItem[];
  onDoubleClick?: () => void;
  className?: string;
  priority?: boolean;
}

// Only mounted near the viewport. Private paths are resolved by the existing
// account-keyed query; never preload a private marker as a public URL.
const Photo = memo(function Photo({ url, index, multi, priority }: { url: string; index: number; multi: boolean; priority: boolean }) {
  const resolved = useCloseFriendsMedia(url);
  const [failedUrl, setFailedUrl] = useState<string>();
  const [readyUrl, setReadyUrl] = useState<string>();
  if (resolved.unavailable || (resolved.url && failedUrl === resolved.url))
    return <div className="prangon-carousel-status">Photo unavailable.</div>;
  if (!resolved.url) return <div className="prangon-carousel-status" aria-label="Loading photo" />;
  return <div className={multi ? "prangon-carousel-photo-wrap" : "prangon-carousel-single-photo"}>
    {!multi && readyUrl !== resolved.url && <div className="prangon-post-placeholder" />}
    <img
    src={resolved.url}
    alt={`Post media ${index + 1}`}
    className={multi ? "prangon-carousel-photo" : cn("prangon-post-image",readyUrl !== resolved.url && "h-0 opacity-0")}
    loading={multi || priority ? "eager" : "lazy"}
    decoding="async"
    fetchPriority={priority ? "high" : "auto"}
    onLoad={multi ? undefined : () => setReadyUrl(resolved.url)}
    onError={() => setFailedUrl(resolved.url)}
    draggable={false}
    /></div>;
});

const Slide = memo(function Slide({ item, index, close, active, multi, priority = false }: {
  item: MediaItem; index: number; close: boolean; active: boolean; multi: boolean; priority?: boolean;
}) {
  // Nearby photos decode once and remain mounted during a swipe; only the
  // active video is mounted, preventing adjacent video downloads/autoplay.
  if (!close) return null;
  if (item.media_type === "video") {
    return active ? <PrangonVideoPlayer src={item.media_url} className="prangon-post-video w-full" compact /> : null;
  }
  return <Photo url={item.media_url} index={index} multi={multi} priority={priority} />;
});

export const MediaCarousel = memo(function MediaCarousel({ media, onDoubleClick, className, priority = false }: MediaCarouselProps) {
  const [currentIndex, setCurrentIndex] = useState(0);
  const [near, setNear] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const frame = useRef(0);
  const index = Math.min(currentIndex, Math.max(0, media.length - 1));
  const activeIndex = useRef(index);
  const target = useRef<number | null>(null);
  const mouseDrag = useRef<{ x: number; left: number; id: number; moved: boolean } | null>(null);
  const multi = media.length > 1;
  const identity = media.map(m => m.id).join("|");

  useEffect(() => {
    const root = rootRef.current;
    if (!root) return;
    if (!("IntersectionObserver" in window)) { setNear(true); return; }
    const observer = new IntersectionObserver(([entry]) => setNear(entry.isIntersecting), { rootMargin: "240px 0px" });
    observer.observe(root);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    activeIndex.current = 0;
    target.current = null;
    setCurrentIndex(0);
    if (viewportRef.current) viewportRef.current.scrollLeft = 0;
  }, [identity]);

  useEffect(() => () => cancelAnimationFrame(frame.current), []);

  useEffect(() => {
    const viewport = viewportRef.current;
    if (!viewport || !multi || !("ResizeObserver" in window)) return;
    const observer = new ResizeObserver(() => {
      viewport.scrollLeft = activeIndex.current * viewport.clientWidth;
    });
    observer.observe(viewport);
    return () => observer.disconnect();
  }, [multi]);

  const syncScroll = useCallback(() => {
    if (frame.current) return;
    frame.current = requestAnimationFrame(() => {
      frame.current = 0;
      const viewport = viewportRef.current;
      if (!viewport?.clientWidth) return;
      const next = Math.max(0, Math.min(media.length - 1, Math.round(viewport.scrollLeft / viewport.clientWidth)));
      if (next !== activeIndex.current) {
        activeIndex.current = next;
        setCurrentIndex(next);
      }
      if (target.current === next) target.current = null;
    });
  }, [media.length]);

  const go = useCallback((next: number) => {
    const viewport = viewportRef.current;
    if (!viewport || next < 0 || next >= media.length) return;
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const adjacent = Math.abs(next - activeIndex.current) <= 1;
    target.current = next;
    // Jumping several pages must not download every intervening full-size photo.
    if (!adjacent || reduced) {
      activeIndex.current = next;
      setCurrentIndex(next);
    }
    viewport.scrollTo({ left: next * viewport.clientWidth, behavior: adjacent && !reduced ? "smooth" : "instant" as ScrollBehavior });
  }, [media.length]);

  // Native touch and trackpad scrolling need no JS. Mouse users may also
  // grab an image and drag, without involving React in each pointer movement.
  const pointerDown = (e: PointerEvent<HTMLDivElement>) => {
    target.current = null;
    if (e.pointerType !== "mouse" || e.button !== 0 || (e.target as HTMLElement).closest("button,video,input,[role=slider],.prangon-post-video")) return;
    mouseDrag.current = {x:e.clientX,left:e.currentTarget.scrollLeft,id:e.pointerId,moved:false};
  };
  const pointerMove = (e: PointerEvent<HTMLDivElement>) => {
    const drag = mouseDrag.current;
    if (!drag || e.pointerId !== drag.id) return;
    if (!(e.buttons & 1)) { mouseDrag.current = null; e.currentTarget.style.scrollSnapType = ""; return; }
    if (!drag.moved && Math.abs(e.clientX - drag.x) < 8) return;
    if (!drag.moved) {
      drag.moved = true;
      e.currentTarget.setPointerCapture(e.pointerId);
      e.currentTarget.style.scrollSnapType = "none";
    }
    e.currentTarget.scrollLeft = drag.left - (e.clientX - drag.x);
  };
  const pointerEnd = (e: PointerEvent<HTMLDivElement>) => {
    const drag = mouseDrag.current;
    mouseDrag.current = null;
    if (!drag?.moved) return;
    const viewport = e.currentTarget;
    viewport.style.scrollSnapType = "";
    const next = Math.max(0,Math.min(media.length-1,Math.round(viewport.scrollLeft/viewport.clientWidth)));
    go(next);
  };

  if (!media.length) return null;
  return <div ref={rootRef}
    className={cn("prangon-media-carousel relative w-full min-w-0 max-w-full overflow-hidden group", className)}
    onDoubleClick={onDoubleClick}
    aria-label={multi ? "Post media gallery" : undefined}
    role={multi ? "region" : undefined}
    onKeyDown={e => {
      if (!multi || e.target !== viewportRef.current) return;
      const prev = target.current ?? activeIndex.current;
      const next = e.key === "ArrowRight" ? prev + 1 : e.key === "ArrowLeft" ? prev - 1 : e.key === "Home" ? 0 : e.key === "End" ? media.length - 1 : null;
      if (next !== null) { e.preventDefault(); go(next); }
    }}
  >
    {multi ? <>
      <div ref={viewportRef} className="prangon-carousel-track" tabIndex={0}
        aria-label="Swipe or use arrow keys to change media" onScroll={syncScroll}
        onPointerDown={pointerDown} onPointerMove={pointerMove} onPointerUp={pointerEnd} onPointerCancel={pointerEnd}>
        {media.map((item, i) => <div className="prangon-carousel-slide" key={item.id}
          role="group" aria-label={`Media ${i + 1} of ${media.length}`} aria-hidden={index !== i}>
          <Slide item={item} index={i} active={index === i} close={(near && Math.abs(i - index) <= 1) || (priority && i === 0 && index === 0)} priority={priority && i === 0} multi />
        </div>)}
      </div>
      {index > 0 && <button type="button" className="prangon-carousel-arrow prangon-carousel-prev"
        aria-label="Previous media" onClick={e => { e.stopPropagation(); go((target.current ?? index) - 1); }}><ChevronLeft size={22}/></button>}
      {index < media.length - 1 && <button type="button" className="prangon-carousel-arrow prangon-carousel-next"
        aria-label="Next media" onClick={e => { e.stopPropagation(); go((target.current ?? index) + 1); }}><ChevronRight size={22}/></button>}
      <div className="prangon-carousel-dots" aria-label="Choose media">
        {media.map((item, i) => <button type="button" key={item.id} aria-label={`View media ${i + 1}`} aria-current={i === index ? "true" : undefined}
          onClick={e => { e.stopPropagation(); go(i); }}><span /></button>)}
      </div>
      <span className="prangon-carousel-count" aria-live="polite">{index + 1}/{media.length}</span>
    </> : <div className="prangon-carousel-single">
      <Slide item={media[0]} index={0} active close multi={false} priority={priority} />
    </div>}
  </div>;
});
