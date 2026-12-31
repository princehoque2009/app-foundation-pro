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

  const [pushState, setPushState] = useState<PushSubscriptionState | null>(null);
  const [pushChecking, setPushChecking] = useState(true);
  const [pushBusy, setPushBusy] = useState(false);
  const [testBusy, setTestBusy] = useState(false);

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
          await queryClient.invalidateQueries({ queryKey: ["settings", user?.id] });
          toast({ title: "Device registered", description: "Send a test notification below to verify delivery." });
        } else toast({ title: "Permission needed", description: "Allow Prangon notifications in browser settings.", variant: "destructive" });
      } else {
        await unsubscribeFromPush();
        if (user?.id) { try { localStorage.setItem(`prangon-push-prompt-dismissed:${user.id}`, "1"); } catch {} }
        toast({ title: "Push notifications off on this device" });
      }
    } catch (error) {
      toast({ title: "Couldn’t change push notifications", description: error instanceof Error ? error.message : "Please try again.", variant: "destructive" });
    } finally {
      await refreshState();
      setPushBusy(false);
    }
  };

  const handleTestPush = async () => {
    setTestBusy(true);
    try {
      const result = await sendTestPush();
      if (result.sent > 0) toast({ title: "Test push accepted", description: "Check your device notifications." });
      else if (result.registered === 0) toast({ title: "No registered devices", description: "Enable push on this device to finish registration.", variant: "destructive" });
      else if (result.eligible === 0) toast({ title: "Push disabled", description: "Enable notifications for this account and device.", variant: "destructive" });
      else toast({ title: "Delivery failed", description: result.purged ? "The old device subscription expired. Enable notifications again." : "The browser push service did not accept delivery.", variant: "destructive" });
      if (!result.sent) await refreshState();
    } catch {
      toast({ title: "Push test failed", description: "The notification service could not accept the test.", variant: "destructive" });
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
      {/* Main toggles */}
      <Card>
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
              disabled={(!canEnable && !pushEnabled) || pushChecking || pushBusy}
              checked={pushEnabled}
              onCheckedChange={handlePushToggle}
            />
          </div>
          <p className="mt-3 text-xs text-muted-foreground" role="status">
            {pushChecking ? "Checking notification permission…" : pushState?.reason ||
              (pushEnabled ? "Device registered. Use the test below to check delivery."
                : "Turn this on and allow notifications when prompted.")}
          </p>
          <Button variant="outline" size="sm" className="mt-4" disabled={!pushEnabled || pushBusy || testBusy} onClick={handleTestPush}>
            {testBusy ? "Sending test…" : "Send test notification"}
          </Button>
          {!pushEnabled && !pushChecking && !canEnable && pushState?.supported && <Button variant="ghost" size="sm" className="mt-4" onClick={() => { setPushChecking(true); void refreshState().finally(() => setPushChecking(false)); }}>Check again</Button>}
        </CardContent>
      </Card>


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
