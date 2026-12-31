import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { useState, useEffect, useRef } from "react";
import { usePostReactions, useToggleReaction } from "@/hooks/usePostReactions";
import { formatDistanceToNow } from "date-fns";
import { CommentsDialog } from "./CommentsDialog";
import { ReactionBreakdownDialog } from "./ReactionBreakdownDialog";
import { useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { PostMenu } from "./PostMenu";
import { EditPostDialog } from "./EditPostDialog";
import { toast } from "@/hooks/use-toast";
import { cn } from "@/lib/utils";
import { useCloseFriendsMedia } from "@/hooks/useCloseFriendsMedia";
import { isCloseFriendsMedia } from "@/lib/closeFriendsMedia";
import { motion, AnimatePresence } from "framer-motion";
import { VerifiedBadge } from "@/components/ui/VerifiedBadge";
import { useSavedPosts, useIsPostSaved } from "@/hooks/useSavedPosts";
import { UserRoleBadges } from "@/components/ui/RoleBadge";
import { useUserRoles } from "@/hooks/useUserRoles";
import { MediaCarousel } from "./MediaCarousel";
import { PostMedia } from "@/hooks/usePosts";
import { useActiveEffects } from "@/hooks/useActiveEffects";
import { PrangonVideoPlayer } from "@/components/video/PrangonVideoPlayer";
import { RenderMentions } from "@/components/ui/RenderMentions";
import { useRecordPostView } from "@/hooks/usePostViews";
import { ReactionTrayButton } from "./ReactionTrayButton";
import { getReactionMeta } from "@/hooks/usePostReactions";
import { MessageCircle, Share2, Bookmark, Star } from "lucide-react";

interface PostCardProps {
  id: string;
  author: {
    name: string;
    avatar?: string;
    username: string;
    isVerified?: boolean;
    userId?: string;
    profileTheme?: string | null;
  };
  content: string;
  image?: string;
  video?: string;
  mediaItems?: PostMedia[];
  likes: number;
  comments: number;
  timestamp: string;
  visibility?: string | null;
}

export const PostCard = ({ id, author, content, image, video, mediaItems, likes, comments, timestamp, visibility }: PostCardProps) => {
  const resolvedImage = useCloseFriendsMedia(image);
  const resolvedVideo = useCloseFriendsMedia(video);
  const isCloseFriends = visibility === "close_friends" || isCloseFriendsMedia(image) || isCloseFriendsMedia(video);
  const [showComments, setShowComments] = useState(false);
  const [showEditDialog, setShowEditDialog] = useState(false);
  const [showHeartAnimation, setShowHeartAnimation] = useState(false);
  const [showReactionBreakdown, setShowReactionBreakdown] = useState(false);
  const [captionExpanded, setCaptionExpanded] = useState(false);
  const [captionClipped, setCaptionClipped] = useState(false);
  const captionRef = useRef<HTMLParagraphElement>(null);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const { data: userRoles } = useUserRoles({ userId: author.userId });
  const { effects: authorEffects } = useActiveEffects(author.userId);
  const [isImageLoaded, setIsImageLoaded] = useState(false);

  const { data: reactionData } = usePostReactions(id);
  const toggleReaction = useToggleReaction(id);
  const { savePost, unsavePost } = useSavedPosts();
  const { data: isSaved } = useIsPostSaved(id);
  const recordView = useRecordPostView();

  useEffect(() => {
    recordView.mutate(id);
  }, [id]);

  useEffect(() => {
    const element = captionRef.current;
    if (!element || captionExpanded) return;
    const measure = () => setCaptionClipped(element.scrollHeight > element.clientHeight + 1);
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [content, captionExpanded]);

  const isLiked = !!reactionData?.myReaction;
  const myReaction = (reactionData?.myReaction as any) || null;

  // Verified theme logic - only verified + theme != default
  const theme = (author.profileTheme as any) || 'default';
  const isGold = author.isVerified && theme === 'yellow';
  const isPlatinum = author.isVerified && theme === 'mono';
  const isNitro = author.isVerified && theme === 'nitro';

  const handleReact = (key: any) => {
    if (key && !myReaction) {
      setShowHeartAnimation(true);
      setTimeout(() => setShowHeartAnimation(false), 800);
    }
    toggleReaction.mutate({ reaction: key, currentReaction: myReaction });
  };

  const handleDoubleTap = () => {
    if (!isLiked) {
      setShowHeartAnimation(true);
      setTimeout(() => setShowHeartAnimation(false), 800);
      toggleReaction.mutate({ reaction: "love" as any, currentReaction: myReaction });
    }
  };

  const handleProfileClick = () => {
    if (author.userId) navigate(`/profile/${author.userId}`);
  };

  const handleDelete = async () => {
    if (!confirm("Are you sure you want to delete this post?")) return;
    try {
      const { error } = await supabase.from("posts").delete().eq("id", id);
      if (error) throw error;
      queryClient.invalidateQueries({ queryKey: ["posts"] });
      queryClient.invalidateQueries({ queryKey: ["user-posts"] });
      toast({ title: "Post deleted", description: "Your post has been deleted successfully" });
    } catch (error) {
      toast({ title: "Error", description: "Failed to delete post.", variant: "destructive" });
    }
  };

  const handleEdit = () => setShowEditDialog(true);

  const handleShare = async () => {
    const postUrl = `${window.location.origin}/post/${id}`;
    if (navigator.share) {
      try { await navigator.share({ title: 'Check out this post on Prangon', text: content, url: postUrl }); } catch {}
    } else {
      await navigator.clipboard.writeText(postUrl);
      toast({ title: "Link copied", description: "Post link copied to clipboard" });
    }
  };

  const likeCount = reactionData?.totalCount || likes;
  const compactCount = (value: number) => new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 }).format(value);

  return (
    <>
      <article className={cn(
        "prangon-post group relative w-full min-w-0 max-w-full rounded-[26px] border bg-card transition-shadow duration-200 animate-fade-in overflow-hidden",
        // Default
        !isGold && !isPlatinum && !isNitro && "border-border/60 hover:border-border/80",
        // Gold - subtle premium NO GLOW
        isGold && "border-amber-200/60 dark:border-amber-800/30 bg-card hover:border-amber-300/50",
        // Platinum - cool chrome NO GLOW
        isPlatinum && "border-zinc-300/50 dark:border-zinc-700/50 bg-card hover:border-zinc-400/50",
        // Nitro - mono + animated white ring vibe, simple no heavy glow
        isNitro && "border-zinc-800/50 dark:border-white/15 bg-card dark:bg-zinc-900/50 hover:border-zinc-700 dark:hover:border-white/20 shadow-[0_0_0_1px_rgba(255,255,255,0.05),0_4px_20px_rgba(0,0,0,0.08)] dark:shadow-[0_0_0_1px_rgba(255,255,255,0.08),0_8px_24px_rgba(0,0,0,0.4)]"
      )}>
        {/* Theme accent line removed to keep it clean - only avatar + name shows theme */}

        {/* Header */}
        <div className="prangon-post-header flex min-w-0 items-center gap-3 p-4 sm:p-5 pb-3 sm:pb-3">
          <div className="flex items-center gap-3 cursor-pointer group/avatar min-w-0 flex-1 text-left rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" role="button" tabIndex={0} aria-label={`View ${author.name}’s profile`} onKeyDown={(event) => { if (event.key === "Enter" || event.key === " ") { event.preventDefault(); handleProfileClick(); } }} onClick={handleProfileClick}>
            <div className="relative">
              <Avatar className={cn(
                "h-12 w-12 shrink-0 ring-1 transition-all duration-200 group-hover/avatar:scale-[1.03]",
                !isGold && !isPlatinum && !isNitro && "ring-border/50 group-hover/avatar:ring-border",
                isGold && "ring-2 ring-amber-400",
                isPlatinum && "ring-2 ring-zinc-300 dark:ring-zinc-600 shadow-[0_0_0_2px_hsl(var(--background)),0_0_0_4px_black] dark:shadow-[0_0_0_2px_hsl(var(--background)),0_0_0_4px_white]",
                isNitro && "ring-2 ring-white dark:ring-white shadow-[0_0_0_2px_hsl(var(--background)),0_0_0_4px_black] dark:shadow-[0_0_0_2px_hsl(var(--background)),0_0_0_4px_white] nitro-avatar-ring !p-[2px]"
              )}>
                <AvatarImage src={author.avatar || undefined} alt={author.name} className="object-cover" />
                <AvatarFallback className="bg-muted text-muted-foreground"><span className="text-sm font-semibold">{author.name.charAt(0).toUpperCase() || "?"}</span></AvatarFallback>
              </Avatar>
              <div className="absolute -bottom-0.5 -right-0.5 h-3 w-3 rounded-full bg-success border-2 border-card hidden group-hover/avatar:block" />
            </div>
            <div className="min-w-0 flex flex-col gap-0.5">
              <div className="flex min-w-0 max-w-full items-center gap-1.5 flex-wrap">
                <span className={cn(
                  "font-semibold text-[15px] leading-tight min-w-0 max-w-full truncate group-hover/avatar:text-primary transition-colors tracking-tight",
                  authorEffects.hasRainbowName ? "bg-gradient-to-r from-red-500 via-yellow-500 via-green-500 via-blue-500 to-purple-500 bg-clip-text text-transparent" : "",
                  !isGold && !isPlatinum && !isNitro && !authorEffects.hasRainbowName && "text-foreground",
                  isGold && "bg-gradient-to-r from-amber-600 via-yellow-500 to-amber-400 bg-clip-text text-transparent",
                  isPlatinum && "bg-gradient-to-r from-zinc-700 via-zinc-500 to-zinc-300 dark:from-zinc-200 dark:via-white dark:to-zinc-400 bg-clip-text text-transparent",
                  isNitro && "text-zinc-900 dark:text-white"
                )}>{author.name}</span>
                {author.isVerified && <VerifiedBadge size="sm" theme={theme} />}
                {authorEffects.hasCustomBadge && <span className="inline-flex items-center justify-center h-4 w-4 rounded-full bg-gradient-to-r from-violet-500 to-purple-600 text-[8px] text-white font-bold shadow-sm">★</span>}
                {userRoles && userRoles.length > 0 && <UserRoleBadges roles={userRoles as any} size="sm" />}
              </div>
              <div className="flex min-w-0 flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[12px] text-muted-foreground">
                <span className="min-w-0 truncate max-w-[110px]">@{author.username}</span>
                <span className="h-0.5 w-0.5 rounded-full bg-muted-foreground/40" />
                <span className="text-[11.5px] whitespace-nowrap">{formatDistanceToNow(new Date(timestamp), { addSuffix: true })}</span>
              </div>
            </div>
          </div>
          <PostMenu postId={id} postUserId={author.userId || ""} mediaUrl={resolvedImage.url || resolvedVideo.url} mediaType={video ? "video" : "image"} onEdit={handleEdit} onDelete={handleDelete} onShare={handleShare} />
        </div>

        {isCloseFriends && <div className="px-3 sm:px-5 pb-2"><span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 text-xs font-semibold px-2.5 py-1"><Star size={13} fill="currentColor" /> Close Friends</span></div>}
        {/* Content */}
        {content && (
          <div className="prangon-post-caption min-w-0 px-4 sm:px-5 pb-4">
            <p ref={captionRef} data-expanded={captionExpanded} className="prangon-post-caption-text text-[15px] leading-[1.65] text-foreground/90 tracking-[-0.01em] whitespace-pre-wrap [overflow-wrap:anywhere]">
              <RenderMentions text={content} />
            </p>
            {(captionClipped || captionExpanded) && <button type="button" className="prangon-caption-more" aria-expanded={captionExpanded} onClick={() => setCaptionExpanded(!captionExpanded)}>{captionExpanded ? "Show less" : "Read more"}</button>}
          </div>
        )}

        {/* Media */}
        {mediaItems && mediaItems.length > 0 ? (
          <div className="prangon-post-media relative bg-muted/30 cursor-pointer overflow-hidden select-none border border-border/40" onDoubleClick={handleDoubleTap} onContextMenu={(e) => e.preventDefault()}>
            <MediaCarousel media={mediaItems} onDoubleClick={handleDoubleTap} />
            <AnimatePresence>{showHeartAnimation && <motion.div initial={{ scale: 0, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 1.8, opacity: 0 }} transition={{ duration: 0.5, ease: "easeOut" }} className="absolute inset-0 flex items-center justify-center pointer-events-none z-10"><span className="text-7xl drop-shadow-2xl">{getReactionMeta(myReaction || "love").emoji}</span></motion.div>}</AnimatePresence>
          </div>
        ) : (image || video) && (
          <div className="prangon-post-media relative bg-muted/30 cursor-pointer overflow-hidden select-none border border-border/40" onDoubleClick={handleDoubleTap} onContextMenu={(e) => e.preventDefault()}>
            {image && resolvedImage.url && <>
              {!isImageLoaded && <div className="prangon-post-placeholder w-full shimmer rounded-none" />}
              <img src={resolvedImage.url} alt="Post" className={cn("prangon-post-image w-full object-contain transition-opacity duration-300", isImageLoaded ? "opacity-100" : "opacity-0 h-0")} loading="lazy" onLoad={() => setIsImageLoaded(true)} onError={() => setIsImageLoaded(true)} draggable={false} />
            </>}
            {video && resolvedVideo.url && <PrangonVideoPlayer src={resolvedVideo.url} className="prangon-post-video w-full" compact />}
            {(resolvedImage.loading || resolvedVideo.loading) && <div className="prangon-post-placeholder shimmer" />}
            {(resolvedImage.unavailable || resolvedVideo.unavailable) && <div className="py-16 text-center text-sm text-muted-foreground">Private media is unavailable.</div>}
            <AnimatePresence>{showHeartAnimation && <motion.div initial={{ scale: 0, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 1.8, opacity: 0 }} transition={{ duration: 0.5, ease: "easeOut" }} className="absolute inset-0 flex items-center justify-center pointer-events-none"><span className="text-7xl drop-shadow-2xl">{getReactionMeta(myReaction || "love").emoji}</span></motion.div>}</AnimatePresence>
          </div>
        )}

        {/* Reaction count pill - refined - no theme tint */}
        {likeCount > 0 && (
          <div className="px-4 sm:px-5 pt-3">
            <button onClick={() => setShowReactionBreakdown(true)} aria-label={`${likeCount} reactions`} className="reaction-pill lg-press">
              <span className="flex -space-x-1">
                {Object.entries(reactionData?.counts || {}).filter(([_, c]) => (c as number) > 0).sort((a, b) => (b[1] as number) - (a[1] as number)).slice(0, 3).map(([key]) => <span key={key} className="text-[14px] leading-none drop-shadow-sm">{getReactionMeta(key).emoji}</span>)}
              </span>
              <span className="tabular-nums text-foreground/80">{compactCount(likeCount)}</span>
            </button>
          </div>
        )}

        {/* Action bar - modern pill style */}
        <div className="prangon-post-actions p-2.5 sm:px-4 pt-3">
          <div className="prangon-post-actions-row">
              <ReactionTrayButton currentReaction={myReaction} count={likeCount} onReact={handleReact} disabled={toggleReaction.isPending} />
              <Button variant="ghost" size="sm" className="h-9 gap-1.5 rounded-full px-3 text-muted-foreground hover:text-foreground hover:bg-muted/80 transition-all" aria-label={comments ? `Comments (${comments})` : "Comment"} onClick={() => setShowComments(true)}>
                <MessageCircle className="h-[20px] w-[20px]" strokeWidth={1.75} />
                {comments > 0 && <span className="text-[13px] font-semibold tabular-nums">{compactCount(comments)}</span>}
              </Button>
              <Button variant="ghost" size="sm" className="h-9 rounded-full px-3 text-muted-foreground hover:text-foreground hover:bg-muted/80 transition-all" aria-label="Share post" onClick={handleShare}>
                <Share2 className="h-[19px] w-[19px]" strokeWidth={1.75} />
              </Button>
            <Button variant="ghost" size="sm" className="h-9 w-9 rounded-full hover:bg-muted/80 transition-all" aria-label={isSaved ? "Remove saved post" : "Save post"} aria-pressed={!!isSaved} onClick={() => { if (isSaved) unsavePost.mutate(id); else savePost.mutate(id); }} disabled={savePost.isPending || unsavePost.isPending}>
              <Bookmark className={cn("h-[19px] w-[19px] transition-all", isSaved ? "fill-primary text-primary" : "text-muted-foreground")} strokeWidth={isSaved ? 2 : 1.75} />
            </Button>
          </div>
        </div>
      </article>

      <CommentsDialog postId={id} open={showComments} onOpenChange={setShowComments} />
      <EditPostDialog postId={id} currentCaption={content} currentMediaUrl={resolvedImage.url || resolvedVideo.url} currentMediaType={video ? "video" : image ? "image" : undefined} open={showEditDialog} onOpenChange={setShowEditDialog} />
      <ReactionBreakdownDialog postId={id} open={showReactionBreakdown} onOpenChange={setShowReactionBreakdown} counts={reactionData?.counts || {}} totalCount={reactionData?.totalCount || 0} />
    </>
  );
};
