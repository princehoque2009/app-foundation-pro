import { Seo } from "@/components/seo/Seo";
import { ReelCard } from "@/components/reels/ReelCard";
import { usePosts } from "@/hooks/usePosts";
import { Loader2, ArrowLeft, ChevronUp, ChevronDown, Video } from "lucide-react";
import { useRef, useEffect, useState, useCallback } from "react";
import { useNavigate } from "react-router-dom";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { useRoles } from "@/contexts/RolesContext";
import "@/components/reels/Reels.css";

const Reels = () => {
  const { data: reels, isLoading, isError, refetch } = usePosts(true);
  const [activeIndex, setActiveIndex] = useState(0);
  const containerRef = useRef<HTMLDivElement>(null);
  const navigate = useNavigate();
  const { settings } = useAppSettings();
  const { isAdmin } = useRoles();
  const canCreate = isAdmin || settings.posting_enabled !== false;
  const count = reels?.length ?? 0;

  const goTo = useCallback((index: number) => {
    const container = containerRef.current;
    if (!container || count === 0) return;
    const target = Math.max(0, Math.min(count - 1, index));
    container.scrollTo({ top: target * container.clientHeight, behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "instant" : "smooth" });
  }, [count]);

  const handleScroll = useCallback(() => {
    const container = containerRef.current;
    if (!container || !container.clientHeight) return;
    const index = Math.min(Math.max(0, count - 1), Math.round(container.scrollTop / container.clientHeight));
    setActiveIndex((previous) => previous === index ? previous : index);
  }, [count]);

  useEffect(() => {
    if (activeIndex >= count && count > 0) setActiveIndex(count - 1);
  }, [count, activeIndex]);

  // Arrow/page keys navigate visible reels; don't steal keyboard input from comments/dialogs.
  useEffect(() => {
    const listener = (event: KeyboardEvent) => {
      if (event.defaultPrevented || document.querySelector('[role="dialog"]') ||
          (event.target instanceof HTMLElement && event.target.closest("input,textarea,[contenteditable=true],button,a"))) return;
      if (["ArrowDown", "PageDown", "ArrowUp", "PageUp"].includes(event.key)) {
        event.preventDefault();
        goTo(activeIndex + (event.key === "ArrowDown" || event.key === "PageDown" ? 1 : -1));
      }
    };
    window.addEventListener("keydown", listener);
    return () => window.removeEventListener("keydown", listener);
  }, [activeIndex, goTo]);

  return (
    <div className="reels-screen">
      <Seo title="Reels on Prangon — Short-Form Video Feed" description="Watch and create short-form vertical videos on Prangon Reels." path="/reels" />
      <header className="reels-chrome">
        <button onClick={() => navigate("/")} aria-label="Back to home" className="reels-icon"><ArrowLeft size={22} /></button>
        <h1>Reels</h1>
        {canCreate ? <button onClick={() => navigate("/create")} aria-label="Create a reel" className="reels-icon"><Video size={22} /></button> : <span className="reels-icon-spacer" aria-hidden="true" />}
      </header>
      <div ref={containerRef} onScroll={handleScroll} className="reels-scroll scrollbar-hide" aria-label="Reels video feed">
        {isLoading ? (
          <div className="reels-status" role="status"><Loader2 className="h-7 w-7 animate-spin text-primary" /><span>Loading reels</span></div>
        ) : isError ? (
          <div className="reels-status"><p>Couldn't load reels.</p><button onClick={() => refetch()} className="reels-status-button">Try again</button></div>
        ) : count === 0 ? (
          <div className="reels-status"><Video size={32} /><p>No reels yet.</p>{canCreate && <button onClick={() => navigate("/create")} className="reels-status-button">Create a reel</button>}</div>
        ) : reels?.map((reel, index) => (
          <ReelCard
            key={reel.id}
            id={reel.id}
            authorId={reel.user_id}
            author={{ name: reel.profiles?.display_name || reel.profiles?.username || "Unknown", username: reel.profiles?.username || "unknown", avatar: reel.profiles?.avatar_url || undefined, profileTheme:reel.profiles?.profile_theme, isVerified:!!reel.profiles?.is_verified }}
            visibility={reel.visibility}
            caption={reel.caption || undefined}
            videoUrl={reel.media_url || ""}
            likes={reel.likes_count}
            comments={reel.comments_count}
            timestamp={reel.created_at}
            isInView={index === activeIndex}
            mounted={Math.abs(index - activeIndex) <= 1}
          />
        ))}
      </div>
      {count > 1 && <div className="reels-desktop-direction" aria-label="Navigate reels">
        <button className="reels-icon" aria-label="Previous reel" disabled={activeIndex === 0} onClick={() => goTo(activeIndex - 1)}><ChevronUp size={24} /></button>
        <span>{activeIndex + 1} / {count}</span>
        <button className="reels-icon" aria-label="Next reel" disabled={activeIndex >= count - 1} onClick={() => goTo(activeIndex + 1)}><ChevronDown size={24} /></button>
      </div>}
    </div>
  );
};

export default Reels;
