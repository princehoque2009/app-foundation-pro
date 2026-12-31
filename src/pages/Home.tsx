import { Seo } from "@/components/seo/Seo";
import { MainLayout } from "@/components/layout/MainLayout";
import { Stories } from "@/components/home/Stories";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { useRoles } from "@/contexts/RolesContext";
import { PostCard } from "@/components/home/PostCard";
import { SuggestedAccounts } from "@/components/home/SuggestedAccounts";
import { usePersonalizedFeed, type FeedMode } from "@/hooks/useFeed";
import { PostSkeleton, StorySkeleton } from "@/components/ui/Shimmer";
import { SmartFeedAd } from "@/components/ads/SmartFeedAd";
import { Fragment, useEffect, useMemo, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link } from "react-router-dom";
import { ArrowUpRight, Bookmark, Camera, ChevronRight, Feather, ImagePlus, Search, UsersRound } from "lucide-react";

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
  const { t } = useTranslation();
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
      <Seo title="Prangon — Next-Generation Social Networking" description="Share moments, create reels, join private Circles and chat in real time on Prangon" path="/" />
      <div className="prangon-feed-layout">
        <div className="prangon-feed-column">
          <div className="prangon-feed-heading">
            <div>
              <p className="prangon-eyebrow"><span /> Your corner of Prangon</p>
              <h1>Home<span>.</span></h1>
              <p className="prangon-feed-subtitle">Catch up on the moments that matter.</p>
            </div>
            <Link to="/create" className="prangon-create-button" aria-label="Create a post"><Feather size={18} /><span>Create</span></Link>
          </div>
          {showStories && <section className="prangon-stories-panel" aria-label="Stories">
            <div className="prangon-section-heading"><h2>Stories</h2><span>Little moments, big memories</span></div>
            {isLoading ? <div className="px-4 pb-4"><StorySkeleton /></div> : <Stories />}
          </section>}
          <Link to="/create" className="prangon-composer" aria-label="Share a moment">
            <span className="prangon-composer-icon"><Feather size={20} /></span>
            <span className="min-w-0 flex-1"><strong>Share a moment</strong><small>What's on your mind?</small></span>
            <ImagePlus size={21} className="text-primary shrink-0" />
          </Link>
          <div className="prangon-feed-suggestions"><SuggestedAccounts /></div>
          <div className="prangon-feed-filter-heading"><h2>Your feed</h2><span>Find your rhythm</span></div>
          <div role="tablist" aria-label="Feed filter" className="prangon-feed-tabs">
            {FEED_TABS.map((tab) => (
              <button key={tab.id} role="tab" aria-selected={mode === tab.id} onClick={() => setMode(tab.id)} className="prangon-feed-tab">
                {tab.label}
              </button>
            ))}
          </div>
          <div className="prangon-post-list">
          <SmartFeedAd placement="home_feed" className="rounded-[20px] overflow-hidden" />
          {isLoading ? <div className="space-y-5"><PostSkeleton /><PostSkeleton /><PostSkeleton /></div> : posts.length === 0 ? (
            <div className="prangon-feed-empty"><span className="prangon-composer-icon"><Camera size={28} /></span><h3>No posts yet</h3><p>{t("home.noPosts")} Follow people to see their moments here.</p><Link className="prangon-create-button" to="/friends"><UsersRound size={17} /> Discover people</Link></div>
          ) : posts.map((post: any, index: number) => (
            <Fragment key={post.id}>
              <PostCard id={post.id} author={{ name: post.profiles?.display_name || post.profiles?.username || "Unknown", username: post.profiles?.username || "unknown", avatar: post.profiles?.avatar_url || undefined, isVerified: post.profiles?.is_verified ?? false, userId: post.user_id, profileTheme: (post.profiles as any)?.profile_theme || 'default' }} content={post.caption || ""} image={post.media_type === "image" ? post.media_url || undefined : undefined} video={post.media_type === "video" ? post.media_url || undefined : undefined} mediaItems={post.post_media} likes={post.likes_count} comments={post.comments_count} timestamp={post.created_at} />
              {(index + 1) % AD_INTERVAL === 0 && index < posts.length - 1 && <SmartFeedAd key={`ad-${index}`} placement="home_feed" className="rounded-[28px] overflow-hidden border border-border/50" />}
            </Fragment>
          ))}
          {isFetchingNextPage && <PostSkeleton />}
          <div ref={sentinelRef} className="h-1" aria-hidden="true" />
          </div>
        </div>
        <aside className="prangon-feed-aside" aria-label="Discover">
          <div className="prangon-discover-card">
            <p className="prangon-eyebrow"><span /> Discover</p>
            <h2>More to explore<span>.</span></h2>
            <p>Find your people, ideas and inspiration.</p>
            {[
              { to: "/search", title: "Explore Prangon", description: "People, posts & tags", icon: Search },
              { to: "/friends", title: "People", description: "Find new connections", icon: UsersRound },
              { to: "/favourites", title: "Saved moments", description: "Your favourites", icon: Bookmark },
            ].map(({to, title, description, icon: Icon}) => (
              <Link to={to} key={to} className="prangon-discover-row">
                <span className="prangon-discover-icon"><Icon size={18} /></span>
                <span className="min-w-0 flex-1"><strong>{title}</strong><small>{description}</small></span>
                <ChevronRight size={15} className="text-muted-foreground" />
              </Link>
            ))}
          </div>
          <div className="prangon-feed-footer"><Link to="/about">About</Link><Link to="/community-standards">Standards</Link><Link to="/help">Help <ArrowUpRight size={12} /></Link><span>Prangon</span></div>
        </aside>
      </div>
    </MainLayout>
  );
};

export default Home;
