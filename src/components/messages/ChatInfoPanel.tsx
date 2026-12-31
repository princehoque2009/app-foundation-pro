import { useChatMediaUrls } from "@/lib/chatMedia";
import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "@/components/ui/tabs";
import { ScrollArea } from "@/components/ui/scroll-area";
import { VerifiedBadge } from "@/components/ui/VerifiedBadge";
import { Bell, BellOff, UserX, Flag, Trash2, Image as ImageIcon, Film, Link as LinkIcon, ExternalLink, Palette, Pin, Lock, Timer, FileText, Headphones, Star, ArrowUpRight, Loader2 } from "lucide-react";
import { useAuth } from "@/contexts/AuthContext";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { useMessengerSettings } from "@/hooks/useMessengerSettings";
import { formatLastSeen, isUserOnline, type PresenceStatus } from "@/hooks/usePresence";
import { DISAPPEAR_OPTIONS } from "@/hooks/useDisappearingMode";
import type { ChatMessage } from "@/hooks/useChat";
import { attachmentLabel, chatUrls, safeChatUrl } from "@/lib/chatLibrary";

interface Profile {
  id: string;
  username: string;
  display_name?: string;
  avatar_url?: string;
  is_verified?: boolean;
  bio?: string;
}

interface Props {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  friend: Profile;
  conversationId: string | null;
  status?: PresenceStatus;
  onCleared?: () => void;
  onCustomize?: () => void;
  pinnedPreview?: { id: string; label: string } | null;
  onUnpin?: () => void;
  onJumpToPinned?: () => void;
  disappearingSeconds?: number;
  onChangeDisappearing?: (s: number) => void;
  messages: ChatMessage[];
  starredIds: Set<string>;
  onJumpToMessage: (id:string)=>void;
  onOpenMedia: (id:string)=>void;
  onToggleStar: (id:string)=>void;
  hasOlder?: boolean;
  olderLoading?: boolean;
  onLoadOlder?: ()=>void;
}

const dateLabel=(iso:string)=>new Date(iso).toLocaleDateString(undefined,{month:"short",day:"numeric",year:"numeric"});
const EmptyShared=({label}:{label:string})=><p className="text-xs text-muted-foreground py-7 text-center">{label}</p>;

