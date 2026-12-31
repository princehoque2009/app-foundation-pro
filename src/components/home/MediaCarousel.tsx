import { useRef, useState } from "react";
import { useCloseFriendsMedia } from "@/hooks/useCloseFriendsMedia";
import { cn } from "@/lib/utils";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { Button } from "@/components/ui/button";
import { PrangonVideoPlayer } from "@/components/video/PrangonVideoPlayer";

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

export const MediaCarousel = ({ media, onDoubleClick, className, priority = false }: MediaCarouselProps) => {
  const [currentIndex, setCurrentIndex] = useState(0);
  const [isImageLoaded, setIsImageLoaded] = useState(false);
  const pointerStartX = useRef<number | null>(null);

  const resolved = useCloseFriendsMedia(media?.[currentIndex]?.media_url);
  if (!media || media.length === 0 || !media[currentIndex]) return null;

  const currentMedia = media[currentIndex];
  const hasMultiple = media.length > 1;

  const goToPrevious = (e: React.MouseEvent) => {
    e.stopPropagation();
    setCurrentIndex((prev) => (prev === 0 ? media.length - 1 : prev - 1));
    setIsImageLoaded(false);
  };

  const goToNext = (e: React.MouseEvent) => {
    e.stopPropagation();
    setCurrentIndex((prev) => (prev === media.length - 1 ? 0 : prev + 1));
    setIsImageLoaded(false);
  };

  const handleSwipe = (direction: "left" | "right") => {
    if (direction === "left" && currentIndex < media.length - 1) {
      setCurrentIndex(currentIndex + 1);
      setIsImageLoaded(false);
    } else if (direction === "right" && currentIndex > 0) {
      setCurrentIndex(currentIndex - 1);
      setIsImageLoaded(false);
    }
  };

  const handlePointerDown = (event: React.PointerEvent<HTMLDivElement>) => {
    if (event.pointerType === "mouse" && event.button !== 0) return;
    pointerStartX.current = event.clientX;
  };

  const handlePointerUp = (event: React.PointerEvent<HTMLDivElement>) => {
    const startX = pointerStartX.current;
    pointerStartX.current = null;
    if (startX === null) return;
    const deltaX = event.clientX - startX;
    if (deltaX < -48) handleSwipe("left");
    else if (deltaX > 48) handleSwipe("right");
  };

  return (
    <div
      className={cn(
        "prangon-media-carousel relative w-full min-w-0 max-w-full overflow-hidden cursor-pointer group",
        className
      )}
      onDoubleClick={onDoubleClick}
      onPointerDown={handlePointerDown}
      onPointerUp={handlePointerUp}
      onPointerCancel={() => { pointerStartX.current = null; }}
    >
      <div className="w-full min-w-0 max-w-full [touch-action:pan-y]">
          {resolved.loading ? <div className="prangon-post-placeholder shimmer" /> : resolved.unavailable ? <div className="py-16 text-center text-sm text-muted-foreground">Private media unavailable.</div> : currentMedia.media_type === "video" ? (
            <PrangonVideoPlayer
              src={resolved.url || ""}
              className="prangon-post-video w-full"
              compact
            />
          ) : (
            <>
              {!isImageLoaded && (
                <div className="prangon-post-placeholder w-full shimmer" />
              )}
              <img
                src={resolved.url || ""}
                alt={`Post media ${currentIndex + 1}`}
                className={cn(
                  "prangon-post-image w-full object-contain transition-opacity duration-200 pointer-events-none select-none",
                  isImageLoaded ? "opacity-100" : "opacity-0 h-0"
                )}
                loading={priority && currentIndex === 0 ? "eager" : currentIndex === 0 ? "lazy" : "eager"}
                decoding="async"
                fetchPriority={priority && currentIndex === 0 ? "high" : currentIndex === 0 ? "low" : "auto"}
                onLoad={() => setIsImageLoaded(true)}
                onError={() => setIsImageLoaded(true)}
                draggable={false}
                onContextMenu={(e) => e.preventDefault()}
              />
            </>
          )}
      </div>

      {/* Navigation Arrows */}
      {hasMultiple && (
        <>
          <Button
            variant="secondary"
            size="icon"
            className={cn(
              "absolute left-2 top-1/2 -translate-y-1/2 h-11 w-11 rounded-full bg-background/80 backdrop-blur-sm opacity-90 md:opacity-0 md:group-hover:opacity-100 focus-visible:opacity-100 transition-opacity",
              currentIndex === 0 && "hidden"
            )}
            aria-label="Previous media"
            onClick={goToPrevious}
          >
            <ChevronLeft className="h-4 w-4" />
          </Button>
          
          <Button
            variant="secondary"
            size="icon"
            className={cn(
              "absolute right-2 top-1/2 -translate-y-1/2 h-11 w-11 rounded-full bg-background/80 backdrop-blur-sm opacity-90 md:opacity-0 md:group-hover:opacity-100 focus-visible:opacity-100 transition-opacity",
              currentIndex === media.length - 1 && "hidden"
            )}
            aria-label="Next media"
            onClick={goToNext}
          >
            <ChevronRight className="h-4 w-4" />
          </Button>
        </>
      )}

      {/* Dots Indicator */}
      {hasMultiple && (
        <div className="absolute bottom-3 left-1/2 -translate-x-1/2 flex gap-1.5">
          {media.map((_, index) => (
            <button
              key={index}
              aria-label={`View media ${index + 1}`}
              aria-current={index === currentIndex ? "true" : undefined}
              className={cn(
                "w-1.5 h-1.5 rounded-full transition-all",
                index === currentIndex
                  ? "bg-white w-3"
                  : "bg-white/50 hover:bg-white/75"
              )}
              onClick={(e) => {
                e.stopPropagation();
                if (index !== currentIndex) {
                  setCurrentIndex(index);
                  setIsImageLoaded(false);
                }
              }}
            />
          ))}
        </div>
      )}

      {/* Counter Badge */}
      {hasMultiple && (
        <div className="absolute top-3 right-3 bg-background/80 backdrop-blur-sm rounded-full px-2 py-0.5">
          <span className="text-xs font-medium">
            {currentIndex + 1}/{media.length}
          </span>
        </div>
      )}
    </div>
  );
};