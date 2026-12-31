import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { useEffect, useId } from "react";
import { toast } from "@/hooks/use-toast";

export const useNotifications = () => {
  const { user } = useAuth();
  const userId = user?.id;
  const queryClient = useQueryClient();
  const channelId = useId();
  const queryKey = ["notifications", userId];
  const invalidate = () => queryClient.invalidateQueries({ queryKey });

  const { data: notifications = [], isLoading, isError, refetch } = useQuery({
    queryKey,
    queryFn: async () => {
      if (!userId) return [];
      const { data, error } = await supabase
        .from("notifications")
        .select("*, from_user:profiles!notifications_from_user_id_fkey(id, username, display_name, avatar_url)")
        .eq("user_id", userId)
        .order("created_at", { ascending: false })
        .limit(50);
      if (!error) return data || [];

      // Profile lookup failures must not hide the user's notification inbox.
      const fallback = await supabase.from("notifications").select("*")
        .eq("user_id", userId).order("created_at", { ascending: false }).limit(50);
      if (fallback.error) throw fallback.error;
      return (fallback.data || []).map(row => ({ ...row, from_user: null }));
    },
    enabled: !!userId,
    refetchInterval: 45_000,
    refetchOnWindowFocus: true,
  });

  const { data: count } = useQuery({
    queryKey: [...queryKey, "unread"],
    queryFn: async () => {
      if (!userId) return 0;
      const { count, error } = await supabase.from("notifications")
        .select("id", { count: "exact", head: true })
        .eq("user_id", userId).eq("is_read", false);
      if (error) throw error;
      return count ?? 0;
    },
    enabled: !!userId,
    refetchInterval: 45_000,
    refetchOnWindowFocus: true,
  });

  const onError = () => toast({ title: "Couldn't update notifications", description: "Please try again.", variant: "destructive" });
  const markAsRead = useMutation({
    mutationFn: async (notificationId: string) => {
      if (!userId) throw new Error("Not signed in");
      const { error } = await supabase.from("notifications")
        .update({ is_read: true }).eq("id", notificationId).eq("user_id", userId);
      if (error) throw error;
    },
    onSuccess: invalidate,
    onError,
  });
  const markAllAsRead = useMutation({
    mutationFn: async () => {
      if (!userId) throw new Error("Not signed in");
      const { error } = await supabase.from("notifications")
        .update({ is_read: true }).eq("user_id", userId).eq("is_read", false);
      if (error) throw error;
    },
    onSuccess: invalidate,
    onError,
  });

  useEffect(() => {
    if (!userId) return;
    const refresh = () => void queryClient.invalidateQueries({ queryKey: ["notifications", userId] });
    // The header and inbox may mount simultaneously; never reuse their channel.
    const channel = supabase.channel(`notifications:${userId}:${channelId}`)
      .on("postgres_changes", {
        event: "*", schema: "public", table: "notifications", filter: `user_id=eq.${userId}`,
      }, refresh)
      .subscribe(status => { if (status === "SUBSCRIBED") refresh(); });
    return () => { void supabase.removeChannel(channel); };
  }, [userId, channelId, queryClient]);

  const unreadCount = count ?? notifications.filter(n => !n.is_read).length;
  return { notifications, isLoading, isError, refetch, unreadCount, markAsRead, markAllAsRead };
};
