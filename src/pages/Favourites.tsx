import { useMemo, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { MainLayout } from "@/components/layout/MainLayout";
import { useSavedPosts } from "@/hooks/useSavedPosts";
import { CloseFriendsImage } from "@/components/ui/CloseFriendsMedia";
import { Bookmark, BookmarkMinus, FileText, Image as ImageIcon, Film, Video, Star, Search, X, Loader2, CircleAlert } from "lucide-react";
import { Button } from "@/components/ui/button";
import "@/components/help/UserFeatures.css";

const FILTERS = [["all","All"],["photos","Photos"],["videos","Videos"],["reels","Reels"],["text","Text"]] as const;
type Filter = typeof FILTERS[number][0];
type SavedMedia = { media_url: string | null; media_type: string | null; display_order?: number | null };
type SavedPost = {
  id: string; caption: string | null; visibility?: string | null; is_reel?: boolean | null;
  media_url: string | null; media_type: string | null;
  profiles?: { username?: string | null; display_name?: string | null } | null;
  post_media?: SavedMedia[] | null;
};
type SavedEntry = { id: string; post_id: string; created_at: string | null; posts: SavedPost | null };

function mediaOf(post: SavedPost): SavedMedia[] {
  const items = [...(post.post_media || [])].sort((a,b)=>(a.display_order??0)-(b.display_order??0));
  return items.length ? items : post.media_url ? [{media_url:post.media_url,media_type:post.media_type}] : [];
}
function matchesFilter(post: SavedPost, filter: Filter) {
  if (filter === "all") return true;
  if (filter === "reels") return !!post.is_reel;
  if (post.is_reel) return false;
  const media = mediaOf(post);
  if (filter === "photos") return media.some(item => item.media_type === "image");
  if (filter === "videos") return media.some(item => item.media_type === "video");
  return media.length === 0;
}
function mediaLabel(post: SavedPost) {
  if (post.is_reel) return "Reel";
  const media = mediaOf(post);
  if (!media.length) return "Text post";
  if (media.some(item => item.media_type === "image") && media.some(item => item.media_type === "video")) return "Photos & videos";
  if (media.some(item => item.media_type === "video")) return media.length > 1 ? "Videos" : "Video";
  return media.length > 1 ? "Photos" : "Photo";
}
const normalize = (value: string) => value.normalize("NFKC").toLocaleLowerCase().trim();
const savedDate = (value: string | null) => value && Number.isFinite(Date.parse(value)) ? new Date(value).toLocaleDateString(undefined,{year:"numeric",month:"short",day:"numeric"}) : "Date unavailable";

function SavedRow({ row, onRemove, busy }: { row: SavedEntry; onRemove: (id:string)=>void; busy:boolean }) {
  const post = row.posts;
  if (!post) return null;
  const media = mediaOf(post);
  const image = media.find(item => item.media_type === "image" && item.media_url);
  const Icon = post.is_reel ? Film : media.some(item => item.media_type === "video") ? Video : media.length ? ImageIcon : FileText;
  const author = post.profiles?.display_name || post.profiles?.username || "Member";
  const label = post.caption?.trim() || mediaLabel(post);
  return (
    <article className="prangon-saved-row" data-glass="solid">
      <Link to={`/post/${post.id}`} className="prangon-saved-link" aria-label={`Open saved ${mediaLabel(post).toLowerCase()} by ${author}`}>
        <span className="prangon-saved-thumb">
          {image?.media_url ? <CloseFriendsImage src={image.media_url} loading="lazy" alt="" className="h-full w-full object-cover" /> : <Icon size={24} strokeWidth={1.7} />}
          {media.length > 1 && <span className="prangon-saved-media-count">{media.length}</span>}
        </span>
        <div className="prangon-saved-copy">
          <h2>{label}</h2><p>{author}{post.profiles?.username && post.profiles.username !== author ? ` · @${post.profiles.username}` : ""}</p>
          <div className="prangon-saved-meta"><span>{mediaLabel(post)}</span><span>·</span><span>Saved {savedDate(row.created_at)}</span>{post.visibility==="close_friends" && <span className="prangon-saved-private"><Star size={11} fill="currentColor" />Close Friends</span>}</div>
        </div>
      </Link>
      <button type="button" className="prangon-feature-icon prangon-saved-remove" aria-label={`Remove saved ${mediaLabel(post).toLowerCase()} by ${author}`} title="Remove from saved posts" onClick={()=>onRemove(row.post_id)} disabled={busy}>{busy ? <Loader2 className="animate-spin" size={18} /> : <BookmarkMinus size={20} />}</button>
    </article>
  );
}

const Favourites = () => {
  const { savedPosts, isLoading, isError, isFetching, refetch, unsavePost } = useSavedPosts();
  const navigate = useNavigate();
  const [search,setSearch] = useState("");
  const [filter,setFilter] = useState<Filter>("all");
  const [sort,setSort] = useState<"newest"|"oldest">("newest");
  const entries = (savedPosts as unknown as SavedEntry[]).filter(row=>row.posts);
  const unavailable = savedPosts.length - entries.length;
  const visible = useMemo(() => {
    const q=normalize(search);
    return (savedPosts as unknown as SavedEntry[]).filter(row => {
      const post=row.posts;
      if(!post || !matchesFilter(post,filter))return false;
      return !q || normalize([post.caption,post.profiles?.display_name,post.profiles?.username].filter(Boolean).join(" ")).includes(q);
    }).sort((a,b)=>{
      const ad=Date.parse(a.created_at||"")||0, bd=Date.parse(b.created_at||"")||0;
      return sort==="newest"?bd-ad:ad-bd;
    });
  },[savedPosts,search,filter,sort]);

  return (
    <MainLayout>
      <div className="prangon-saved-page">
        <div className="prangon-feature-heading"><span className="prangon-feature-heading-icon"><Bookmark size={23} /></span><div><h1 className="prangon-feature-title">Saved posts</h1><p>Your favourites, all in one place.</p></div></div>
        <div className="prangon-saved-tools">
          <div className="prangon-feature-search"><Search size={19} aria-hidden="true"/><input data-glass="off" type="search" aria-label="Search saved posts" placeholder="Search saved posts" value={search} onChange={event=>setSearch(event.target.value)} />{search && <button type="button" className="prangon-feature-icon" aria-label="Clear search" onClick={()=>setSearch("")}><X size={17}/></button>}</div>
          <div className="prangon-feature-filters prangon-saved-filters" aria-label="Filter saved post type">{FILTERS.map(([key,label])=><button key={key} type="button" aria-pressed={filter===key} onClick={()=>setFilter(key)}>{label}</button>)}</div>
          <div className="prangon-saved-controls"><span>{isLoading ? "Loading…" : `${visible.length} of ${entries.length} saved`}</span><label className="sr-only" htmlFor="saved-sort">Sort saved posts</label><select id="saved-sort" className="prangon-feature-select" value={sort} onChange={event=>setSort(event.target.value as typeof sort)}><option value="newest">Newest saved</option><option value="oldest">Oldest saved</option></select></div>
        </div>
        {isLoading ? <div className="prangon-feature-state" role="status"><Loader2 className="animate-spin" /><p>Loading saved posts…</p></div> :
         isError ? <div className="prangon-feature-state"><CircleAlert /><h3>Couldn't load saved posts</h3><p>Check your connection and try again.</p><Button variant="outline" onClick={()=>refetch()} disabled={isFetching}>Try again</Button></div> :
         !visible.length ? <div className="prangon-feature-state"><Bookmark /><h3>{entries.length ? "No matching saved posts" : "No saved posts yet"}</h3><p>{entries.length ? "Try another search or filter." : "Tap the bookmark icon on a post or reel to find it here."}</p>{entries.length ? <Button variant="outline" onClick={()=>{setFilter("all");setSearch("")}}>Clear filters</Button> : <Button onClick={()=>navigate("/")}>Explore posts</Button>}</div> :
         <div className="prangon-saved-list">{visible.map(row=><SavedRow key={row.id} row={row} onRemove={id=>unsavePost.mutate(id)} busy={unsavePost.isPending&&unsavePost.variables===row.post_id}/>)}</div>}
        {!isError && unavailable>0 && <p className="prangon-saved-unavailable">{unavailable} saved {unavailable===1?"item is":"items are"} no longer available.</p>}
      </div>
    </MainLayout>
  );
};

export default Favourites;
