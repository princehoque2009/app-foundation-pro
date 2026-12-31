import React, { useState, useRef, useCallback } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ScrollArea } from "@/components/ui/scroll-area";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "@/hooks/use-toast";
import { UserCircle, Camera, Image as ImageIcon, Loader2, Trash2, Lock, RotateCcw, Check } from "lucide-react";
import { ProfileCountryEditor } from "./ProfileCountryEditor";
import { useProfileCountryPreference } from "./useProfileCountryPreference";
import { ImageCropDialog } from "@/components/circles/ImageCropDialog";
import { validateFileUpload } from "@/lib/validation";
import { uploadToCloudinary, isCloudinaryConfigured } from "@/lib/cloudinary";
import { SocialLinksEditor } from "./SocialLinksEditor";
import { SocialLinksMap } from "./SocialLinks";
import { PROFILE_THEMES, getProfileTheme, resolveProfileTheme, themeVars, type ProfileThemeId } from "@/lib/profileThemes";
import { VerifiedBadge } from "@/components/ui/VerifiedBadge";
import "./ProfileThemes.css";

interface EditProfileDialogProps {
  profile: any;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export const EditProfileDialog = ({ profile, open, onOpenChange }: EditProfileDialogProps) => {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [displayName, setDisplayName] = useState(profile?.display_name || "");
  const [username, setUsername] = useState(profile?.username || "");
  const [bio, setBio] = useState(profile?.bio || "");
  const countryPreference = useProfileCountryPreference(open, user?.id, profile?.id, profile?.country);
  const isVerified=!!profile?.is_verified;
  const [profileTheme,setProfileTheme]=useState<ProfileThemeId>(resolveProfileTheme(profile?.profile_theme,isVerified).id);

  React.useEffect(()=>{
    if(!open||!profile)return;
    setDisplayName(profile.display_name||"");
    setUsername(profile.username||"");
    setBio(profile.bio||"");
    setProfileTheme(resolveProfileTheme(profile.profile_theme,!!profile.is_verified).id);
    setSocialLinks(profile.social_links&&typeof profile.social_links==="object"?profile.social_links:{});
  },[open,profile?.id,profile?.display_name,profile?.username,profile?.bio,profile?.country,profile?.profile_theme,profile?.is_verified,profile?.social_links]);

  const [socialLinks, setSocialLinks] = useState<SocialLinksMap>(
    (profile?.social_links && typeof profile.social_links === "object") ? profile.social_links : {}
  );

  const avatarFileRef = useRef<HTMLInputElement>(null);
  const bannerFileRef = useRef<HTMLInputElement>(null);
  const [avatarPreview, setAvatarPreview] = useState<string | null>(null);
  const [bannerPreview, setBannerPreview] = useState<string | null>(null);
  const [avatarBlob, setAvatarBlob] = useState<Blob | null>(null);
  const [bannerBlob, setBannerBlob] = useState<Blob | null>(null);
  const [avatarCropSrc, setAvatarCropSrc] = useState<string | null>(null);
  const [bannerCropSrc, setBannerCropSrc] = useState<string | null>(null);
  const [avatarUploading, setAvatarUploading] = useState(false);
  const [bannerUploading, setBannerUploading] = useState(false);
  const [removeBanner, setRemoveBanner] = useState(false);

  React.useEffect(()=>{
    if(!open)return;
    setAvatarPreview(null);setBannerPreview(null);setAvatarBlob(null);setBannerBlob(null);setRemoveBanner(false);
  },[open,profile?.id]);

  // 2-in-1: single banner, GIF only visible on Nitro
  const currentAvatarUrl = avatarPreview || profile?.avatar_url;
  const currentBannerUrl = removeBanner ? null : (bannerPreview || profile?.cover_photo_url);
  const isGifBanner = currentBannerUrl?.toLowerCase().includes('.gif');
  const isGifHiddenOnTheme = isGifBanner && profileTheme !== 'nitro';

  const appearance=getProfileTheme(profileTheme);
  const handleThemeSelect=(themeId:ProfileThemeId)=>{
    const option=getProfileTheme(themeId);
    if(option.verifiedOnly&&!isVerified)return;
    setProfileTheme(option.id);
  };

  const updateProfileMutation = useMutation({
    mutationFn: async () => {
      if(!user?.id||user.id!==profile?.id)throw new Error("You can only update your own profile");
      let avatar_url = profile?.avatar_url;
      let cover_photo_url = profile?.cover_photo_url;

      if (avatarBlob) {
        setAvatarUploading(true);
        const fileName = `avatar-${user?.id}-${Date.now()}.jpg`;
        const { error } = await supabase.storage.from("avatars").upload(fileName, avatarBlob, { upsert: true });
        if (error) throw error;
        const { data } = supabase.storage.from("avatars").getPublicUrl(fileName);
        avatar_url = data.publicUrl;
        setAvatarUploading(false);
      }

      if (bannerBlob) {
        if (!isCloudinaryConfigured()) throw new Error("Cloudinary not configured");
        setBannerUploading(true);
        const result = await uploadToCloudinary(bannerBlob, { folder: `prangon/covers/${user?.id}` });
        cover_photo_url = result.secure_url;
        setBannerUploading(false);
      }

      if (removeBanner) cover_photo_url = null;

      const cleanedUsername = username.replace(/^@/, '').trim().toLowerCase().replace(/[^a-z0-9_]/g, '_').replace(/__+/g, '_');
      if (cleanedUsername.length < 3) throw new Error("Username must be at least 3 characters");
      if (!/^[a-z0-9_]+$/.test(cleanedUsername)) throw new Error("Username can only contain letters, numbers and underscore");

      if (cleanedUsername !== profile?.username) {
        const { data: existingUser } = await supabase.from("profiles").select("id").eq("username", cleanedUsername).neq("id", user?.id).maybeSingle();
        if (existingUser) throw new Error("This username is already taken.");
      }

      if (displayName && displayName !== profile?.display_name) {
        const { data: existingName } = await supabase.from("profiles").select("id").eq("display_name", displayName).neq("id", user?.id).maybeSingle();
        if (existingName) throw new Error("This display name is already in use.");
      }

      const updateData: any = {
        display_name: displayName,
        username: cleanedUsername,
        bio,
        avatar_url,
        cover_photo_url,
        social_links: socialLinks as any,
      };
      updateData.profile_theme = resolveProfileTheme(profileTheme,isVerified).id;
      // Pre-migration compatibility only: an explicitly missing RPC allows
      // legacy public country editing. Ready/private or uncertain state must
      // never put the private selection in the public profiles update.
      if(countryPreference.status==="legacy" && countryPreference.dirty)updateData.country=countryPreference.country||null;
      const { data,error } = await supabase.from("profiles").update(updateData).eq("id", user.id).select("id,profile_theme").single();
      if(error)throw error;
      if(data?.profile_theme!==updateData.profile_theme)throw new Error("The selected theme could not be saved.");
      try {
        const saved = await countryPreference.saveSecure();
        if(saved) {
          // Immediately remove a hidden country from the owner's public profile
          // cache; never insert the private selected value into any profile cache.
          const publicCountry=saved.showCountry ? saved.country||null : null;
          for(const key of [["profile",user.id],["current-profile",user.id]]){
            await queryClient.cancelQueries({queryKey:key,exact:true});
            queryClient.setQueryData(key,(previous:any)=>previous&&typeof previous==="object"?{...previous,country:publicCountry}:previous);
          }
        }
      } catch(error) {
        queryClient.invalidateQueries({queryKey:["profile",user.id]});
        queryClient.invalidateQueries({queryKey:["current-profile",user.id]});
        throw new Error("Other profile details were saved, but the country preference could not be confirmed. Retry before assuming it is hidden.");
      }
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["profile"] });
      queryClient.invalidateQueries({ queryKey: ["current-profile"] });
      for(const key of ["posts","personalized-feed","user-posts","pinned-posts","saved-posts"])queryClient.invalidateQueries({queryKey:[key]});
      toast({ title: "Profile updated!" });
      onOpenChange(false);
    },
    onError: (error: any) => {
      setAvatarUploading(false);setBannerUploading(false);
      toast({ title: "Update failed", description: error.message, variant: "destructive" });
    },
  });

  const isSaving = updateProfileMutation.isPending || avatarUploading || bannerUploading;

  const handleAvatarFileSelect = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    // Use new API: validateFileUpload(file, "image") returns string|null
    const error = validateFileUpload(file, "image");
    if (error) { toast({ title: error, variant: "destructive" }); return; }
    // Extra check: avatar should not be GIF (optional)
    if (file.type === "image/gif") {
      toast({ title: "GIF not allowed for avatar", description: "Use JPEG, PNG, WEBP", variant: "destructive" });
      return;
    }
    setAvatarCropSrc(URL.createObjectURL(file));
    e.target.value = "";
  };

  const handleAvatarCropComplete = useCallback((blob: Blob) => {
    setAvatarBlob(blob);
    setAvatarCropSrc(null);
    setAvatarPreview(URL.createObjectURL(blob));
  }, []);

  const handleBannerFileSelect = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const isGif = file.type === "image/gif";
    if (isGif && profileTheme !== 'nitro') {
      toast({ title: "GIF only for Nitro", description: "Switch to Nitro theme first", variant: "destructive" });
      return;
    }
    // Use new API - ALLOWED_IMAGE_TYPES includes gif, jpeg, png, webp
    const error = validateFileUpload(file, "image");
    if (error) { toast({ title: error, variant: "destructive" }); return; }
    if (isGif) {
      setBannerBlob(file);
      setBannerPreview(URL.createObjectURL(file));
      setRemoveBanner(false);
    } else {
      setBannerCropSrc(URL.createObjectURL(file));
    }
    e.target.value = "";
  };

  const handleBannerCropComplete = useCallback((blob: Blob) => {
    setBannerBlob(blob);
    setBannerCropSrc(null);
    setBannerPreview(URL.createObjectURL(blob));
    setRemoveBanner(false);
  }, []);

  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="max-w-lg max-h-[90vh] p-0 gap-0 rounded-[24px]">
          <DialogHeader className="p-6 pb-3">
            <DialogTitle>Edit Profile</DialogTitle>
            <DialogDescription>Update your details and choose a profile theme.</DialogDescription>
          </DialogHeader>
          <ScrollArea className="max-h-[70vh] px-6">
            <div className="space-y-6 pb-6">
              <div>
                <Label className="flex items-center gap-2">
                  Banner {profileTheme === 'nitro' && <span className="ml-2 text-[10px] px-2 py-0.5 rounded-full bg-black text-white">GIF allowed</span>}
                  {isGifHiddenOnTheme && <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-100 text-amber-700 border border-amber-200">GIF hidden on {appearance.label}</span>}
                </Label>
                <p className="text-[11px] text-muted-foreground mb-2">
                  {profileTheme === 'nitro' ? "Nitro: GIF supported • Will show only on Nitro theme" : isGifHiddenOnTheme ? "The current GIF banner is hidden on this theme. Switch to Nitro to see it again." : "Recommended: 1500×500px • GIF only on Nitro"}
                </p>
                <div className="relative w-full h-28 sm:h-36 rounded-xl overflow-hidden bg-muted border">
                  {currentBannerUrl && !isGifHiddenOnTheme ? <img src={currentBannerUrl} alt="Banner" className="w-full h-full object-cover" /> : <div className="w-full h-full flex items-center justify-center text-muted-foreground text-sm flex-col gap-1"><span>{isGifHiddenOnTheme ? "GIF banner hidden" : "No banner"}</span>{isGifHiddenOnTheme && <span className="text-[10px]">Switch to Nitro to see GIF again</span>}</div>}
                  {bannerUploading && <div className="absolute inset-0 bg-background/60 flex items-center justify-center"><Loader2 className="h-5 w-5 animate-spin" /></div>}
                </div>
                <input ref={bannerFileRef} id="edit-banner-input" type="file" accept={profileTheme === 'nitro' ? "image/*,image/gif" : "image/jpeg,image/png,image/webp"} className="sr-only" tabIndex={-1} onChange={handleBannerFileSelect} />
                <div className="flex gap-2 mt-2">
                  <Button type="button" variant="outline" size="sm" className="gap-1.5 flex-1 p-0" asChild disabled={isSaving}>
                    <label htmlFor="edit-banner-input" className="flex items-center justify-center gap-1.5 w-full h-full cursor-pointer px-3 py-1.5">
                      <ImageIcon className="h-3.5 w-3.5" />{profileTheme === 'nitro' ? "Set Banner (GIF OK)" : "Set Banner"}
                    </label>
                  </Button>
                  <Button type="button" variant="outline" size="sm" className="gap-1.5 flex-1" onClick={() => { setRemoveBanner(true); setBannerPreview(null); setBannerBlob(null); }} disabled={isSaving}><Trash2 className="h-3.5 w-3.5" />Remove</Button>
                </div>
              </div>

              <div>
                <Label>Avatar</Label>
                <div className="flex items-center gap-4 mt-2">
                  <Avatar className="h-20 w-20"><AvatarImage src={currentAvatarUrl} /><AvatarFallback><UserCircle className="h-10 w-10" /></AvatarFallback></Avatar>
                  <Button type="button" variant="outline" size="sm" className="p-0" asChild disabled={isSaving}>
                    <label htmlFor="edit-avatar-input" className="flex items-center cursor-pointer px-3 py-1.5 h-full">
                      <Camera className="h-4 w-4 mr-2" />Change
                    </label>
                  </Button>
                </div>
                <input ref={avatarFileRef} id="edit-avatar-input" type="file" accept="image/*" className="sr-only" tabIndex={-1} onChange={handleAvatarFileSelect} />
              </div>

              <div className="space-y-4">
                <div><Label>Display Name</Label><Input value={displayName} onChange={(e) => setDisplayName(e.target.value)} placeholder="Your name" /></div>
                <div><Label>Username</Label><Input value={username} onChange={(e) => setUsername(e.target.value)} placeholder="username" /></div>
                <div><Label>Bio</Label><Textarea value={bio} onChange={(e) => setBio(e.target.value)} placeholder="Tell about yourself" rows={3} /></div>
                <ProfileCountryEditor preference={countryPreference} disabled={isSaving} />
                <section className="rounded-2xl border border-border p-3.5 space-y-3" aria-label="Profile themes">
                  <div className="flex items-start justify-between gap-2">
                    <div><h3 className="font-semibold text-sm">Profile themes</h3><p className="text-xs text-muted-foreground mt-0.5">Prangon Originals · Pick a signature look and save.</p></div>
                    <Button type="button" variant="ghost" size="sm" onClick={()=>setProfileTheme("default")} disabled={profileTheme==="default"} className="shrink-0 h-9 px-2 text-xs gap-1"><RotateCcw className="h-3.5 w-3.5"/>Reset to default</Button>
                  </div>

                  <div data-profile-theme={profileTheme} style={themeVars(appearance)} className="rounded-xl overflow-hidden border profile-cosmetic-banner profile-theme-preview bg-card">
                    <div className="h-[108px] relative profile-cosmetic-cover">
                      {currentBannerUrl&&!isGifHiddenOnTheme&&<img src={currentBannerUrl} alt="" className="absolute inset-0 w-full h-full object-cover"/>}
                      <span className="absolute top-2 right-2 bg-background/80 px-2 py-1 text-[10px] font-semibold rounded-full text-foreground">Live preview</span>
                    </div>
                    <div className="px-3 pb-3 flex items-end gap-3 relative -mt-5">
                      <div className={`profile-cosmetic-ring rounded-full bg-background p-0.5 shrink-0 ${profileTheme==="nitro"?"nitro-avatar-ring":""}`}>
                        <Avatar className="h-11 w-11"><AvatarImage src={currentAvatarUrl||""} alt=""/><AvatarFallback className="bg-muted"><UserCircle className="h-7 w-7"/></AvatarFallback></Avatar>
                      </div>
                      <div className="min-w-0 flex-1 pt-6">
                        <div className="flex items-center gap-1 min-w-0"><span className="profile-cosmetic-name font-semibold text-sm truncate">{displayName||"Your name"}</span>{isVerified&&<VerifiedBadge size="sm" theme={profileTheme}/>}</div>
                        <span className="text-xs text-muted-foreground">{appearance.label} · {appearance.description}</span>
                      </div>
                    </div>
                  </div>

                  <div className="grid grid-cols-2 gap-2.5">
                    {PROFILE_THEMES.map(t=>{
                      const locked=t.verifiedOnly&&!isVerified;
                      const selected=profileTheme===t.id;
                      return(
                        <button key={t.id} type="button" aria-pressed={selected} aria-label={locked?`${t.label} theme (verified users only)`:`${t.label} theme`} onClick={()=>handleThemeSelect(t.id)} disabled={locked}
                          className={`rounded-xl border text-left p-2.5 min-w-0 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${selected?"border-primary ring-1 ring-primary bg-primary/5":"border-border hover:border-primary/40"} ${locked?"opacity-65 cursor-not-allowed":""}`}>
                          <div data-profile-theme={t.id} style={themeVars(t)} aria-hidden="true" className="theme-catalog-card rounded-lg overflow-hidden mb-2 border border-border/50 bg-card">
                            <div className="profile-cosmetic-cover h-[54px] relative" />
                            <div className="flex items-center gap-1.5 px-2 pb-1.5 -mt-3 relative">
                              <div className={`profile-cosmetic-ring h-7 w-7 rounded-full bg-background p-0.5 shrink-0 ${t.id==="nitro"?"nitro-avatar-ring":""}`}><div className="rounded-full h-full w-full bg-muted flex items-center justify-center"><UserCircle className="h-4 w-4 text-muted-foreground" /></div></div>
                              <div className="mt-3 min-w-0 flex-1 space-y-1"><div className="theme-catalog-line rounded-full h-[3px] w-[76%]" /><div className="rounded-full bg-muted-foreground/25 h-[3px] w-[46%]" /></div>
                            </div>
                          </div>
                          <div className="flex items-center gap-1"><span className="text-xs font-semibold break-words min-w-0">{t.label}</span>{locked?<Lock className="h-3 w-3 ml-auto shrink-0"/>:selected?<Check className="text-primary ml-auto shrink-0 h-4 w-4"/>:null}</div>
                          <p className="text-[10px] text-muted-foreground leading-tight mt-0.5">{locked?"Verified users only":t.description}</p>
                        </button>
                      );
                    })}
                  </div>
                  <div className="rounded-xl bg-muted/65 p-2.5 text-[11px] text-muted-foreground">
                    Nitro and Prangon Originals are free. Gold and Platinum remain verified-only. Themes are cosmetic.
                  </div>
                </section>
                <SocialLinksEditor value={socialLinks} onChange={setSocialLinks} />
              </div>
            </div>
          </ScrollArea>
          <div className="p-6 pt-3 flex justify-end gap-2 border-t"><Button variant="outline" onClick={() => onOpenChange(false)} disabled={isSaving}>Cancel</Button><Button onClick={() => updateProfileMutation.mutate()} disabled={isSaving}>{isSaving ? <Loader2 className="h-4 w-4 animate-spin mr-2" /> : null}Save</Button></div>
        </DialogContent>
      </Dialog>

      {avatarCropSrc && <ImageCropDialog open={!!avatarCropSrc} onOpenChange={(o) => !o && setAvatarCropSrc(null)} imageSrc={avatarCropSrc} onCropComplete={handleAvatarCropComplete} aspectRatio={1} />}
      {bannerCropSrc && <ImageCropDialog open={!!bannerCropSrc} onOpenChange={(o) => !o && setBannerCropSrc(null)} imageSrc={bannerCropSrc} onCropComplete={handleBannerCropComplete} aspectRatio={3} />}
    </>
  );
};
