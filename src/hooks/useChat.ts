import { uploadPrivateChatMedia,isPrivateChatMedia,chatMediaPath } from "@/lib/chatMedia";
import { pushConversationActivity } from "@/lib/push";
import { useEffect, useState, useCallback, useRef } from "react";
import { useQuery } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { encryptText, decryptText, isEncrypted } from "@/lib/chatCrypto";


export interface ChatMessage {
  id: string;
  conversation_id: string;
  sender_id: string;
  content: string | null;
  media_url: string | null;
  media_type: string | null;
  created_at: string;
  is_read: boolean | null;
  reply_to_id?: string | null;
  reply_to_story_id?: string | null;
  message_type?: string | null;
  call_type?: "audio" | "video" | null;
  call_status?: "started" | "missed" | "declined" | "ended" | null;
  call_duration?: number | null;
  is_deleted?: boolean | null;
  edited_at?: string | null;
}

/** Find or create a 1:1 conversation between current user and otherUserId. */
export const useDirectConversation = (otherUserId?: string) => {
  const { user } = useAuth();
  const query = useQuery({
    queryKey: ["direct-conversation", user?.id, otherUserId],
    enabled: !!user?.id && !!otherUserId && user.id !== otherUserId,
    staleTime: 60_000,
    retry: 1,
    queryFn: async () => {
      const { data, error } = await supabase.rpc("get_or_create_direct_conversation", { p_other_user: otherUserId! });
      if (error) throw error;
      if (!data) throw new Error("Conversation could not be opened");
      return data;
    },
  });
  return { conversationId: query.data || null, loading: query.isFetching, error: query.error, retry: query.refetch };
};

/** Realtime messages + send helpers for a Supabase conversation. */
const CHAT_PAGE_SIZE = 200;
const compareMessages = (a: ChatMessage,b: ChatMessage) => a.created_at.localeCompare(b.created_at) || a.id.localeCompare(b.id);

