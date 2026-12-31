import { useEffect, useState } from "react";
import { BellRing, X } from "lucide-react";
import { Link, useLocation } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { Button } from "@/components/ui/button";
import { getPushSubscriptionState, subscribeToPush, type PushSubscriptionState } from "@/lib/push";
import { toast } from "@/hooks/use-toast";

const SNOOZE_MS = 7 * 24 * 60 * 60 * 1000;

/** Global opt-in after sign-in. Permission is requested only by an explicit
 * button gesture; dismissals snooze for a week, deliberate opt-outs persist. */
export const PushEnrollmentNotice = () => {
  const { user } = useAuth();
  const { pathname, search } = useLocation();
  const [state, setState] = useState<PushSubscriptionState | null>(null);
  const [dismissed, setDismissed] = useState(true);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    setState(null);
    setDismissed(true);
    if (!user?.id || user.is_anonymous) return;
    const snoozeKey = `prangon-push-prompt-snooze:${user.id}`;
    const optoutKey = `prangon-push-prompt-optout:${user.id}`;
    const isSuppressed = () => {
      try {
        return localStorage.getItem(optoutKey) === "1" || Number(localStorage.getItem(snoozeKey) || 0) > Date.now();
      } catch { return false; }
    };
    if (isSuppressed()) return;
    let active = true;
    const refresh = () => {
      if (isSuppressed()) { if (active) setDismissed(true); return; }
      void getPushSubscriptionState().then(next => {
        if (active && !isSuppressed()) { setState(next); setDismissed(false); }
      });
    };
    const timer = window.setTimeout(refresh, 3000);
    window.addEventListener("focus", refresh);
    return () => { active = false; clearTimeout(timer); window.removeEventListener("focus", refresh); };
  }, [user?.id, user?.is_anonymous, pathname]);

  const dismiss = () => {
    if (user?.id) {
      try { localStorage.setItem(`prangon-push-prompt-snooze:${user.id}`, String(Date.now() + SNOOZE_MS)); } catch {}
    }
    setDismissed(true);
  };

  const installNeeded = !state?.supported && (state?.reason || "").includes("Home Screen");
  const canEnroll = Boolean(state?.setup && state.permission !== "denied");
  if (dismissed || !state || state.subscribed || (!canEnroll && !installNeeded) ||
      pathname === "/auth" || pathname === "/suspended" || pathname === "/messages" && /(?:call|friend|conversation)=/.test(search) ||
      pathname === "/settings" && search.includes("section=notifications")) return null;

  const enable = async () => {
    setBusy(true);
    try {
      const enabled = await subscribeToPush(state.setup);
      if (enabled) {
        toast({ title: "Device registered", description: "You'll receive alerts even when Prangon is closed." });
        setDismissed(true);
      } else toast({ title: "Allow notifications to continue", description: "You can change permission in browser settings.", variant: "destructive" });
    } catch (error) {
      toast({ title: "Couldn’t enable push", description: error instanceof Error ? error.message : "Try again from notification settings.", variant: "destructive" });
    } finally {
      setBusy(false);
      setState(await getPushSubscriptionState());
    }
  };

  return (
    <section className="fixed z-40 left-3 right-3 sm:left-auto sm:right-6 sm:w-[min(420px,calc(100vw-3rem))] rounded-2xl border border-border bg-card shadow-xl px-3 py-3 flex gap-3 items-start" style={{ bottom: "calc(84px + env(safe-area-inset-bottom, 0px))" }} aria-label="Set up push notifications">
      <div className="h-10 w-10 rounded-xl bg-primary/10 text-primary flex items-center justify-center shrink-0"><BellRing size={20} aria-hidden="true" /></div>
      <div className="min-w-0 flex-1">
        <p className="font-semibold text-sm">{installNeeded ? "Get Prangon alerts on iPhone" : state.needsRepair ? "Finish setting up notifications" : "Don't miss calls or messages"}</p>
        <p className="text-xs text-muted-foreground mt-1">{installNeeded ? state.reason : "Receive calls, messages and activity alerts even when Prangon is closed."}</p>
        <div className="mt-3 flex flex-wrap gap-2 items-center">
          {canEnroll && <Button size="sm" disabled={busy} onClick={() => void enable()}>{busy ? "Enabling…" : "Enable notifications"}</Button>}
          <Link className="text-xs font-medium text-primary hover:underline px-1 py-2" to="/settings?section=notifications">{installNeeded ? "Notification setup" : "Settings"}</Link>
        </div>
      </div>
      <button className="shrink-0 text-muted-foreground p-2" aria-label="Remind me later" onClick={dismiss}><X size={18} aria-hidden="true" /></button>
    </section>
  );
};
