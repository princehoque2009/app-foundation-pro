import { Helmet } from "react-helmet-async";
import { useLocation } from "react-router-dom";
import publicPages from "@/data/public-seo.json";

const SITE_URL = "https://prangon.lovable.app";
const IMAGE = `${SITE_URL}/social-preview.jpg`;
const root = publicPages["/"];
const privateTitles: Record<string, string> = {
  auth: "Sign in", messages: "Chats", reels: "Reels", create: "Create",
  profile: "Profile", search: "Search", notifications: "Notifications",
  circles: "Circles", live: "Live", friends: "Friends", settings: "Settings",
  menu: "Menu", help: "Help", "help-support": "Help", admin: "Admin",
  groups: "Groups", favourites: "Favourites", post: "Post",
  "activity-log": "Activity log", memories: "Memories", gaming: "Gaming",
};

export function RouteSeo() {
  const location = useLocation();
  const path = location.pathname.replace(/\/+$/, "") || "/";
  const info = Object.prototype.hasOwnProperty.call(publicPages, path) ? publicPages[path as keyof typeof publicPages] : undefined;
  const indexable = !!info;
  const section = privateTitles[path.split("/")[1]];
  const title = info?.title ?? (section ? `${section} | Prangon` : "Prangon");
  const description = info?.description ?? root.description;
  const url = info ? `${SITE_URL}${path}` : `${SITE_URL}/`;
  return (
    <Helmet>
      <title>{title}</title>
      <meta name="description" content={description} />
      <meta name="robots" content={indexable ? "index, follow, max-image-preview:large" : "noindex, nofollow"} />
      {indexable && <link rel="canonical" href={url} />}
      <meta property="og:title" content={title} />
      <meta property="og:description" content={description} />
      <meta property="og:url" content={url} />
      <meta property="og:type" content="website" />
      <meta property="og:site_name" content="Prangon" />
      <meta property="og:image" content={IMAGE} />
      <meta property="og:image:width" content="1200" />
      <meta property="og:image:height" content="630" />
      <meta property="og:image:alt" content="Prangon - share moments, connect with friends" />
      <meta name="twitter:card" content="summary_large_image" />
      <meta name="twitter:title" content={title} />
      <meta name="twitter:description" content={description} />
      <meta name="twitter:image" content={IMAGE} />
    </Helmet>
  );
}
