import { useEffect, useRef, useState, type DragEvent } from "react";
import { useNavigate } from "react-router-dom";
import { MainLayout } from "@/components/layout/MainLayout";
import { Button } from "@/components/ui/button";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { CloseFriendsList } from "@/components/friends/CloseFriendsList";
import { useCloseFriends } from "@/hooks/useCloseFriends";
import { useCreatePost } from "@/hooks/usePosts";
import { useAuth } from "@/contexts/AuthContext";
import { useQuery } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { cn } from "@/lib/utils";
import { DEFAULT_PHOTO_EDITS, type PhotoEdits, type CropRatio, type PhotoFilter, renderPostPhoto } from "@/lib/postPhotoEdits";
import { ArrowLeft, ArrowRight, Check, Film, Globe, ImagePlus, Loader2, Pencil, Plus, RotateCw, Star, Trash2, Video, X } from "lucide-react";
import "@/components/create/CreateComposer.css";

type ContentType = "post" | "reel";
type Audience = "public" | "close_friends";
interface MediaItem {
  id: string;
  type: "image" | "video";
  originalFile: File;
  originalPreview: string;
  file: File;
  preview: string;
  edits: PhotoEdits;
}
interface Draft {
  caption: string;
  audience: Audience;
  media: MediaItem[];
  activeId: string | null;
}
type Drafts = Record<ContentType, Draft>;
const MAX_FILES = 10;
const MAX_FILE_SIZE = 50 * 1024 * 1024;
const MAX_CAPTION = 5000;
const emptyDraft = (): Draft => ({ caption: "", audience: "public", media: [], activeId: null });
const emptyDrafts = (): Drafts => ({ post: emptyDraft(), reel: emptyDraft() });
const hasDraft = (draft: Draft) => !!(draft.caption.trim() || draft.media.length);

function releaseMedia(item: MediaItem) {
  URL.revokeObjectURL(item.originalPreview);
  if (item.preview !== item.originalPreview) URL.revokeObjectURL(item.preview);
}

// Keep File objects only in this page's in-memory session. Changing accounts
// releases the old owner's drafts and their local object URLs. No private
// draft content is written to storage, sent to a server or retained on reload.
let draftOwner: string | null = null;
let sessionDrafts = emptyDrafts();
let sessionType: ContentType = "post";
function clearSessionDrafts(ownerId: string | null) {
  for (const draft of Object.values(sessionDrafts)) draft.media.forEach(releaseMedia);
  sessionDrafts = emptyDrafts();
  sessionType = "post";
  draftOwner = ownerId;
}
function loadDrafts(ownerId: string): Drafts {
  if (draftOwner !== ownerId) clearSessionDrafts(ownerId);
  return sessionDrafts;
}
// The lazily loaded route remains cached in the browser after leaving it;
// release local drafts even if sign-out happens elsewhere in the app.
supabase.auth.onAuthStateChange((event, session) => {
  if (event === "SIGNED_OUT" || (draftOwner && session?.user.id && session.user.id !== draftOwner)) clearSessionDrafts(null);
});

function MediaPreview({ item, controls = true }: { item: MediaItem; controls?: boolean }) {
  return item.type === "video"
    ? <video key={item.preview} src={item.preview} controls={controls} muted={!controls} playsInline preload="metadata" aria-label="Video preview" className="composer-preview-media" />
    : <img src={item.preview} alt={item.file.name} className="composer-preview-media" />;
}

const CROP_OPTIONS: [CropRatio, string][] = [["original", "Original"], ["square", "1:1"], ["portrait", "4:5"], ["wide", "16:9"]];
const FILTER_OPTIONS: PhotoFilter[] = ["original", "warm", "cool", "mono", "vivid"];

