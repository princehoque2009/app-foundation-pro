import { getWebPreview, setWebPreview, clearWebMessageNotifications } from "@/lib/richWebPush";
import { isNativeAndroid } from "@/lib/platform";
import { useEffect, useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "@/hooks/use-toast";
import {
  getPushSubscriptionState,
  subscribeToPush,
  unsubscribeFromPush,
  sendTestPush,
  type PushSubscriptionState,
} from "@/lib/push";
import { Bell, Mail, Heart, MessageCircle, UserPlus, Users, AtSign, Eye } from "lucide-react";


export const NotificationSettings = () => {
  const { user } = useAuth();
  const queryClient = useQueryClient();

  const { data: settings } = useQuery({
    queryKey: ["settings", user?.id],
    queryFn: async () => {
      const { data, error } = await supabase
        .from("user_settings")
        .select("*")
        .eq("user_id", user?.id)
        .maybeSingle();
      if (error) throw error;
      return data;
    },
    enabled: !!user?.id,
  });

  const updateSettingMutation = useMutation({
    mutationFn: async (updates: any) => {
      const { data: existingSettings } = await supabase
        .from("user_settings")
        .select("*")
        .eq("user_id", user?.id)
        .maybeSingle();

      if (existingSettings) {
        const { error } = await supabase
          .from("user_settings")
          .update(updates)
          .eq("user_id", user?.id);
        if (error) throw error;
      } else {
        const { error } = await supabase
          .from("user_settings")
          .insert({ user_id: user?.id, ...updates });
        if (error) throw error;
      }
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["settings", user?.id] });
      toast({ title: "Settings updated", description: "Notification preferences saved." });
    },
  });

  const [preview, setPreview] = useState(() => getWebPreview(user?.id));
  useEffect(() => { setPreview(getWebPreview(user?.id)); }, [user?.id]);
  const togglePreview = (value: boolean) => {
    if (!user?.id) return;
    try {
      setWebPreview(user.id, value);
      setPreview(value);
      if (!value) void clearWebMessageNotifications().catch(() => {});
    } catch { toast({ title: "Couldn’t save preview setting", variant: "destructive" }); }
  };
  const [pushState, setPushState] = useState<PushSubscriptionState | null>(null);
  const [pushChecking, setPushChecking] = useState(true);
  const [pushBusy, setPushBusy] = useState(false);
  const [testBusy, setTestBusy] = useState(false);
  const [repairBusy, setRepairBusy] = useState(false);
  const [testStatus, setTestStatus] = useState<{ detail: string; ok: boolean } | null>(null);

  const refreshState = async () => {
    const state = await getPushSubscriptionState();
    setPushState(state);
    return state;
  };

  useEffect(() => {
    let active = true;
    const refresh = () => {
      setPushChecking(true);
      getPushSubscriptionState().then(state => { if (active) setPushState(state); })
        .finally(() => { if (active) setPushChecking(false); });
    };
    refresh();
    window.addEventListener("focus", refresh);
    return () => { active = false; window.removeEventListener("focus", refresh); };
  }, [user?.id]);

  const handlePushToggle = async (checked: boolean) => {
    setPushBusy(true);
    try {
      if (checked) {
        const ok = await subscribeToPush(pushState?.setup);
        if (ok) {
          if (user?.id) { try { localStorage.removeItem(`prangon-push-prompt-optout:${user.id}`); } catch {} }
          await queryClient.invalidateQueries({ queryKey: ["settings", user?.id] });
          toast({ title: "Device registered", description: "Send a test notification below to verify delivery." });
        } else toast({ title: "Permission needed", description: "Allow Prangon notifications in browser settings.", variant: "destructive" });
      } else {
        togglePreview(false);
        await unsubscribeFromPush();
        if (user?.id) { try { localStorage.setItem(`prangon-push-prompt-optout:${user.id}`, "1"); } catch {} }
        toast({ title: "Push notifications off on this device" });
      }
    } catch (error) {
      toast({ title: "Couldn’t change push notifications", description: error instanceof Error ? error.message : "Please try again.", variant: "destructive" });
    } finally {
      await refreshState();
      setPushBusy(false);
    }
  };

  const handleRepair = async () => {
    setRepairBusy(true);
    setTestStatus(null);
    try {
      const repaired = await subscribeToPush(undefined, true);
      if (!repaired) throw new Error("Allow notification permission first.");
      if (user?.id) { try { localStorage.removeItem(`prangon-push-prompt-optout:${user.id}`); } catch {} }
      await queryClient.invalidateQueries({ queryKey: ["settings", user?.id] });
      setTestStatus({ detail: "This device was re-registered using the current push key. Send another test notification.", ok: true });
      toast({ title: "Device repaired", description: "Send a test notification to check delivery." });
    } catch (error) {
      const detail = error instanceof Error ? error.message : "Try again after reopening Prangon.";
      setTestStatus({ detail, ok: false });
      toast({ title: "Device repair failed", description: detail, variant: "destructive" });
    } finally {
      await refreshState();
      setRepairBusy(false);
    }
  };

  const handleTestPush = async () => {
    setTestBusy(true);
    setTestStatus(null);
    try {
      const result = await sendTestPush(pushState?.deviceId);
      const codes = result.failureCodes || {};
      let detail: string;
      if (result.sent > 0) detail = "The push provider accepted delivery to this device. Check your system notifications.";
      else if (result.registered === 0) detail = "This device is not registered on the server. Repair this device or enable notifications again.";
      else if (result.eligible === 0) detail = "Notifications are disabled for this account or device. Enable push first.";
      else if (codes.vapid_mismatch) detail = "The push provider rejected this device's old registration key. Tap Repair this device, then test again.";
      else if (codes.invalid_jwt) detail = "The push provider rejected the server's authentication token. This requires a server-side fix.";
      else if (codes.provider_auth) detail = "The push provider rejected authentication. Repair this device once, then retry. If it still fails, contact support.";
      else if (result.purged || codes.expired_subscription) detail = "This device's push subscription expired. Tap Repair this device.";
      else if (codes.rate_limited) detail = "The push provider is rate limiting requests. Wait a few minutes before retrying.";
      else if (codes.provider_unavailable) detail = "The push provider is temporarily unavailable. Please try later.";
      else if (codes.invalid_subscription) detail = "The push provider rejected this device subscription. Repair this device and retry.";
      else detail = "The browser push service did not accept delivery. Repair this device and try again.";
      setTestStatus({ detail, ok: result.sent > 0 });
      toast({ title: result.sent > 0 ? "Test push accepted" : "Test push not delivered", description: detail, ...(result.sent ? {} : { variant: "destructive" as const }) });
      if (!result.sent) await refreshState();
    } catch (error) {
      const detail = error instanceof Error ? error.message : "The notification service could not accept the test.";
      setTestStatus({ detail, ok: false });
      toast({ title: "Push test failed", description: detail, variant: "destructive" });
    } finally { setTestBusy(false); }
  };

  const canEnable = Boolean(pushState?.supported && pushState.setup && pushState.permission !== "denied");
  const pushEnabled = Boolean(pushState?.subscribed && (settings?.notifications_enabled ?? true));

  const toggleItems = [
    { icon: Heart, label: "Likes", desc: "When someone likes your post", color: "text-foreground" },
    { icon: MessageCircle, label: "Comments", desc: "When someone comments on your post", color: "text-foreground" },
    { icon: AtSign, label: "Mentions", desc: "When someone mentions you", color: "text-foreground" },
    { icon: UserPlus, label: "Friend Requests", desc: "New friend requests and accepts", color: "text-foreground" },
    { icon: Eye, label: "Story Activity", desc: "Views and reactions to your stories", color: "text-foreground" },
    { icon: Users, label: "Circle Activity", desc: "Posts and joins in your circles", color: "text-foreground" },
  ];

  return (
    <div className="space-y-6">
      {/* Native Android uses its own secure local UI, not Chrome Web Push. */}
      {isNativeAndroid ? <Card>
        <CardHeader><CardTitle className="text-base">Android notifications</CardTitle>
          <CardDescription>Messages, calls and activity appear in your inbox and update while Prangon is running. Background push when the Android app is fully closed requires native notification setup and is not available in this version.</CardDescription>
        </CardHeader>
      </Card> : <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Bell className="h-5 w-5 text-foreground" />
            Push Notifications
          </CardTitle>
          <CardDescription>
            {pushChecking ? "Checking this device…" : pushState?.supported ? "Get alerts on this device even when Prangon is closed." : pushState?.reason || "Push is unavailable in this browser."}
          </CardDescription>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <Label htmlFor="push">Enable push notifications</Label>
            <Switch
              id="push"
              disabled={(!canEnable && !pushEnabled) || pushChecking || pushBusy || repairBusy || testBusy}
              checked={pushEnabled}
              onCheckedChange={handlePushToggle}
            />
          </div>
          <div className="mt-5 pt-4 border-t flex items-start justify-between gap-4">
            <div>
              <Label htmlFor="message-preview">Show message previews</Label>
              <p className="mt-1 text-xs text-muted-foreground">Optional: show exact message text in system alerts while Prangon is open and visible. Anyone near your screen could read it. Closed tabs receive private, generic alerts.</p>
            </div>
            <Switch id="message-preview" checked={preview} disabled={!pushEnabled} onCheckedChange={togglePreview} />
          </div>
          <p className="mt-3 text-xs text-muted-foreground" role="status">
            {pushChecking ? "Checking notification permission…" : pushState?.reason ||
              (pushEnabled ? "Device registered. Use the test below to check delivery."
                : "Turn this on and allow notifications when prompted.")}
          </p>
          <Button variant="outline" size="sm" className="mt-4" disabled={!pushEnabled || !pushState?.deviceId || pushBusy || testBusy || repairBusy || pushChecking} onClick={handleTestPush}>
            {testBusy ? "Sending test…" : "Send test notification"}
          </Button>
          {canEnable && <Button variant="outline" size="sm" className="mt-4 ml-2" disabled={pushChecking || pushBusy || testBusy || repairBusy} onClick={() => void handleRepair()}>
            {repairBusy ? "Repairing…" : "Repair this device"}
          </Button>}
          {testStatus && <p role="status" className={`mt-3 text-sm ${testStatus.ok ? "text-muted-foreground" : "text-destructive"}`}>{testStatus.detail}</p>}
          {!pushEnabled && !pushChecking && !canEnable && pushState?.supported && <Button variant="ghost" size="sm" className="mt-4" onClick={() => { setPushChecking(true); void refreshState().finally(() => setPushChecking(false)); }}>Check again</Button>}
        </CardContent>
      </Card>}


      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <Mail className="h-5 w-5 text-foreground" />
            Email Notifications
          </CardTitle>
          <CardDescription>Control which emails you receive</CardDescription>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <Label htmlFor="email">Enable email notifications</Label>
            <Switch
              id="email"
              checked={settings?.email_notifications ?? true}
              onCheckedChange={(checked) =>
                updateSettingMutation.mutate({ email_notifications: checked })
              }
            />
          </div>
        </CardContent>
      </Card>

      {/* Activity-based toggles (visual only for now) */}
      <Card>
        <CardHeader>
          <CardTitle className="text-base">Activity Notifications</CardTitle>
          <CardDescription>Supported activity types. Individual activity preferences are not available yet.</CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {toggleItems.map((item, i) => (
            <div key={i} className="flex items-center justify-between">
              <div className="flex items-center gap-3">
                <item.icon className={`h-4 w-4 ${item.color}`} />
                <div>
                  <p className="text-sm font-medium">{item.label}</p>
                  <p className="text-xs text-muted-foreground">{item.desc}</p>
                </div>
              </div>
              <span className="text-xs text-muted-foreground">Included</span>
            </div>
          ))}
        </CardContent>
      </Card>
    </div>
  );
};
