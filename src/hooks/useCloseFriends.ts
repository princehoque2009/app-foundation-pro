import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { useAuth } from "@/contexts/AuthContext";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";

export interface CloseFriendProfile { id: string; username: string; display_name: string | null; avatar_url: string | null }
export function useCloseFriends() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const key = ["close-friends", user?.id];
  const list = useQuery({
    queryKey: key,
    enabled: !!user,
    queryFn: async () => {
      const { data, error } = await (supabase as any).from("close_friends")
        .select("friend_id, profiles!close_friends_friend_id_fkey(id,username,display_name,avatar_url)")
        .eq("owner_id", user!.id);
      if (error) throw error;
      return (data || []).map((row: any) => ({ id: row.friend_id, profile: row.profiles as CloseFriendProfile | null }));
    },
    retry: false,
  });
  const following = useQuery({
    queryKey: ["close-friends-eligible", user?.id],
    enabled: !!user,
    queryFn: async () => {
      const { data, error } = await supabase.from("friendships")
        .select("friend_id, profiles!friendships_friend_id_fkey(id,username,display_name,avatar_url)")
        .eq("user_id", user!.id).limit(1000);
      if (error) throw error;
      return (data || []).map((row: any) => row.profiles).filter(Boolean) as CloseFriendProfile[];
    },
    retry: false,
  });
  const update = useMutation({
    mutationFn: async ({ id, include }: { id: string; include: boolean }) => {
      if (!user) throw new Error("Sign in first");
      const relation = (supabase as any).from("close_friends");
      const { error } = include
        ? await relation.insert({ owner_id: user.id, friend_id: id })
        : await relation.delete().eq("owner_id", user.id).eq("friend_id", id);
      if (error) throw error;
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: key }),
    onError: () => toast({ title: "Couldn't update your Close Friends", description: "Check the connection or your following list.", variant: "destructive" }),
  });
  return { list, following, update };
}