function PhotoEditor({ item, open, busy, onOpenChange, onEdit }: {
  item?: MediaItem;
  open: boolean;
  busy: boolean;
  onOpenChange: (value: boolean) => void;
  onEdit: (changes: Partial<PhotoEdits>, reset?: boolean) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={(value) => { if (!busy) onOpenChange(value); }}>
      <DialogContent className="composer-editor-dialog max-w-xl rounded-2xl max-h-[90dvh] overflow-y-auto">
        <DialogHeader><DialogTitle>Edit photo</DialogTitle></DialogHeader>
        {item?.type === "image" && <>
          <div className="composer-editor-preview"><MediaPreview item={item} controls={false} />{busy && <div className="composer-editor-busy" role="status"><Loader2 className="animate-spin" size={24} /> Applying edit…</div>}</div>
          <div className="space-y-2">
            <h3 className="text-sm font-semibold">Crop</h3>
            <div className="composer-edit-options composer-crop-options">
              {CROP_OPTIONS.map(([crop, label]) => <button key={crop} type="button" aria-pressed={item.edits.crop === crop} disabled={busy} onClick={() => onEdit({crop})} className="composer-option">{label}</button>)}
            </div>
          </div>
          <div className="space-y-2">
            <h3 className="text-sm font-semibold">Filters</h3>
            <div className="composer-edit-options">
              {FILTER_OPTIONS.map(filter => <button key={filter} type="button" aria-pressed={item.edits.filter === filter} disabled={busy} onClick={() => onEdit({filter})} className="composer-option capitalize">{filter}</button>)}
            </div>
          </div>
          <div className="composer-editor-actions">
            <Button type="button" variant="outline" disabled={busy} onClick={() => onEdit({rotation: (item.edits.rotation + 90) % 360})}><RotateCw size={17} /> Rotate 90°</Button>
            <Button type="button" variant="ghost" disabled={busy} onClick={() => onEdit({}, true)}>Reset</Button>
            <Button type="button" disabled={busy} onClick={() => onOpenChange(false)}><Check size={17} /> Done</Button>
          </div>
          <p className="text-xs text-muted-foreground">The edited photo is what will be shared. Reset restores your original.</p>
        </>}
      </DialogContent>
    </Dialog>
  );
}

