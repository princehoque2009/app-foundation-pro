import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";
import { CLOSE_FRIENDS_BUCKET, closeFriendsMarker, privateMediaPath } from "@/lib/closeFriendsMedia";

export interface PostMedia {
  id: string;
  media_url: string;
  media_type: string;
  display_order: number;
}

export interface Post {
  id: string;
  user_id: string;
  caption: string | null;
  media_url: string | null;
  media_type: string | null;
  likes_count: number;
  comments_count: number;
  is_reel: boolean;
  visibility?: string | null;
  created_at: string;
  profiles: {
    username: string;
    display_name: string | null;
    avatar_url: string | null;
    is_verified: boolean;
    profile_theme?: string | null;
  };
  post_media?: PostMedia[];
}

export const usePosts = (isReel = false) => {
  return useQuery({
    queryKey: ["posts", isReel],
    queryFn: async () => {
      const { data, error } = await supabase
        .from("posts")
        .select(`
          *,
          profiles:user_id (
            username,
            display_name,
            avatar_url,
            is_verified,
            profile_theme
          ),
          post_media (
            id,
            media_url,
            media_type,
            display_order
          )
        `)
        .eq("is_reel", isReel)
        .eq("is_archived", false)
        .order("created_at", { ascending: false })
        .limit(20);

      if (error) throw error;
      
      return (data as Post[]).map((post) => ({
        ...post,
        post_media: post.post_media?.sort((a, b) => a.display_order - b.display_order) || [],
      }));
    },
  });
};

export const useUserPosts = (userId: string) => {
  return useQuery({
    queryKey: ["user-posts", userId],
    queryFn: async () => {
      const { data, error } = await supabase
        .from("posts")
        .select(`
          *,
          profiles:user_id (
            username,
            display_name,
            avatar_url,
            is_verified,
            profile_theme
          ),
          post_media (
            id,
            media_url,
            media_type,
            display_order
          )
        `)
        .eq("user_id", userId)
        .order("created_at", { ascending: false });

      if (error) throw error;
      
      return (data as Post[]).map((post) => ({
        ...post,
        post_media: post.post_media?.sort((a, b) => a.display_order - b.display_order) || [],
      }));
    },
    enabled: !!userId,
  });
};

export const useCreatePost = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({
      caption,
      files,
      isReel = false,
      audience = "public",
    }: {
      caption: string;
      files?: File[];
      isReel?: boolean;
      audience?: "public" | "close_friends";
    }) => {
      const { data: { user } } = await supabase.auth.getUser();
      if (!user) throw new Error("Not authenticated");
      if (!caption.trim() && !files?.length) throw new Error("Add a caption or media");
      if (caption.length > 5000) throw new Error("Caption is too long");
      if (isReel && (files?.length !== 1 || !files[0].type.startsWith("video/"))) {
        throw new Error("A reel needs one video");
      }
      const isPrivate = audience === "close_friends";
      const bucket = isPrivate ? CLOSE_FRIENDS_BUCKET : "post-media";
      const postId = crypto.randomUUID();
      const uploaded: { path: string; url: string; type: "image" | "video" }[] = [];
      let newPostId: string | null = null;
      try {
        // Upload the actual edited files first, in selected order.
        for (const file of files || []) {
          if (!file.type.startsWith("image/") && !file.type.startsWith("video/")) throw new Error("Unsupported media file");
          if (file.size > 50 * 1024 * 1024) throw new Error(`${file.name} exceeds 50MB`);
          const extension = (file.name.split(".").pop() || "bin").replace(/[^a-zA-Z0-9]/g, "").slice(0, 10) || "bin";
          const path = isPrivate ? privateMediaPath(user.id, "post", postId, extension) : `${user.id}/${crypto.randomUUID()}.${extension}`;
          const { error: uploadError } = await supabase.storage.from(bucket).upload(path, file, { contentType: file.type, cacheControl: isPrivate ? "0" : "3600" });
          if (uploadError) throw uploadError;
          const url = isPrivate ? closeFriendsMarker(path) : supabase.storage.from(bucket).getPublicUrl(path).data.publicUrl;
          uploaded.push({ path, url, type: file.type.startsWith("video/") ? "video" : "image" });
        }
        const { data: post, error } = await supabase.from("posts").insert({
          id: postId, user_id: user.id, visibility: audience, caption, media_url: uploaded[0]?.url ?? null, media_type: uploaded[0]?.type ?? null, is_reel: isReel
        }).select().single();
        if (error) throw error;
        newPostId = post.id;
        if (uploaded.length) {
          const { error: mediaError } = await supabase.from("post_media").insert(uploaded.map((media, index) => ({
            post_id: post.id, media_url: media.url, media_type: media.type, display_order: index
          })));
          if (mediaError) throw mediaError;
        }
        return post;
      } catch (error) {
        // Never silently report a successful post with missing media.
        if (newPostId) {
          const { error: rollbackError } = await supabase.from("posts").delete().eq("id", newPostId).eq("user_id", user.id);
          if (rollbackError) throw new Error("The post may have been saved incompletely. Check your profile before retrying.");
        }
        if (uploaded.length) await supabase.storage.from(bucket).remove(uploaded.map(media => media.path));
        throw error;
      }
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["posts"] });
      queryClient.invalidateQueries({ queryKey: ["personalized-feed"] });
      toast({ title: "Success", description: "Post created successfully!" });
    },
    onError: (error: Error) => {
      toast({ title: "Error", description: error.message, variant: "destructive" });
    },
  });
};
