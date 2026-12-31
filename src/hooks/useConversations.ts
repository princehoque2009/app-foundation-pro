import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";

export const useConversations = () => {
  const { user } = useAuth();
  const queryClient = useQueryClient();

  const { data: conversations, isLoading } = useQuery({
    queryKey: ["conversations", user?.id],
    queryFn: async () => {
      try {
        // 1. My conversation IDs
        const { data: myParts, error: mErr }: any = await supabase
          .from("conversation_participants" as any)
          .select("conversation_id")
          .eq("user_id", user?.id);
        if (mErr) throw mErr;
        const convIds = (myParts || []).map((r: any) => r.conversation_id);
        if (convIds.length === 0) return [];

        // 2. Other participants in those conversations (no FK embed)
        const { data: otherParts, error: oErr }: any = await supabase
          .from("conversation_participants" as any)
          .select("conversation_id, user_id")
          .in("conversation_id", convIds)
          .neq("user_id", user?.id);
        if (oErr) throw oErr;

        const otherUserIds: string[] = Array.from(new Set((otherParts || []).map((p: any) => p.user_id as string)));

        // 3. Profiles in one query
        const { data: profiles }: any = otherUserIds.length
          ? await supabase
              .from("profiles")
              .select("id, username, display_name, avatar_url, is_verified")
              .in("id", otherUserIds)
          : { data: [] };
        const profileMap: Record<string, any> = {};
        (profiles || []).forEach((p: any) => { profileMap[p.id] = p; });

        // 4. Last message per conversation in one query
        const { data: msgs }: any = await supabase
          .from("messages" as any)
          .select("id, conversation_id, sender_id, content, media_type, created_at, is_read")
          .in("conversation_id", convIds)
          .order("created_at", { ascending: false })
          .limit(500);
        const lastMsgMap: Record<string, any> = {};
        (msgs || []).forEach((m: any) => {
          if (!lastMsgMap[m.conversation_id]) lastMsgMap[m.conversation_id] = m;
        });

        return (otherParts || [])
          .map((p: any) => ({
            id: p.conversation_id,
            otherUser: profileMap[p.user_id] || null,
            lastMessage: lastMsgMap[p.conversation_id] || null,
          }))
          .filter((c: any) => c.otherUser);
      } catch (error) {
        console.error("Error fetching conversations:", error);
        return [];
      }
    },
    enabled: !!user?.id,
  });

  const createConversation = useMutation({
    mutationFn: async (otherUserId: string) => {
      const {data,error}=await supabase.rpc("get_or_create_direct_conversation",{p_other_user:otherUserId});
      if(error||!data)throw error||new Error("Conversation could not be opened");
      return data;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["conversations"] });
    },
  });

  return {
    conversations: conversations || [],
    isLoading,
    createConversation,
  };
};