const CreateComposer = () => {
  const navigate = useNavigate();
  const { user } = useAuth();
  const ownerId = user?.id || "";
  const createPost = useCreatePost();
  const { list: closeFriends } = useCloseFriends();
  const { data: profile } = useQuery({
    queryKey: ["create-profile", ownerId], enabled: !!ownerId,
    queryFn: async () => {
      const { data, error } = await supabase.from("profiles").select("display_name,username,avatar_url").eq("id", ownerId).maybeSingle();
      if (error) throw error;
      return data;
    },
  });

  const [drafts, setDrafts] = useState(() => loadDrafts(ownerId));
  const [contentType, setContentType] = useState<ContentType>(() => sessionType);
  const [showCloseFriends, setShowCloseFriends] = useState(false);
  const [showEditor, setShowEditor] = useState(false);
  const [showExit, setShowExit] = useState(false);
  const [editingPhoto, setEditingPhoto] = useState(false);
  const [dragging, setDragging] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const submitting = useRef(false);
  const mounted = useRef(true);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const draft = drafts[contentType];
  const activeIndex = Math.max(0, draft.media.findIndex(item => item.id === draft.activeId));
  const active = draft.media[activeIndex];
  const isReel = contentType === "reel";
  const isBusy = createPost.isPending || editingPhoto;
  const canShare = !isBusy
    && draft.caption.length <= MAX_CAPTION
    && (draft.audience !== "close_friends" || (!closeFriends.isError && !closeFriends.isLoading))
    && (isReel ? draft.media.length === 1 && draft.media[0].type === "video" : hasDraft(draft));

  useEffect(() => {
    if (draftOwner === ownerId) { sessionDrafts = drafts; sessionType = contentType; }
  }, [drafts, contentType, ownerId]);
  useEffect(() => {
    if (!Object.values(drafts).some(hasDraft)) return;
    const warn = (event: BeforeUnloadEvent) => { event.preventDefault(); event.returnValue = ""; };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [drafts]);

  const updateDraft = (update: (current: Draft) => Draft, type = contentType) => {
    setDrafts(current => ({ ...current, [type]: update(current[type]) }));
  };

  function addFiles(files: FileList | File[]) {
    if (isBusy) return;
    const valid: File[] = [];
    let error = "";
    for (const file of Array.from(files)) {
      if (file.size > MAX_FILE_SIZE) { error = "Each file must be 50 MB or smaller."; continue; }
      if (isReel ? !file.type.startsWith("video/") : !file.type.startsWith("image/") && !file.type.startsWith("video/")) {
        error = isReel ? "A reel needs a video file." : "Choose a photo or video file."; continue;
      }
      valid.push(file);
    }
    if (error) toast({ title: "Some files weren't added", description: error, variant: "destructive" });
    const available = isReel ? 1 : MAX_FILES - draft.media.length;
    if (valid.length > available) toast({ title: isReel ? "Choose one video for a reel" : "Up to 10 photos or videos per post", variant: "destructive" });
    const selected = valid.slice(0, Math.max(available, 0));
    if (!selected.length) return;
    const added: MediaItem[] = selected.map(file => {
      const url = URL.createObjectURL(file);
      return { id: crypto.randomUUID(), type: file.type.startsWith("video/") ? "video" : "image", originalFile: file, originalPreview: url, file, preview: url, edits: {...DEFAULT_PHOTO_EDITS} };
    });
    updateDraft(current => {
      if (isReel) {
        current.media.forEach(releaseMedia);
        return { ...current, media: added, activeId: added[0].id };
      }
      const accepted = added.slice(0, MAX_FILES - current.media.length);
      added.slice(accepted.length).forEach(releaseMedia);
      return { ...current, media: [...current.media, ...accepted], activeId: accepted[0]?.id || current.activeId };
    });
  }

  function removeActive() {
    if (!active || isBusy) return;
    const removed = active;
    releaseMedia(removed);
    updateDraft(current => {
      const remaining = current.media.filter(item => item.id !== removed.id);
      return { ...current, media: remaining, activeId: remaining[Math.min(activeIndex, remaining.length - 1)]?.id ?? null };
    });
  }

  function moveActive(delta: number) {
    if (!active || isBusy) return;
    updateDraft(current => {
      const index = current.media.findIndex(item => item.id === active.id), target = index + delta;
      if (index < 0 || target < 0 || target >= current.media.length) return current;
      const reordered = [...current.media];
      [reordered[index], reordered[target]] = [reordered[target], reordered[index]];
      return { ...current, media: reordered };
    });
  }

  async function applyPhotoEdit(changes: Partial<PhotoEdits>, reset = false) {
    if (!active || active.type !== "image" || isBusy) return;
    const item = active, type = contentType;
    const edits = reset ? { ...DEFAULT_PHOTO_EDITS } : { ...item.edits, ...changes };
    setEditingPhoto(true);
    try {
      const original = edits.crop === "original" && edits.rotation % 360 === 0 && edits.filter === "original";
      const result = original ? { file: item.originalFile, preview: item.originalPreview } : await renderPostPhoto(item.originalFile, edits);
      const preview = original ? item.originalPreview : URL.createObjectURL(result.file);
      if (!mounted.current || draftOwner !== ownerId) { if (preview !== item.originalPreview) URL.revokeObjectURL(preview); return; }
      if (item.preview !== item.originalPreview) URL.revokeObjectURL(item.preview);
      updateDraft(current => ({ ...current, media: current.media.map(media => media.id === item.id ? { ...media, file: result.file, preview, edits } : media) }), type);
    } catch {
      toast({ title: "Couldn't edit this photo", description: "Your previous version is still available.", variant: "destructive" });
    } finally { setEditingPhoto(false); }
  }

  const close = () => {
    if (isBusy) return;
    if (hasDraft(draft)) setShowExit(true);
    else navigate("/");
  };
  function clearDraft(type: ContentType) {
    drafts[type].media.forEach(releaseMedia);
    const cleared = emptyDraft();
    sessionDrafts = { ...sessionDrafts, [type]: cleared };
    setDrafts(current => ({ ...current, [type]: cleared }));
  }
  function submit() {
    if (!canShare || submitting.current) return;
    submitting.current = true;
    const type = contentType;
    createPost.mutate({ caption: draft.caption, files: draft.media.length ? draft.media.map(item => item.file) : undefined, isReel, audience: draft.audience }, {
      onSuccess: () => {
        if (draftOwner !== ownerId) return;
        clearDraft(type);
        if (mounted.current) navigate(type === "reel" ? "/reels" : "/");
      },
      onSettled: () => { submitting.current = false; },
    });
  }

  const handleDrop = (event: DragEvent<HTMLDivElement>) => {
    event.preventDefault(); setDragging(false);
    addFiles(event.dataTransfer.files);
  };
  const displayName = profile?.display_name || profile?.username || user?.user_metadata?.display_name || "You";
  const pickerLabel = isReel ? (active ? "Replace video" : "Add video") : "Add photos or videos";
  const mediaFull = !isReel && draft.media.length >= MAX_FILES;

  return (
    <MainLayout showHeader={false} showBottomNav={false}>
      <div className="prangon-create-page">
        <header className="composer-topbar" data-liquid-floating="true">
          <div className="composer-topbar-inner">
            <button type="button" className="composer-icon-control" onClick={close} disabled={isBusy} aria-label="Close composer"><X size={23} /></button>
            <h1>Create {isReel ? "reel" : "post"}</h1>
            <Button type="button" disabled={!canShare} onClick={submit} className="composer-share">
              {createPost.isPending ? <><Loader2 size={18} className="animate-spin" /> Sharing…</> : "Share"}
            </Button>
          </div>
        </header>
        <div className="composer-content">
          <div className="composer-type-switch" aria-label="Content type">
            <button type="button" disabled={isBusy} aria-pressed={!isReel} onClick={() => setContentType("post")}><ImagePlus size={19} /> Post</button>
            <button type="button" disabled={isBusy} aria-pressed={isReel} onClick={() => setContentType("reel")}><Film size={19} /> Reel</button>
          </div>

          <section className="composer-panel composer-text-panel" data-glass="solid" aria-label="Caption">
            <div className="composer-author">
              <Avatar className="h-11 w-11 shrink-0"><AvatarImage src={profile?.avatar_url || undefined} alt="" /><AvatarFallback>{displayName.charAt(0).toUpperCase()}</AvatarFallback></Avatar>
              <div className="min-w-0"><strong className="block truncate text-sm">{displayName}</strong><span className="text-xs text-muted-foreground">{draft.audience === "close_friends" ? "Close Friends" : "Public audience"}</span></div>
            </div>
            <label htmlFor="composer-caption" className="sr-only">Caption</label>
            <textarea id="composer-caption" name="caption" data-glass="off" maxLength={MAX_CAPTION} value={draft.caption} disabled={isBusy} onChange={event => updateDraft(current => ({ ...current, caption: event.target.value }))} placeholder={isReel ? "Add a caption for your reel…" : "What's on your mind?"} className="composer-caption" />
            <span className="composer-character-count">{draft.caption.length.toLocaleString()} / {MAX_CAPTION.toLocaleString()}</span>
          </section>

          <section className="composer-panel composer-media-panel" data-glass="solid" aria-label="Media">
            <div className="composer-section-heading"><h2>{isReel ? "Video" : "Photos and videos"}</h2><span>{draft.media.length} / {isReel ? 1 : MAX_FILES}</span></div>
            <input ref={fileInputRef} type="file" className="sr-only" aria-label={pickerLabel} accept={isReel ? "video/*" : "image/*,video/*"} multiple={!isReel} disabled={isBusy || mediaFull} onChange={event => { if (event.target.files) addFiles(event.target.files); event.target.value = ""; }} />
            {!active ? (
              <div className={cn("composer-dropzone", dragging && "composer-drop-active")} onDragOver={event => { event.preventDefault(); if (!isBusy) setDragging(true); }} onDragLeave={() => setDragging(false)} onDrop={handleDrop}>
                <button type="button" disabled={isBusy} onClick={() => fileInputRef.current?.click()}>
                  <span className="composer-picker-icon">{isReel ? <Video size={26} /> : <ImagePlus size={26} />}</span>
                  <strong>{pickerLabel}</strong><small>{isReel ? "Choose one video" : "Up to 10 files · 50 MB each"}</small>
                </button>
              </div>
            ) : (
              <div onDragOver={event => event.preventDefault()} onDrop={handleDrop}>
                <div className="composer-active-preview"><MediaPreview item={active} /></div>
                <div className="composer-media-toolbar">
                  {active.type === "image" && <Button type="button" variant="outline" disabled={isBusy} onClick={() => setShowEditor(true)}><Pencil size={17} /> Edit photo</Button>}
                  <Button type="button" variant="ghost" disabled={isBusy || mediaFull} onClick={() => fileInputRef.current?.click()}><Plus size={17} /> {isReel ? "Replace video" : "Add media"}</Button>
                  <button type="button" className="composer-icon-control composer-remove" disabled={isBusy} aria-label="Remove selected media" onClick={removeActive}><Trash2 size={19} /></button>
                </div>
                {draft.media.length > 1 && <>
                  <div className="composer-thumbnails" aria-label="Media order">
                    {draft.media.map((item, index) => <button key={item.id} type="button" disabled={isBusy} className="composer-thumbnail" aria-label={`Select media ${index + 1}`} aria-pressed={item.id === active.id} onClick={() => updateDraft(current => ({...current,activeId:item.id}))}>{item.type === "video" ? <video src={item.preview} muted preload="metadata" playsInline /> : <img src={item.preview} alt="" />}<span>{index + 1}</span></button>)}
                    {!mediaFull && <button type="button" className="composer-thumbnail composer-thumbnail-add" disabled={isBusy} aria-label="Add more media" onClick={() => fileInputRef.current?.click()}><Plus size={23} /></button>}
                  </div>
                  <div className="composer-order-tools"><span>Media {activeIndex + 1} of {draft.media.length}</span><button type="button" className="composer-order-button" disabled={isBusy || activeIndex === 0} onClick={() => moveActive(-1)} aria-label="Move selected media earlier"><ArrowLeft size={16} /> Earlier</button><button type="button" className="composer-order-button" disabled={isBusy || activeIndex === draft.media.length - 1} onClick={() => moveActive(1)} aria-label="Move selected media later">Later <ArrowRight size={16} /></button></div>
                </>}
              </div>
            )}
          </section>

          <fieldset className="composer-panel composer-audience" data-glass="solid">
            <legend className="sr-only">Who can see this?</legend>
            <div className="composer-section-heading"><h2>Who can see this?</h2></div>
            <label className="composer-audience-row">
              <span className="composer-audience-icon"><Globe size={21} /></span><span className="flex-1 min-w-0"><strong>Public</strong><small>Visible to your public audience.</small></span>
              <input name="audience" type="radio" value="public" checked={draft.audience === "public"} disabled={isBusy} onChange={() => updateDraft(current => ({...current,audience:"public"}))} />
            </label>
            <label className="composer-audience-row">
              <span className="composer-audience-icon composer-close-friends"><Star size={20} fill="currentColor" /></span><span className="flex-1 min-w-0"><strong>Close Friends</strong><small>Only people in your list.{closeFriends.data ? ` ${closeFriends.data.length} selected.` : ""}</small></span>
              <input name="audience" type="radio" value="close_friends" checked={draft.audience === "close_friends"} disabled={isBusy || closeFriends.isError || closeFriends.isLoading} onChange={() => updateDraft(current => ({...current,audience:"close_friends"}))} />
            </label>
            {closeFriends.isError ? <button type="button" className="composer-manage" onClick={() => closeFriends.refetch()}>Couldn't load Close Friends. Try again.</button> : <button type="button" className="composer-manage" disabled={isBusy} onClick={() => setShowCloseFriends(true)}>Manage Close Friends <ArrowRight size={16} /></button>}
          </fieldset>
          {createPost.isPending && <p className="composer-submit-status" role="status"><Loader2 size={17} className="animate-spin" /> Sharing your {isReel ? "reel" : "post"}… Keep Prangon open.</p>}
          {!createPost.isPending && isReel && !active && <p className="composer-form-hint">Add a video to share a reel.</p>}
        </div>

        <PhotoEditor item={active} open={showEditor} busy={editingPhoto} onOpenChange={setShowEditor} onEdit={applyPhotoEdit} />
        <Dialog open={showCloseFriends} onOpenChange={setShowCloseFriends}><DialogContent className="max-w-lg max-h-[86dvh] overflow-y-auto"><DialogHeader><DialogTitle>Manage Close Friends</DialogTitle></DialogHeader><CloseFriendsList /></DialogContent></Dialog>
        <Dialog open={showExit} onOpenChange={setShowExit}><DialogContent className="max-w-sm"><DialogHeader><DialogTitle>Leave this draft?</DialogTitle></DialogHeader><p className="text-sm text-muted-foreground">Keep it for this session or discard the current {isReel ? "reel" : "post"} draft.</p><div className="grid gap-2"><Button onClick={() => { sessionDrafts = drafts; sessionType = contentType; navigate("/"); }}>Keep draft</Button><Button variant="outline" onClick={() => { clearDraft(contentType); navigate("/"); }}>Discard this draft</Button><Button variant="ghost" onClick={() => setShowExit(false)}>Keep editing</Button></div></DialogContent></Dialog>
      </div>
    </MainLayout>
  );
};

const Create = () => {
  const { user } = useAuth();
  return <CreateComposer key={user?.id || "signed-out"} />;
};
export default Create;
