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

  const [pushSupported, setPushSupported] = useState(true);
  const [permission, setPermission] = useState<NotificationPermission>("default");
  const [pushChecking, setPushChecking] = useState(true);
  const [pushSubscribed, setPushSubscribed] = useState(false);
  const [pushBusy, setPushBusy] = useState(false);

  useEffect(() => {
    let active = true;
    getPushSubscriptionState().then((state) => {
      if (!active) return;
      setPushSupported(state.supported);
      setPushSubscribed(state.subscribed);
      setPermission(state.permission);
    }).catch(() => { if (active) setPushSubscribed(false); })
      .finally(() => { if (active) setPushChecking(false); });
    return () => { active = false; };
  }, [user?.id]);

  const handlePushToggle = async (checked: boolean) => {
    setPushBusy(true);
    try {
      if (checked) {
        const ok = await subscribeToPush();
        setPushSubscribed(ok);
        if (ok) {
          await updateSettingMutation.mutateAsync({ notifications_enabled: true });
          toast({ title: "Push notifications on", description: "This device will now receive alerts." });
        } else {
          toast({
            title: "Permission needed",
            description: "Allow notifications in your browser settings to enable push.",
            variant: "destructive",
          });
        }
      } else {
        await unsubscribeFromPush();
        setPushSubscribed(false);
        toast({ title: "Push notifications off" });
      }
    } catch (error) {
      toast({ title: "Couldn’t change push notifications", description: "Please try again or check browser settings.", variant: "destructive" });
      const state = await getPushSubscriptionState().catch(() => null);
      if (state) {
        setPushSubscribed(state.subscribed);
        setPermission(state.permission);
      }
    } finally {
      if (typeof Notification !== "undefined") setPermission(Notification.permission);
      setPushBusy(false);
    }
  };

  const [testBusy, setTestBusy] = useState(false);
  const handleTestPush = async () => {
    setTestBusy(true);
    try {
      const result = await sendTestPush();
      toast(result.sent > 0 ? { title: "Test push sent", description: "Check your device notifications." } : { title: "No delivery confirmed", description: "Check this device’s push permission and subscription.", variant: "destructive" });
    } catch {
      toast({ title: "Push test failed", description: "The notification service may not be configured.", variant: "destructive" });
    } finally { setTestBusy(false); }
  };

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
            {pushChecking ? "Checking this device…" : pushSupported
              ? "Get alerts on this device even when Prangon is closed."
              : "Push is unavailable here. On iPhone or iPad, add Prangon to your Home Screen and open it from there."}
          </CardDescription>
        </CardHeader>
        <CardContent>
          <div className="flex items-center justify-between">
            <Label htmlFor="push">Enable push notifications</Label>
            <Switch
              id="push"
              disabled={!pushSupported || pushChecking || pushBusy || permission === "denied"}
              checked={pushSubscribed && (settings?.notifications_enabled ?? true)}
              onCheckedChange={handlePushToggle}
            />
          </div>
          <p className="mt-3 text-xs text-muted-foreground" role="status">
            {pushChecking ? "Checking notification permission…" : permission === "denied" && pushSupported
              ? "Notifications are blocked. Allow them in your browser or device settings, then reopen Prangon."
              : pushSubscribed && (settings?.notifications_enabled ?? true)
              ? "Device registered. Use the test below to check delivery."
              : pushSupported ? "Turn this on and allow notifications when prompted." : "Use a supported browser or install the web app."}
          </p>
          <Button variant="outline" size="sm" className="mt-4" disabled={!pushSubscribed || pushBusy || testBusy || settings?.notifications_enabled === false} onClick={handleTestPush}>
            {testBusy ? "Sending test…" : "Send test notification"}
          </Button>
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
