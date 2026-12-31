import { useQuery } from "@tanstack/react-query";
import { useAuth } from "@/contexts/AuthContext";
import { isCloseFriendsMedia, resolveCloseFriendsMedia } from "@/lib/closeFriendsMedia";

export function useCloseFriendsMedia(url?: string | null) {
  const { user } = useAuth();
  const isPrivate = isCloseFriendsMedia(url);
  const query = useQuery({
    queryKey: ["close-friends-media", user?.id, url],
    queryFn: () => resolveCloseFriendsMedia(url!),
    enabled: isPrivate && !!user?.id,
    staleTime: 55_000,
    refetchInterval: 55_000,
    refetchOnWindowFocus: true,
    retry: false,
    gcTime: 90_000,
  });
  return {
    url: isPrivate ? (query.isError || !user ? undefined : query.data) : url || undefined,
    loading: isPrivate && !!user && query.isPending,
    unavailable: isPrivate && (!user || query.isError),
  };
}