export const useChat = (conversationId: string | null) => {
  const { user } = useAuth();
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [hasOlder,setHasOlder] = useState(false);
  const [olderLoading,setOlderLoading] = useState(false);
  const oldestCursor=useRef<{created_at:string;id:string}|null>(null);
  const olderRequest=useRef(false);
  const activeConversation = useRef(conversationId);
  activeConversation.current = conversationId;
  const reloadRef = useRef<() => void>(() => {});

  const mergeMessage = useCallback((row: ChatMessage, tempId?: string) => {
    if (activeConversation.current !== row.conversation_id) return;
    setMessages(prev => [...prev.filter(m => m.id !== row.id && m.id !== tempId), row]
      .sort(compareMessages));
  }, []);

  // Subscribe before loading. Periodic refresh recovers messages if realtime reconnects.
  useEffect(() => {
    setMessages([]);
    setLoadError(null);
    oldestCursor.current=null; olderRequest.current=false;setHasOlder(false);setOlderLoading(false);
    if (!conversationId) { setLoading(false); return; }
    let cancelled = false;
    let loadingRequest = false;
    setLoading(true);

    const load = async () => {
      if (loadingRequest || cancelled) return;
      loadingRequest = true;
      try {
        const { data, error } = await supabase
          .from("messages")
          .select("*")
          .eq("conversation_id", conversationId)
          .order("created_at", { ascending: false })
          .order("id", { ascending: false })
          .limit(CHAT_PAGE_SIZE);
        if (error) throw error;
        const decrypted = await Promise.all((data || []).map(async m => ({
          ...m, content: m.content ? await decryptText(conversationId, m.content) : m.content,
        } as ChatMessage)));
        if (!cancelled) {
          setLoadError(null);
          if(!oldestCursor.current&&decrypted.length){
            oldestCursor.current={created_at:decrypted[decrypted.length-1].created_at,id:decrypted[decrypted.length-1].id};
            setHasOlder(decrypted.length===CHAT_PAGE_SIZE);
          }
          setMessages(prev => {
            // Preserve optimistic and just-arrived rows when a fetch races an INSERT.
            const map = new Map(prev.map(m => [m.id, m]));
            decrypted.forEach(m => map.set(m.id, m));
            return [...map.values()].sort(compareMessages);
          });
        }
      } catch (error) {
        if (!cancelled) setLoadError(error);
      } finally {
        loadingRequest = false;
        if (!cancelled) setLoading(false);
      }
    };
    reloadRef.current = () => { void load(); };
    const onRow = async (payload: {new: unknown}) => {
      const row = payload.new as ChatMessage;
      if (!row?.id) return;
      const content = row.content ? await decryptText(conversationId, row.content) : row.content;
      if (!cancelled) mergeMessage({...row, content});
    };
    const channel = supabase.channel(`messages-${conversationId}-${crypto.randomUUID()}`)
      .on("postgres_changes", {event:"INSERT", schema:"public", table:"messages", filter:`conversation_id=eq.${conversationId}`}, onRow)
      .on("postgres_changes", {event:"UPDATE", schema:"public", table:"messages", filter:`conversation_id=eq.${conversationId}`}, onRow)
      .subscribe(status => { if (status === "SUBSCRIBED") void load(); });
    void load();
    const onVisibility = () => { if (document.visibilityState === "visible") void load(); };
    const interval = window.setInterval(onVisibility, 20_000);
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("focus", onVisibility);
    return () => {
      cancelled = true;
      reloadRef.current = () => {};
      window.clearInterval(interval);
      void supabase.removeChannel(channel);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("focus", onVisibility);
    };
  }, [conversationId, mergeMessage]);

  /** Explicit history pagination. Cursor includes ID to avoid losing rows
   * written at the same timestamp. Decryption stays on this device. */
  const loadOlder=useCallback(async()=>{
    const cursor=oldestCursor.current;
    if(!conversationId||!cursor||!hasOlder||olderRequest.current)return;
    olderRequest.current=true;setOlderLoading(true);
    try{
      const {data,error}=await supabase.from("messages").select("*")
        .eq("conversation_id",conversationId)
        .or(`created_at.lt.${cursor.created_at},and(created_at.eq.${cursor.created_at},id.lt.${cursor.id})`)
        .order("created_at",{ascending:false}).order("id",{ascending:false}).limit(CHAT_PAGE_SIZE);
      if(error)throw error;
      const older=await Promise.all((data||[]).map(async m=>({...m,content:m.content?await decryptText(conversationId,m.content):m.content} as ChatMessage)));
      if(activeConversation.current!==conversationId)return;
      if(older.length)oldestCursor.current={created_at:older[older.length-1].created_at,id:older[older.length-1].id};
      setHasOlder(older.length===CHAT_PAGE_SIZE);
      setMessages(prev=>{
        // Do not overwrite a newer realtime version while history loads.
        const map=new Map(older.map(m=>[m.id,m]));
        prev.forEach(m=>map.set(m.id,m));
        return [...map.values()].sort(compareMessages);
      });
    }finally{
      if(activeConversation.current===conversationId){olderRequest.current=false;setOlderLoading(false);}
    }
  },[conversationId,hasOlder]);

  const sendText = useCallback(async (text: string, replyToId?: string | null) => {
    if (!conversationId || !user?.id) throw new Error("Conversation is not ready yet");
    const plain = text.trim();
    if (!plain) return;
    const tempId = `temp-${crypto.randomUUID()}`;
    const optimistic: ChatMessage = { id: tempId, conversation_id: conversationId, sender_id: user.id,
      content: plain, media_url: null, media_type: null, created_at: new Date().toISOString(),
      is_read: false, reply_to_id: replyToId || null };
    mergeMessage(optimistic);
    try {
      const cipher = await encryptText(conversationId, plain);
      const { data, error } = await supabase.from("messages").insert({
        conversation_id: conversationId, sender_id: user.id, content: cipher,
        message_type: "text", reply_to_id: replyToId || null,
      }).select().single();
      if (error) throw error;
      if (!data) throw new Error("Message could not be confirmed");
      mergeMessage({ ...data, content: plain } as ChatMessage, tempId);
      void pushConversationActivity(conversationId);
      window.dispatchEvent(new Event("chat-previews-refresh"));
      // Timestamp refresh is not part of delivery confirmation; don't misreport success as failure.
      void supabase.from("conversations").update({ updated_at: new Date().toISOString() }).eq("id", conversationId).then(({error}) => { if (error) console.warn("Conversation timestamp update failed", error.code); });
    } catch (error) {
      if (activeConversation.current === conversationId) setMessages(prev => prev.filter(m => m.id !== tempId));
      throw error;
    }
  }, [conversationId, user?.id, mergeMessage]);

  const sendMedia = useCallback(async (file: File, replyToId?: string | null) => {
    if (!conversationId || !user?.id) throw new Error("Conversation is not ready yet");
    const id=crypto.randomUUID();
    const mediaType = file.type.startsWith("image/") ? "image" : file.type.startsWith("video/") ? "video" : file.type.startsWith("audio/") ? "audio" : "file";
    const {path,ref}=await uploadPrivateChatMedia(conversationId,user.id,id,file);
    const { data,error } = await supabase.from("messages").insert({
      id,conversation_id: conversationId, sender_id:user.id, media_url:ref,
      media_type:mediaType, reply_to_id:replyToId || null,
    }).select().single();
    if (error || !data) {
      // If the insertion committed but confirmation failed, the storage policy
      // prevents deleting the referenced object.
      void supabase.storage.from("chat-media").remove([path]);
      throw error || new Error("Message could not be confirmed");
    }
    mergeMessage(data as ChatMessage);
    void pushConversationActivity(conversationId);
    window.dispatchEvent(new Event("chat-previews-refresh"));
    void supabase.from("conversations").update({updated_at:new Date().toISOString()}).eq("id",conversationId).then(({error}) => { if (error) console.warn("Conversation timestamp update failed",error.code); });
  }, [conversationId, user?.id, mergeMessage]);

  const deleteMessage = useCallback(
    async (messageId: string) => {
      const { error } = await supabase
        .from("messages" as any)
        .update({ is_deleted: true, content: null, media_url: null })
        .eq("id", messageId);
      if (error) throw error;
      setMessages(prev => prev.map(m => m.id === messageId ? {...m, is_deleted: true, content: null, media_url: null} : m));
    },
    []
  );

  const editMessage = useCallback(
    async (messageId: string, newText: string) => {
      if (!conversationId) return;
      const plain = newText.trim();
      if (!plain) return;
      const editedAt = new Date().toISOString();
      const cipher = await encryptText(conversationId, plain);
      const { error } = await supabase
        .from("messages" as any)
        .update({ content: cipher, edited_at: editedAt })
        .eq("id", messageId);
      if (error) throw error;
      setMessages(prev => prev.map(m => m.id === messageId ? {...m, content: plain, edited_at: editedAt} : m));
    },
    [conversationId]
  );

  const forwardMessage = useCallback(
    async (msg: ChatMessage, toConversationId: string) => {
      if (!user?.id || !toConversationId) return;
      const content = msg.content ? await encryptText(toConversationId, msg.content) : null;
      const id=crypto.randomUUID();
      let ref=msg.media_url,path:string|null=null;
      if(msg.media_url&&isPrivateChatMedia(msg.media_url)){
        const original=chatMediaPath(msg.media_url)!;
        const {data,error}=await supabase.storage.from("chat-media").download(original);
        if(error||!data)throw error||new Error("Attachment unavailable");
        const uploaded=await uploadPrivateChatMedia(toConversationId,user.id,id,new File([data],original.split("/").pop()||"attachment",{type:data.type}));
        path=uploaded.path;ref=uploaded.ref;
      }
      const { error } = await supabase.from("messages" as any).insert({
        id,conversation_id: toConversationId,
        sender_id: user.id,
        content,
        media_url: ref,
        media_type: msg.media_type,
      });
      if (error) {if(path)void supabase.storage.from("chat-media").remove([path]);throw error;}
      void pushConversationActivity(toConversationId);
      await supabase
        .from("conversations" as any)
        .update({ updated_at: new Date().toISOString() })
        .eq("id", toConversationId);
    },
    [user?.id]
  );

  return { messages, loading, loadError, hasOlder, olderLoading, loadOlder, retry: reloadRef.current, sendText, sendMedia, deleteMessage, editMessage, forwardMessage };
};

