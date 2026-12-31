import { Lock, Loader2 } from "lucide-react";
import { useCloseFriendsMedia } from "@/hooks/useCloseFriendsMedia";
import type { ImgHTMLAttributes, VideoHTMLAttributes } from "react";
import { cn } from "@/lib/utils";

export function CloseFriendsImage({ src, className, ...props }: ImgHTMLAttributes<HTMLImageElement>) {
  const media = useCloseFriendsMedia(src);
  if (media.loading || media.unavailable) return <span className={cn("grid place-items-center bg-muted text-muted-foreground", className)} aria-label={media.loading ? "Loading private image" : "Private image unavailable"}>{media.loading ? <Loader2 size={18} className="animate-spin" /> : <Lock size={18} />}</span>;
  return <img src={media.url} className={className} {...props} />;
}

export function CloseFriendsVideo({ src, className, ...props }: VideoHTMLAttributes<HTMLVideoElement>) {
  const media = useCloseFriendsMedia(src);
  if (media.loading || media.unavailable) return <span className={cn("grid place-items-center bg-muted text-muted-foreground", className)} aria-label={media.loading ? "Loading private video" : "Private video unavailable"}>{media.loading ? <Loader2 size={18} className="animate-spin" /> : <Lock size={18} />}</span>;
  return <video src={media.url} className={className} {...props} />;
}
