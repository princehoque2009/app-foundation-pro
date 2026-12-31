import { publicAppOrigin } from "@/lib/platform";
import { useState } from "react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { UserCircle, Share2, Edit3, BarChart3, Info } from "lucide-react";
import { VerifiedBadge } from "@/components/ui/VerifiedBadge";
import { UserRolesDisplay } from "./UserRolesDisplay";
import { FollowersFollowingDialog } from "./FollowersFollowingDialog";
import { cn } from "@/lib/utils";
import { toast } from "@/hooks/use-toast";
import { CoverPhotoUploader } from "./CoverPhotoUploader";
import { SocialLinksInline } from "./SocialLinks";
import { resolveProfileTheme, themeVars } from "@/lib/profileThemes";
import "./ProfileThemes.css";

interface ProfileHeaderProps {
  profile: any;
  userId: string;
  isOwner: boolean;
  postsCount: number;
  onEditClick?: () => void;
  onAnalyticsClick?: () => void;
  onAboutClick?: () => void;
  isLoading?: boolean;
}

export const ProfileHeader = ({
  profile,
  userId,
  isOwner,
  postsCount,
  onEditClick,
  onAnalyticsClick,
  onAboutClick,
  isLoading,
}: ProfileHeaderProps) => {
  const [isFollowersDialogOpen, setIsFollowersDialogOpen] = useState(false);
  const [followersDialogTab, setFollowersDialogTab] = useState<"followers" | "following">("followers");
  const appearance=resolveProfileTheme(profile?.profile_theme,!!profile?.is_verified);
  const theme=appearance.id;

  const openFollowersDialog = (tab: "followers" | "following") => {
    setFollowersDialogTab(tab);
    setIsFollowersDialogOpen(true);
  };

  const handleShare = async () => {
    const profileUrl = `${publicAppOrigin()}/profile/${userId}`;
    if (navigator.share) {
      try {
        await navigator.share({ title: `@${profile?.username} on Prangon`, url: profileUrl });
      } catch {}
    } else {
      await navigator.clipboard.writeText(profileUrl);
      toast({ title: "Profile link copied!" });
    }
  };

  if (isLoading) {
    return (
      <div className="relative">
        <div className="h-[180px] sm:h-[220px] md:h-[260px] lg:h-[300px] w-full shimmer rounded-[24px] lg:max-w-[1024px] lg:mx-auto" />
        <div className="px-4 sm:px-6 pb-4">
          <div className="flex items-end gap-4 -mt-12 sm:-mt-16">
            <Skeleton className="h-24 w-24 sm:h-28 sm:w-28 rounded-full border-4 border-background" />
            <div className="flex-1 pt-14 sm:pt-16 space-y-2">
              <Skeleton className="h-6 w-40" />
              <Skeleton className="h-4 w-24" />
            </div>
          </div>
        </div>
      </div>
    );
  }

  // 2-in-1 banner: single cover_photo_url, GIF only visible on Nitro theme - use raw URL to match preview exactly
  const rawCover = profile?.cover_photo_url;
  const isGifCover = rawCover?.toLowerCase().includes('.gif');
  // If GIF and not nitro theme, hide GIF (show fallback) - no sacrifice, file stays in DB and comes back on Nitro
  const activeCover = isGifCover && theme !== 'nitro' ? null : rawCover;

  return (
    <>
      <div className="prangon-profile-header relative pb-4" data-profile-theme={theme} style={themeVars(appearance)}>
        <div className="profile-banner profile-cosmetic-banner profile-cosmetic-cover relative w-full overflow-hidden h-[180px] sm:h-[220px] md:h-[260px] lg:h-[300px] xl:h-[320px] rounded-[24px] lg:max-w-[1024px] lg:mx-auto lg:border lg:shadow-sm border-border/50">
          {isOwner ? (
            <CoverPhotoUploader 
              userId={userId} 
              currentCoverUrl={profile?.cover_photo_url}
              isOwner 
              theme={theme} 
            />
          ) : activeCover ? (
            <img src={activeCover} alt="cover" className={cn("w-full h-full object-cover object-center", theme === 'mono' && "grayscale")} />
          ) : (
            <div className="absolute inset-0 profile-cosmetic-cover" />
          )}
          <div className="pointer-events-none absolute inset-x-0 bottom-0 h-2/5 bg-gradient-to-b from-transparent to-background/60 lg:to-background/40" />
        </div>

        <div className="px-4 sm:px-6 max-w-2xl mx-auto">
          <div className="relative flex items-center justify-between -mt-12 sm:-mt-14">
            <button className="flex-1 text-center pt-14" onClick={() => openFollowersDialog("followers")}>
              <div className="text-lg font-semibold tabular-nums">{profile?.followers_count ?? 0}</div>
              <div className="text-xs text-muted-foreground">Followers</div>
            </button>

            <div className="relative z-10">
              <div className={cn("profile-avatar-ring profile-cosmetic-ring rounded-full bg-background p-1 shadow-md",theme==="nitro"&&"nitro-avatar-ring")} onClick={isOwner ? onEditClick : undefined}>
                <Avatar className={cn("h-24 w-24 sm:h-28 sm:w-28", isOwner && "cursor-pointer")}>
                  <AvatarImage src={profile?.avatar_url || ""} alt={profile?.display_name || profile?.username} className={cn("object-cover", theme === 'mono' && "grayscale")} />
                  <AvatarFallback className="bg-muted"><UserCircle className="h-12 w-12" /></AvatarFallback>
                </Avatar>
              </div>
            </div>

            <button className="flex-1 text-center pt-14" onClick={() => openFollowersDialog("following")}>
              <div className="text-lg font-semibold tabular-nums">{profile?.following_count ?? 0}</div>
              <div className="text-xs text-muted-foreground">Following</div>
            </button>
          </div>

          <div className="mt-3 text-center">
            <div className="flex items-center justify-center gap-2 flex-wrap">
              <h1 className="profile-name profile-cosmetic-name text-xl sm:text-2xl font-semibold tracking-tight">{profile?.display_name || profile?.username}</h1>
              {profile?.is_verified && <VerifiedBadge size="lg" theme={theme} />}
              <UserRolesDisplay userId={userId} size="sm" />
            </div>
            <div className="mt-1 text-sm text-muted-foreground">@{profile?.username || "member"}</div>
            {theme!=="default"&&<span className="profile-theme-signature inline-flex items-center gap-1.5 mt-2 px-2.5 py-1 rounded-full border profile-cosmetic-name text-xs font-medium"><span aria-hidden="true" className="profile-theme-mark" />{appearance.label}</span>}
            {profile?.bio && <p className="text-sm text-foreground/85 leading-relaxed pt-3 max-w-md mx-auto whitespace-pre-wrap">{profile.bio}</p>}
            {profile?.social_links && typeof profile.social_links === 'object' && Object.keys(profile.social_links as any).length > 0 && <div className="pt-3 flex justify-center"><SocialLinksInline links={profile.social_links} /></div>}
            {profile?.country && <div className="mt-2 text-[11px] uppercase tracking-widest text-muted-foreground">{profile.country}</div>}
            <div className="mt-4 text-xs text-muted-foreground"><span className="font-semibold text-foreground tabular-nums">{postsCount}</span> Posts</div>
          </div>

          {isOwner && (
            <div className="flex items-center justify-center gap-2 mt-4">
              <Button variant="outline" size="sm" onClick={onEditClick} aria-label="Edit profile" className="gap-1.5 rounded-full h-9 px-4 text-xs font-medium"><Edit3 className="h-3.5 w-3.5" />Edit</Button>
              <Button variant="ghost" size="icon" onClick={onAboutClick} className="rounded-full h-9 w-9 border" title="About"><Info className="h-4 w-4" /></Button>
              <Button variant="ghost" size="icon" onClick={onAnalyticsClick} className="rounded-full h-9 w-9 border" title="Analytics"><BarChart3 className="h-4 w-4" /></Button>
              <Button variant="ghost" size="icon" onClick={handleShare} className="rounded-full h-9 w-9 border" title="Share"><Share2 className="h-4 w-4" /></Button>
            </div>
          )}
        </div>
      </div>

      <FollowersFollowingDialog open={isFollowersDialogOpen} onOpenChange={setIsFollowersDialogOpen} userId={userId} initialTab={followersDialogTab} followersCount={profile?.followers_count ?? 0} followingCount={profile?.following_count ?? 0} />
    </>
  );
};