export const ChatInfoPanel = ({ open, onOpenChange, friend, conversationId, status, onCleared, onCustomize, pinnedPreview, onUnpin, onJumpToPinned, disappearingSeconds = 0, onChangeDisappearing,
  messages, starredIds, onJumpToMessage, onOpenMedia, onToggleStar, hasOlder,olderLoading,onLoadOlder }: Props) => {
  const { user } = useAuth();
  const { isChatMuted, muteChat, unmuteChat } = useMessengerSettings();
  const [blocked, setBlocked] = useState(false);
  const [bio, setBio] = useState<string | undefined>(friend.bio);
  const muted = conversationId ? isChatMuted(conversationId) : false;
  const resolveMedia=useChatMediaUrls(open?messages.filter(m=>!m.is_deleted).map(m=>m.media_url):[],user?.id);
  const library=useMemo(()=>{
    const visible=[...messages].reverse().filter(m=>!m.is_deleted&&m.message_type!=="call_log"&&!m.id.startsWith("temp-"));
    return {
      photos:visible.filter(m=>resolveMedia(m.media_url)&&(m.media_type==="image"||m.media_type==="video")),
      files:visible.filter(m=>resolveMedia(m.media_url)&&m.media_type==="file"),
      voice:visible.filter(m=>resolveMedia(m.media_url)&&m.media_type==="audio"),
      starred:visible.filter(m=>starredIds.has(m.id)),
      links:visible.flatMap(m=>chatUrls(m.content).map(url=>({id:m.id,url,date:m.created_at}))),
    };
  },[messages,starredIds,resolveMedia]);
  const jump=(id:string)=>{onOpenChange(false);onJumpToMessage(id);};
  const openMedia=(id:string)=>{onOpenChange(false);onOpenMedia(id);};
  const JumpButton=({id}:{id:string})=>(
    <Button variant="ghost" size="icon" className="h-10 w-10 shrink-0" aria-label="Go to original message" onClick={()=>jump(id)}>
      <ArrowUpRight className="h-4 w-4" />
    </Button>
  );
  // Only fetch profile metadata and our own block state; message contents
  // come from the chat's existing decrypted and locally filtered history.
  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    (async () => {
      const [{ data: prof }, { data: blocks }] = await Promise.all([
        supabase.from("profiles").select("bio").eq("id", friend.id).maybeSingle(),
        user?.id
          ? supabase.from("blocked_users").select("id").eq("user_id", user.id).eq("blocked_user_id", friend.id).maybeSingle()
          : Promise.resolve({ data: null }),
      ]);
      if(cancelled)return;
      setBio(prof?.bio||undefined);
      setBlocked(!!blocks);
    })();
    return()=>{cancelled=true;};
  },[open,friend.id,user?.id]);

  const toggleMute = () => {
    if (!conversationId) return;
    if (muted) unmuteChat(conversationId);
    else muteChat(conversationId);
  };

  const toggleBlock = async () => {
    if (!user?.id) return;
    if (blocked) {
      await supabase.from("blocked_users").delete().eq("user_id", user.id).eq("blocked_user_id", friend.id);
      setBlocked(false);
      toast({ title: "Unblocked", description: `You unblocked @${friend.username}` });
    } else {
      const { error } = await supabase
        .from("blocked_users")
        .insert({ user_id: user.id, blocked_user_id: friend.id });
      if (error) {
        toast({ title: "Could not block", description: error.message, variant: "destructive" });
        return;
      }
      setBlocked(true);
      toast({ title: "Blocked", description: `You blocked @${friend.username}` });
    }
  };

  const handleReport = async () => {
    if (!user?.id) return;
    const { error } = await supabase.from("reports").insert({
      reporter_id: user.id,
      reported_user_id: friend.id,
      report_type: "other",
      description: "Reported an account from a conversation",
    });
    if (error) {
      toast({ title: "Could not report", description: error.message, variant: "destructive" });
      return;
    }
    toast({ title: "Reported", description: "Our team will review this report." });
  };

  const handleClear = async () => {
    if (!conversationId || !user?.id) return;
    if (!confirm("Clear this entire chat? This cannot be undone.")) return;
    // Soft clear: mark all my visible messages as content=null. Real delete needs DELETE policy we don't have.
    // Instead we hide locally by re-fetching from a "cleared_at" stored client-side.
    localStorage.setItem(`chat_cleared_${conversationId}_${user.id}`, new Date().toISOString());
    toast({ title: "Chat cleared", description: "Messages are hidden on your device." });
    onCleared?.();
    onOpenChange(false);
  };

  const online = isUserOnline(status);

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent side="right" className="w-full sm:max-w-md p-0 overflow-hidden flex flex-col">
        <SheetHeader className="px-5 pt-6 pb-3 border-b">
          <SheetTitle>Chat info</SheetTitle>
        </SheetHeader>

        <ScrollArea className="flex-1">
          <div className="px-5 py-5 flex flex-col items-center text-center">
            <div className="rounded-full p-[3px] bg-coral-gradient">
              <Avatar className="h-24 w-24 border-4 border-background">
                <AvatarImage src={friend.avatar_url || ""} />
                <AvatarFallback className="text-2xl">
                  {friend.display_name?.[0] || friend.username?.[0]}
                </AvatarFallback>
              </Avatar>
            </div>
            <div className="mt-3 flex items-center gap-1">
              <h3 className="text-lg font-semibold">{friend.display_name || friend.username}</h3>
              {friend.is_verified && <VerifiedBadge size="sm" />}
            </div>
            <p className="text-sm text-muted-foreground">@{friend.username}</p>
            <p className={`text-xs mt-1 ${online ? "text-green-500 font-medium" : "text-muted-foreground"}`}>
              {formatLastSeen(status)}
            </p>
            {bio && <p className="text-sm mt-3 text-foreground/90 max-w-xs">{bio}</p>}

            <div className="flex gap-2 mt-4">
              <Button variant="outline" asChild className="rounded-full">
                <Link to={`/profile/${friend.id}`}>View profile</Link>
              </Button>
            </div>
          </div>

          <div className="px-5 space-y-1">
            {/* Encryption banner */}
            <div className="flex items-start gap-3 py-3 border-b">
              <div className="h-9 w-9 rounded-full bg-emerald-500/15 text-emerald-500 flex items-center justify-center shrink-0">
                <Lock className="h-4 w-4" />
              </div>
              <div className="flex-1 min-w-0">
                <p className="text-sm font-semibold">Message encryption</p>
                <p className="text-xs text-muted-foreground">
                  Text messages use client-side encryption. Search and the shared library use messages already loaded on your device.
                </p>
              </div>
            </div>

            {/* Disappearing messages */}
            {onChangeDisappearing && (
              <div className="py-3 border-b">
                <div className="flex items-center gap-3 mb-2">
                  <div className="h-9 w-9 rounded-full bg-coral-accent/15 text-coral-accent flex items-center justify-center shrink-0">
                    <Timer className="h-4 w-4" />
                  </div>
                  <div className="flex-1">
                    <p className="text-sm font-semibold">Disappearing messages</p>
                    <p className="text-[11px] text-muted-foreground">
                      Hide messages older than the selected window on this device.
                    </p>
                  </div>
                </div>
                <div className="flex flex-wrap gap-1.5 pl-12">
                  {DISAPPEAR_OPTIONS.map((opt) => (
                    <button
                      key={opt.value}
                      onClick={() => onChangeDisappearing(opt.value)}
                      className={
                        "text-xs font-semibold px-3 py-1.5 rounded-full transition " +
                        (disappearingSeconds === opt.value
                          ? "bg-coral-gradient text-white"
                          : "bg-muted text-muted-foreground hover:bg-muted/80")
                      }
                    >
                      {opt.label}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {onCustomize && (
              <button
                onClick={onCustomize}
                className="w-full flex items-center gap-3 py-3 border-b text-left"
              >
                <Palette className="h-5 w-5" />
                <span className="text-sm font-medium">Customize chat</span>
                <span className="ml-auto text-[11px] text-muted-foreground">Theme · Nickname · Reactions</span>
              </button>
            )}

            {pinnedPreview && (
              <div className="w-full flex items-center gap-3 py-3 border-b">
                <Pin className="h-5 w-5 text-primary" />
                <button
                  onClick={() => { onJumpToPinned?.(); onOpenChange(false); }}
                  className="flex-1 min-w-0 text-left"
                >
                  <p className="text-xs text-muted-foreground">Pinned message</p>
                  <p className="text-sm font-medium truncate">{pinnedPreview.label}</p>
                </button>
                {onUnpin && (
                  <button onClick={onUnpin} className="text-xs text-muted-foreground hover:text-foreground">
                    Unpin
                  </button>
                )}
              </div>
            )}

            <button
              onClick={toggleMute}
              className="w-full flex items-center justify-between py-3 border-b"
            >
              <div className="flex items-center gap-3">
                {muted ? <BellOff className="h-5 w-5" /> : <Bell className="h-5 w-5" />}
                <span className="text-sm font-medium">Mute notifications</span>
              </div>
              <Switch checked={muted} onCheckedChange={toggleMute} />
            </button>

            <button
              onClick={toggleBlock}
              className="w-full flex items-center gap-3 py-3 border-b text-left"
            >
              <UserX className="h-5 w-5 text-destructive" />
              <span className="text-sm font-medium text-destructive">
                {blocked ? "Unblock user" : "Block user"}
              </span>
            </button>

            <button
              onClick={handleReport}
              className="w-full flex items-center gap-3 py-3 border-b text-left"
            >
              <Flag className="h-5 w-5" />
              <span className="text-sm font-medium">Report</span>
            </button>

            <button
              onClick={handleClear}
              className="w-full flex items-center gap-3 py-3 border-b text-left"
            >
              <Trash2 className="h-5 w-5 text-destructive" />
              <span className="text-sm font-medium text-destructive">Clear chat</span>
            </button>
          </div>

          <div className="px-5 pt-5 pb-10">
            <div className="flex items-center justify-between gap-2 mb-3">
              <h4 className="text-sm font-semibold">Shared library</h4>
              <span className="text-xs text-muted-foreground">Loaded chat history</span>
            </div>
            <Tabs defaultValue="media">
              <TabsList className="flex justify-start h-auto overflow-x-auto no-scrollbar max-w-full w-full rounded-xl bg-muted/45 p-1 gap-1">
                <TabsTrigger value="media" className="text-xs shrink-0 px-2.5 h-9 data-[state=active]:bg-background"><ImageIcon className="h-3.5 w-3.5 mr-1" />Media {library.photos.length?library.photos.length:""}</TabsTrigger>
                <TabsTrigger value="links" className="text-xs shrink-0 px-2.5 h-9 data-[state=active]:bg-background"><LinkIcon className="h-3.5 w-3.5 mr-1" />Links {library.links.length?library.links.length:""}</TabsTrigger>
                <TabsTrigger value="files" className="text-xs shrink-0 px-2.5 h-9 data-[state=active]:bg-background"><FileText className="h-3.5 w-3.5 mr-1" />Files {library.files.length?library.files.length:""}</TabsTrigger>
                <TabsTrigger value="voice" className="text-xs shrink-0 px-2.5 h-9 data-[state=active]:bg-background"><Headphones className="h-3.5 w-3.5 mr-1" />Voice {library.voice.length?library.voice.length:""}</TabsTrigger>
                <TabsTrigger value="starred" className="text-xs shrink-0 px-2.5 h-9 data-[state=active]:bg-background"><Star className="h-3.5 w-3.5 mr-1" />Starred {library.starred.length?library.starred.length:""}</TabsTrigger>
              </TabsList>
              <TabsContent value="media" className="mt-3">
                {!library.photos.length?<EmptyShared label="No shared photos or videos in loaded messages."/>:(
                  <div className="grid grid-cols-3 gap-1.5">
                    {library.photos.map(m=>(
                      <button key={m.id} onClick={()=>openMedia(m.id)} aria-label={m.media_type==="video"?"Open shared video":"Open shared photo"} className="relative aspect-square overflow-hidden rounded-lg bg-muted/60 hover:opacity-85 focus-visible:ring-2 focus-visible:ring-primary">
                        {m.media_type==="image"?<img src={resolveMedia(m.media_url)!} alt="" loading="lazy" className="w-full h-full object-cover"/>:
                          <><video src={resolveMedia(m.media_url)!} preload="metadata" muted playsInline className="w-full h-full object-cover"/><Film className="absolute bottom-1.5 right-1.5 h-5 w-5 text-white bg-black/60 p-1 rounded"/></>}
                      </button>
                    ))}
                  </div>
                )}
              </TabsContent>
              <TabsContent value="links" className="mt-3 space-y-1">
                {!library.links.length?<EmptyShared label="No shared links in loaded messages."/>:library.links.map(l=>(
                  <div key={`${l.id}:${l.url}`} className="flex items-center rounded-lg border border-border/60 hover:bg-muted/40">
                    <a href={l.url} target="_blank" rel="noopener noreferrer" className="min-w-0 flex-1 flex items-center gap-2 p-2.5">
                      <span className="h-9 w-9 rounded-lg bg-muted flex items-center justify-center shrink-0"><LinkIcon className="h-4 w-4"/></span>
                      <span className="min-w-0">
                        <span className="block text-sm font-medium truncate">{new URL(l.url).hostname}</span>
                        <span className="block text-[11px] text-muted-foreground truncate">{l.url}</span>
                        <span className="block text-[10px] text-muted-foreground">{dateLabel(l.date)}</span>
                      </span>
                    </a>
                    <JumpButton id={l.id}/>
                  </div>
                ))}
              </TabsContent>
              <TabsContent value="files" className="mt-3 space-y-1">
                {!library.files.length?<EmptyShared label="No file attachments in loaded messages."/>:library.files.map(m=>(
                  <div key={m.id} className="flex items-center border border-border/60 rounded-lg">
                    <a href={resolveMedia(m.media_url)!} target="_blank" rel="noopener noreferrer" className="min-w-0 flex flex-1 items-center gap-2 p-2.5 hover:bg-muted/40 rounded-lg">
                      <span className="h-9 w-9 rounded-lg bg-muted shrink-0 flex items-center justify-center"><FileText className="h-4 w-4"/></span>
                      <span className="flex-1 min-w-0"><span className="block truncate text-sm font-semibold">{attachmentLabel(m.media_url)}</span><span className="block text-xs text-muted-foreground">{dateLabel(m.created_at)}</span></span>
                      <ExternalLink className="h-4 w-4 shrink-0 text-muted-foreground"/>
                    </a>
                    <JumpButton id={m.id}/>
                  </div>
                ))}
              </TabsContent>
              <TabsContent value="voice" className="mt-3 space-y-2">
                {!library.voice.length?<EmptyShared label="No voice messages in loaded history."/>:library.voice.map(m=>(
                  <div key={m.id} className="rounded-lg border border-border/60 p-2">
                    <div className="flex items-center gap-2"><Headphones className="h-4 w-4 text-muted-foreground"/><span className="text-xs flex-1 text-muted-foreground">{dateLabel(m.created_at)}</span><JumpButton id={m.id}/></div>
                    <audio controls preload="none" src={resolveMedia(m.media_url)!} className="w-full max-w-full h-10" aria-label="Play shared voice message"/>
                  </div>
                ))}
              </TabsContent>
              <TabsContent value="starred" className="mt-3 space-y-1">
                {!library.starred.length?<EmptyShared label="Star a message to find it quickly here."/>:library.starred.map(m=>(
                  <div key={m.id} className="rounded-lg border border-border/60 flex items-center">
                    <button className="flex-1 min-w-0 p-3 text-left hover:bg-muted/40 rounded-lg" onClick={()=>jump(m.id)}>
                      <p className="text-xs text-primary font-medium">{m.sender_id===user?.id?"You":friend.display_name||friend.username} · {dateLabel(m.created_at)}</p>
                      <p className="text-sm truncate mt-1">{m.content||(m.media_type==='file'?attachmentLabel(m.media_url):m.media_type?`Shared ${m.media_type}`:"Message")}</p>
                    </button>
                    <Button variant="ghost" size="icon" onClick={()=>onToggleStar(m.id)} className="h-10 w-10 shrink-0" aria-label="Remove star"><Star className="h-4 w-4 fill-primary text-primary"/></Button>
                  </div>
                ))}
              </TabsContent>
            </Tabs>
            {hasOlder&&onLoadOlder&&<Button variant="outline" size="sm" className="w-full mt-5" onClick={onLoadOlder} disabled={olderLoading}>{olderLoading?<Loader2 className="h-4 w-4 animate-spin mr-2"/>:null}Load older messages</Button>}
          </div>
        </ScrollArea>
      </SheetContent>
    </Sheet>
  );
};
