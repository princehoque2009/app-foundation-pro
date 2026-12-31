import { NativePushEnrollmentNotice } from "@/components/notifications/NativePushEnrollmentNotice";
import { AndroidAppAnnouncement } from "@/components/announcements/AndroidAppAnnouncement";
import { Seo } from "@/components/seo/Seo";
import { NewYearCard } from "@/components/newyear/NewYearCard";
import { NativeUpdateNotice } from "@/components/home/NativeUpdateNotice";
import { MainLayout } from "@/components/layout/MainLayout";
import { Stories } from "@/components/home/Stories";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { useRoles } from "@/contexts/RolesContext";
import { PostCard } from "@/components/home/PostCard";
import { SuggestedAccounts } from "@/components/home/SuggestedAccounts";
import { usePersonalizedFeed, type FeedMode } from "@/hooks/useFeed";
import { PostSkeleton } from "@/components/ui/Shimmer";
import { SmartFeedAd } from "@/components/ads/SmartFeedAd";
import { Fragment, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Camera, ImagePlus, PenLine, UsersRound } from "lucide-react";

const AD_INTERVAL = 7;

const FEED_TABS: { id: FeedMode; label: string }[] = [
  { id: "foryou", label: "For you" },
  { id: "friends", label: "Friends" },
  { id: "latest", label: "Latest" },
];

/** Latest is the default for everyone; the v2 key drops any pre-existing auto-saved choice. */
const FEED_MODE_KEY = "feed-mode-v2";
const DEFAULT_FEED_MODE: FeedMode = "latest";

const readStoredFeedMode = (): FeedMode => {
  let stored: FeedMode | null = null;
  try { stored = localStorage.getItem(FEED_MODE_KEY) as FeedMode | null; } catch { /* storage may be disabled */ }
  return FEED_TABS.some((tab) => tab.id === stored) ? (stored as FeedMode) : DEFAULT_FEED_MODE;
};

const Home = () => {
  const [mode, setMode] = useState<FeedMode>(readStoredFeedMode);
  useEffect(() => { try { localStorage.setItem(FEED_MODE_KEY, mode); } catch { /* storage may be disabled */ } }, [mode]);
  const { data, isLoading, fetchNextPage, hasNextPage, isFetchingNextPage } = usePersonalizedFeed(mode);
  const { settings } = useAppSettings();
  const { isAdmin } = useRoles();
  const showStories = isAdmin || settings.stories_enabled !== false;
  const sentinelRef = useRef<HTMLDivElement | null>(null);

  const posts = useMemo(() => data?.pages.flatMap((p) => p.posts) ?? [], [data]);

  useEffect(() => {
    const el = sentinelRef.current;
    if (!el || !hasNextPage) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0].isIntersecting && !isFetchingNextPage) fetchNextPage();
      },
      { rootMargin: "600px" }
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  return (
    <MainLayout>
      <NativeUpdateNotice />
      <Seo title="Prangon: Next-Generation Social Networking" description="Share moments, create reels, join private Circles and chat in real time on Prangon" path="/" />
      <div className="prangon-feed-layout">
        <div className="prangon-feed-column">
          <h1 className="sr-only">Home feed</h1>
          <div className="prangon-feed-top">
            <AndroidAppAnnouncement />
            <NativePushEnrollmentNotice />
            <div role="tablist" aria-label="Feed filter" className="prangon-feed-tabs">
              {FEED_TABS.map((tab) => (
                <button key={tab.id} role="tab" aria-selected={mode === tab.id} onClick={() => setMode(tab.id)} className="prangon-feed-tab">
                  {tab.label}
                </button>
              ))}
            </div>
            {showStories && <section className="prangon-stories-panel" aria-label="Stories">
              <h2 className="sr-only">Stories</h2>
              <Stories />
            </section>}
            {(isAdmin || settings.posting_enabled !== false) && (
              <Link to="/create" className="prangon-composer" aria-label="Create a post">
                <PenLine size={20} className="text-muted-foreground shrink-0" />
                <span className="flex-1 min-w-0">What's on your mind?</span>
                <ImagePlus size={22} className="text-primary shrink-0" />
              </Link>
            )}
          </div>
          <NewYearCard canPost={isAdmin || settings.posting_enabled !== false} />
          <div className="prangon-post-list">
          {isLoading ? <div className="space-y-5"><PostSkeleton /><PostSkeleton /><PostSkeleton /></div> : posts.length === 0 ? (
            <div className="prangon-feed-empty"><Camera size={26} aria-hidden="true" /><h3>No posts yet</h3><p>Follow people to see their posts here.</p><Link className="prangon-feed-discover" to="/friends"><UsersRound size={17} /> Discover people</Link></div>
          ) : posts.map((post: any, index: number) => (
            <Fragment key={post.id}>
              <PostCard id={post.id} author={{ name: post.profiles?.display_name || post.profiles?.username || "Unknown", username: post.profiles?.username || "unknown", avatar: post.profiles?.avatar_url || undefined, isVerified: post.profiles?.is_verified ?? false, userId: post.user_id, profileTheme: (post.profiles as any)?.profile_theme || 'default' }} visibility={post.visibility} content={post.caption || ""} image={post.media_type === "image" ? post.media_url || undefined : undefined} video={post.media_type === "video" ? post.media_url || undefined : undefined} mediaItems={post.post_media} likes={post.likes_count} comments={post.comments_count} timestamp={post.created_at} priority={index === 0} />
              {index === 0 && <SmartFeedAd placement="home_feed" className="rounded-2xl overflow-hidden" />}
              {index === 1 && <div className="prangon-feed-suggestions"><SuggestedAccounts /></div>}
              {(index + 1) % AD_INTERVAL === 0 && index < posts.length - 1 && <SmartFeedAd key={`ad-${index}`} placement="home_feed" className="rounded-[28px] overflow-hidden border border-border/50" />}
            </Fragment>
          ))}
          {!isLoading && posts.length < 2 && <div className="prangon-feed-suggestions"><SuggestedAccounts /></div>}
          {!isLoading && posts.length === 0 && <SmartFeedAd placement="home_feed" className="rounded-2xl overflow-hidden" />}
          {isFetchingNextPage && <PostSkeleton />}
          <div ref={sentinelRef} className="h-1" aria-hidden="true" />
          </div>
        </div>
      </div>
    </MainLayout>
  );
};

export default Home;
