import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Heart, MessageCircle, Share2, Bookmark } from "lucide-react";
import { useToggleLike, usePostLikes } from "@/hooks/usePostInteractions";
import { useState, memo, useEffect, useRef } from "react";
import { CommentsDialog } from "../home/CommentsDialog";
import { PostMenu } from "../home/PostMenu";
import { useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { PrangonVideoPlayer } from "@/components/video/PrangonVideoPlayer";
import { RenderMentions } from "@/components/ui/RenderMentions";
import { useSavedPosts, useIsPostSaved } from "@/hooks/useSavedPosts";
import { cn } from "@/lib/utils";

interface ReelCardProps {
  id: string;
  authorId?: string;
  author: { name: string; avatar?: string; username: string };
  caption?: string;
  videoUrl: string;
  likes: number;
  comments: number;
  timestamp: string;
  isInView: boolean;
  mounted?: boolean;
  onInteract?: () => void;
}

const formatCount = (value: number) => new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 }).format(value);
const RailButton = ({ label, count, onClick, active, disabled, children }: {
  label: string; count?: number; onClick?: () => void; active?: boolean; disabled?: boolean; children: React.ReactNode;
}) => (
  <button onClick={onClick} aria-label={count === undefined ? label : `${label} (${count})`} aria-pressed={active} disabled={disabled} className={cn("reels-action", active && "reels-action-active")}>
    <span className="reels-action-icon">{children}</span>
    {count !== undefined && <span>{formatCount(count)}</span>}
  </button>
);

export const ReelCard = memo(({ id, authorId, author, caption, videoUrl, likes, comments, isInView, mounted = true, onInteract }: ReelCardProps) => {
  const [showComments, setShowComments] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const [canExpand, setCanExpand] = useState(false);
  const captionRef = useRef<HTMLParagraphElement>(null);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const { data: likeData } = usePostLikes(id);
  const toggleLike = useToggleLike(id);
  const isLiked = likeData?.isLiked || false;
  const { data: isSaved } = useIsPostSaved(id);
  const { savePost, unsavePost } = useSavedPosts();

  useEffect(() => {
    if (!isInView) setExpanded(false);
  }, [isInView]);

  useEffect(() => {
    if (expanded || !captionRef.current) return;
    const element = captionRef.current;
    const measure = () => setCanExpand(element.scrollHeight > element.clientHeight + 1);
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [caption, expanded, mounted]);

  const handleLike = () => { if (!toggleLike.isPending) toggleLike.mutate(isLiked); };
  const handleShare = async () => {
    const url = `${window.location.origin}/post/${id}`;
    try {
      if (navigator.share) await navigator.share({ title: "Prangon reel", url });
      else {
        await navigator.clipboard.writeText(url);
        toast({ title: "Link copied", description: "Reel link copied to clipboard." });
      }
    } catch (error) {
      if (!(error instanceof DOMException && error.name === "AbortError")) toast({ title: "Couldn't share this reel", variant: "destructive" });
    }
  };

  const handleDelete = async () => {
    if (!confirm("Are you sure you want to delete this reel?")) return;
    try {
      const { error } = await supabase.from("posts").delete().eq("id", id);
      if (error) throw error;
      queryClient.invalidateQueries({ queryKey: ["posts"] });
      toast({ title: "Reel deleted" });
    } catch {
      toast({ title: "Error", description: "Failed to delete reel.", variant: "destructive" });
    }
  };
  const handleEdit = () => toast({ title: "Edit feature", description: "Reel editing will be available soon!" });
  const openProfile = () => { if (authorId) navigate(`/profile/${authorId}`); };

  return (
    <article className="reels-slide" onPointerDown={onInteract} aria-label={`Reel by ${author.name}`}>
      {mounted && <div className="reels-stage">
        <PrangonVideoPlayer src={videoUrl} autoPlay={isInView} isInView={isInView} loop className="absolute inset-0 h-full w-full !rounded-none" compact reel onDoubleTapLike={() => { if (!isLiked) handleLike(); }} />
        <div className="reels-scrim" aria-hidden="true" />
        <div className="reels-caption">
          <button onClick={openProfile} disabled={!authorId} className="reels-author" aria-label={`View ${author.name}'s profile`}>
            <Avatar className="reels-avatar">
              <AvatarImage src={author.avatar} alt="" />
              <AvatarFallback>{author.name.charAt(0).toUpperCase()}</AvatarFallback>
            </Avatar>
            <span className="reels-author-copy"><strong>{author.name}</strong><span>@{author.username}</span></span>
          </button>
          {caption && <div className="reels-caption-body">
            <p ref={captionRef} className={cn(!expanded && "line-clamp-2")}><RenderMentions text={caption} /></p>
            {(canExpand || expanded) && <button className="reels-caption-more" onClick={() => setExpanded(!expanded)} aria-expanded={expanded}>{expanded ? "Less" : "More"}</button>}
          </div>}
        </div>
        <div className="reels-actions">
          <RailButton label={isLiked ? "Unlike" : "Like"} count={likes} onClick={handleLike} active={isLiked} disabled={toggleLike.isPending}><Heart size={25} className={cn(isLiked && "fill-primary text-primary")} /></RailButton>
          <RailButton label="Comments" count={comments} onClick={() => setShowComments(true)}><MessageCircle size={25} /></RailButton>
          <RailButton label="Share" onClick={handleShare}><Share2 size={24} /></RailButton>
          <RailButton label={isSaved ? "Remove saved reel" : "Save reel"} onClick={() => isSaved ? unsavePost.mutate(id) : savePost.mutate(id)} active={!!isSaved} disabled={savePost.isPending || unsavePost.isPending}><Bookmark size={24} className={cn(isSaved && "fill-current")} /></RailButton>
          <div className="reels-menu"><PostMenu postId={id} postUserId={authorId || ""} mediaUrl={videoUrl} mediaType="video" onEdit={handleEdit} onDelete={handleDelete} onShare={handleShare} /></div>
        </div>
      </div>}
      <CommentsDialog postId={id} open={showComments} onOpenChange={setShowComments} />
    </article>
  );
});
ReelCard.displayName = "ReelCard";
