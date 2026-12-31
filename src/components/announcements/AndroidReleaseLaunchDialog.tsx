import { useEffect, useState } from "react";
import { Download, Bell, Smartphone, Compass } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { useLocation } from "react-router-dom";
import { Dialog, DialogContent, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { useAuth } from "@/contexts/AuthContext";
import { useCall } from "@/contexts/CallContext";
import { androidRelease, isAndroidReleaseAvailable } from "@/lib/androidRelease";
import { isNativeAndroid } from "@/lib/platform";

const seenKey = `prangon-android-launch-seen:${androidRelease.version}`;
const features = [
  { Icon: Compass, title: "Your Prangon, on Android", description: "The familiar feed, chats, stories and Circles in one app." },
  { Icon: Bell, title: "Stay in the loop", description: "Enable Android notifications when prompted." },
  { Icon: Smartphone, title: "Same account", description: "Continue with your existing Prangon account." },
];

export function AndroidReleaseLaunchDialog() {
  const { pathname } = useLocation();
  const { loading } = useAuth();
  const { callStatus, incomingCall, currentCall } = useCall();
  const [dismissed, setDismissed] = useState(() => { try { return localStorage.getItem(seenKey) === "1"; } catch { return false; } });
  const [open, setOpen] = useState(false);
  const { data: available } = useQuery({ queryKey: ["android-release", androidRelease.sha256], queryFn: isAndroidReleaseAvailable,
    enabled: !isNativeAndroid && !dismissed && androidRelease.enabled, staleTime: 5 * 60 * 1000, retry: false });
  // The launch notice should never interrupt a chat, call, composing, or a
  // sensitive account flow. Show it on the next safe landing page instead.
  const safe = !isNativeAndroid && !loading && !incomingCall && !currentCall && callStatus === "idle" && ["/", "/auth", "/menu"].includes(pathname);
  useEffect(() => {
    if (!safe || dismissed || !available || open) return;
    const timer = window.setInterval(() => {
      if (document.visibilityState !== "visible" || document.querySelector('[role="dialog"][data-state="open"], [aria-modal="true"]')) return;
      const focused = document.activeElement;
      if (focused?.matches('input, textarea, select, [contenteditable="true"]')) return;
      setOpen(true); window.clearInterval(timer);
    }, 1400);
    return () => window.clearInterval(timer);
  }, [safe, dismissed, available, open]);
  const dismiss = () => { try { localStorage.setItem(seenKey, "1"); } catch {} setDismissed(true); setOpen(false); };
  if (!safe || dismissed || !available || !open) return null;
  return <Dialog open onOpenChange={next => { if (!next) dismiss(); }}>
    <DialogContent className="!m-0 !gap-0 !p-0 !bg-card !bg-none w-[calc(100%-24px)] max-w-[565px] max-h-[90dvh] overflow-y-auto rounded-[28px] border-border/80">
      <div className="relative bg-primary/[0.08] px-6 pt-8 pb-6 sm:px-9 sm:pt-9 sm:pb-7">
        <img src="/pwa-icon-192.png" alt="" className="h-16 w-16 rounded-2xl object-cover mb-5 border border-primary/15" />
        <p className="text-xs font-bold uppercase tracking-[0.12em] text-primary mb-2">Now available · Android</p>
        <DialogTitle className="text-[30px] sm:text-[38px] font-bold leading-[1.08] tracking-tight">Meet Prangon for Android.</DialogTitle>
        <DialogDescription className="text-[15px] leading-relaxed mt-3 text-muted-foreground">Your social world, now in an installable Android app. Download the official APK and sign in with the account you already use.</DialogDescription>
      </div>
      <div className="px-6 py-6 sm:px-9 space-y-4">
        <div className="grid gap-3">
          {features.map(({ Icon, title, description }) => <div className="flex items-start gap-3" key={title}>
            <div className="h-9 w-9 rounded-xl bg-muted flex items-center justify-center shrink-0"><Icon size={18} aria-hidden="true" /></div>
            <div><p className="text-sm font-semibold leading-tight">{title}</p><p className="text-xs text-muted-foreground mt-1">{description}</p></div>
          </div>)}
        </div>
        <a href={androidRelease.url} download={androidRelease.filename} onClick={dismiss} className="flex min-h-12 w-full items-center justify-center gap-2 rounded-2xl bg-primary text-primary-foreground font-semibold px-4 py-3 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"><Download size={19} aria-hidden="true" /> Download for Android</a>
        <p className="text-center text-xs text-muted-foreground">Version {androidRelease.version} · Android 7+ · {(androidRelease.bytes / (1024 * 1024)).toFixed(1)} MB</p>
        <button onClick={dismiss} className="w-full min-h-9 text-sm font-medium text-muted-foreground rounded-xl">Maybe later</button>
      </div>
    </DialogContent>
  </Dialog>;
}