/** Build a map of friendId -> {lastMessage, lastTime, unread} via one query. */
export const useChatPreviews = (friendIds: string[]) => {
  const { user } = useAuth();
  const [previews, setPreviews] = useState<
    Record<string, { lastMessage?: string; lastMessageTime?: number; unreadCount: number; conversationId?: string }>
  >({});

  useEffect(() => {
    if (!user?.id || friendIds.length === 0) {
      setPreviews({});
      return;
    }
    let cancelled = false;

    const load = async () => {
      // Get all my conversations
      const { data: myParts } = await supabase
        .from("conversation_participants" as any)
        .select("conversation_id")
        .eq("user_id", user.id);
      const convIds = (myParts as any[] | null)?.map((r) => r.conversation_id) || [];
      if (convIds.length === 0) {
        if (!cancelled) setPreviews({});
        return;
      }

      // Map friend -> conversation
      const { data: otherParts } = await supabase
        .from("conversation_participants" as any)
        .select("conversation_id, user_id")
        .in("conversation_id", convIds)
        .in("user_id", friendIds);

      const convoToFriend: Record<string, string> = {};
      (otherParts as any[] | null)?.forEach((r) => {
        convoToFriend[r.conversation_id] = r.user_id;
      });
      const relevantConvIds = Object.keys(convoToFriend);
      if (relevantConvIds.length === 0) {
        if (!cancelled) setPreviews({});
        return;
      }

      // Pull recent messages for these conversations
      const { data: msgs } = await supabase
        .from("messages" as any)
        .select("id, conversation_id, sender_id, content, media_type, created_at, is_read")
        .in("conversation_id", relevantConvIds)
        .order("created_at", { ascending: false })
        .limit(500);

      const next: typeof previews = {};
      (msgs as any[] | null)?.forEach((m) => {
        const fid = convoToFriend[m.conversation_id];
        if (!fid) return;
        if (!next[fid]) {
          const encrypted = isEncrypted(m.content);
          next[fid] = {
            conversationId: m.conversation_id,
            lastMessage:
              encrypted ? "🔒 Encrypted message" :
              m.content || (m.media_type ? `Sent ${m.media_type}` : undefined),
            lastMessageTime: new Date(m.created_at).getTime(),
            unreadCount: 0,
          };
        }
        if (m.sender_id !== user.id && !m.is_read) {
          next[fid].unreadCount += 1;
        }
      });
      // Ensure all friend entries exist (with conversation id if known)
      friendIds.forEach((fid) => {
        if (!next[fid]) {
          const convId = Object.entries(convoToFriend).find(([, f]) => f === fid)?.[0];
          next[fid] = { conversationId: convId, unreadCount: 0 };
        }
      });
      // Best-effort decrypt the encrypted previews
      await Promise.all(
        Object.values(next).map(async (entry) => {
          if (entry.lastMessage === "🔒 Encrypted message" && entry.conversationId) {
            const raw = (msgs as any[] | null)?.find(
              (m) => m.conversation_id === entry.conversationId
            )?.content;
            if (raw && isEncrypted(raw)) {
              try { entry.lastMessage = await decryptText(entry.conversationId, raw); } catch {}
            }
          }
        })
      );
      if (!cancelled) setPreviews(next);
    };

    load();

    const channel = supabase
      .channel(`chat-previews-${user.id}-${crypto.randomUUID()}`)
      .on(
        "postgres_changes" as any,
        { event: "INSERT", schema: "public", table: "messages" },
        () => load()
      )
      .on(
        "postgres_changes" as any,
        { event: "UPDATE", schema: "public", table: "messages" },
        () => load()
      )
      .subscribe();

    const onVisibility = () => {
      if (document.visibilityState === "visible") load();
    };
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("focus", onVisibility);
    window.addEventListener("chat-previews-refresh",onVisibility);
    const interval=window.setInterval(onVisibility,20_000);

    return () => {
      cancelled = true;
      supabase.removeChannel(channel);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("focus", onVisibility);
      window.removeEventListener("chat-previews-refresh",onVisibility);
      window.clearInterval(interval);
    };
  }, [user?.id, friendIds.join(",")]);

  return previews;
};
