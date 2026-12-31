import { useEffect, useState, useCallback } from "react";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";

export interface MsgReaction {
  id: string;
  message_id: string;
  user_id: string;
  reaction: string;
}

const REACTIONS = ["❤️", "😂", "😮", "😢", "👍", "🔥"];
export const REACTION_OPTIONS = REACTIONS;

export const useMessageReactions = (messageIds: string[]) => {
  const { user } = useAuth();
  const [byMsg, setByMsg] = useState<Record<string, MsgReaction[]>>({});

  const load = useCallback(async () => {
    if (messageIds.length === 0) {
      setByMsg({});
      return;
    }
    // Bound URL length as the user loads older history; optimistic temporary
    // IDs are not valid database UUIDs and must never enter this query.
    const ids=messageIds.filter(id=>!id.startsWith("temp-"));
    const next: Record<string, MsgReaction[]> = {};
    for(let i=0;i<ids.length;i+=80){
      const {data,error}=await supabase.from("message_reactions" as any)
        .select("id, message_id, user_id, reaction").in("message_id",ids.slice(i,i+80));
      if(error)continue;
      ((data as any[])||[]).forEach(r=>{(next[r.message_id]||=[]).push(r);});
    }
    setByMsg(next);
  }, [messageIds.join(",")]);

  useEffect(() => {
    load();
    if (messageIds.length === 0) return;
    const channel = supabase
      .channel(`msg-reactions-${crypto.randomUUID()}`)
      .on(
        "postgres_changes" as any,
        { event: "*", schema: "public", table: "message_reactions" },
        (payload: any) => {
          const row = payload.new || payload.old;
          if (!row || !messageIds.includes(row.message_id)) return;
          load();
        }
      )
      .subscribe();
    return () => {
      supabase.removeChannel(channel);
    };
  }, [load, messageIds.join(",")]);

  const react = useCallback(
    async (messageId: string, emoji: string) => {
      if (!user?.id || messageId.startsWith("temp-")) return;
      const {error}=await (supabase as any).rpc("toggle_chat_reaction",{p_message:messageId,p_group:false,p_reaction:emoji});
      if(!error)void load();
    },
    [load, user?.id]
  );

  return { byMsg, react };
};
