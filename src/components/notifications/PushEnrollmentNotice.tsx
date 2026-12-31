import { useEffect, useState } from "react";
import { BellRing, X } from "lucide-react";
import { Link } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { Button } from "@/components/ui/button";
import { getPushSubscriptionState, subscribeToPush, type PushSubscriptionState } from "@/lib/push";
import { toast } from "@/hooks/use-toast";

/** A discoverable opt-in after login, without unsolicited browser permission dialogs. */
export const PushEnrollmentNotice = () => {
  const { user } = useAuth();
  const [state, setState] = useState<PushSubscriptionState | null>(null);
  const [dismissed, setDismissed] = useState(true);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!user?.id || user.is_anonymous) return;
    let active = true;
    const key = `prangon-push-prompt-dismissed:${user.id}`;
    try { if (localStorage.getItem(key)) return; } catch { /* storage may be unavailable */ }
    setDismissed(false);
    getPushSubscriptionState().then(next => { if (active) setState(next); });
    return () => { active = false; };
  }, [user?.id, user?.is_anonymous]);

  const dismiss = () => {
    if (user?.id) {
      try { localStorage.setItem(`prangon-push-prompt-dismissed:${user.id}`, "1"); } catch { /* no-op */ }
    }
    setDismissed(true);
  };
  if (dismissed || !state || state.subscribed || !state.setup || state.permission === "denied") return null;

  const enable = async () => {
    setBusy(true);
    try {
      const enabled = await subscribeToPush(state.setup);
      if (enabled) {
        toast({ title: "Device registered", description: "You're ready to receive notifications." });
        dismiss();
      } else toast({ title: "Allow notifications to continue", description: "You can change permission in browser settings.", variant: "destructive" });
    } catch (error) {
      toast({ title: "Couldn’t enable push", description: error instanceof Error ? error.message : "Try again from notification settings.", variant: "destructive" });
    } finally {
      setBusy(false);
      setState(await getPushSubscriptionState());
    }
  };

  return (
    <section className="rounded-2xl border border-border bg-card px-3 py-3 flex gap-3 items-start" aria-label="Set up push notifications">
      <div className="h-9 w-9 rounded-xl bg-primary/10 text-primary flex items-center justify-center shrink-0"><BellRing size={19} aria-hidden="true" /></div>
      <div className="min-w-0 flex-1">
        <p className="font-semibold text-sm">{state.needsRepair ? "Finish setting up notifications" : "Don't miss a message"}</p>
        <p className="text-xs text-muted-foreground mt-1">Receive alerts even when Prangon is closed.</p>
        <div className="mt-2.5 flex flex-wrap gap-2 items-center">
          <Button size="sm" disabled={busy} onClick={() => void enable()}>{busy ? "Enabling…" : "Enable notifications"}</Button>
          <Link className="text-xs text-muted-foreground hover:text-primary" to="/settings?section=notifications">Settings</Link>
        </div>
      </div>
      <button className="shrink-0 text-muted-foreground p-1" aria-label="Dismiss push notification setup" onClick={dismiss}><X size={17} aria-hidden="true" /></button>
    </section>
  );
};
