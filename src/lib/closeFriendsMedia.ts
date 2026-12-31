import { supabase } from "@/integrations/supabase/client";
export const CLOSE_FRIENDS_BUCKET = "close-friends-media";
export const CLOSE_FRIENDS_PREFIX = CLOSE_FRIENDS_BUCKET + "/";
export const CLOSE_FRIENDS_URL_TTL = 90;
export const isCloseFriendsMedia = (url?: string | null) => !!url?.startsWith(CLOSE_FRIENDS_PREFIX);
export const privateMediaPath = (ownerId: string, kind: "post" | "story", contentId: string, extension: string) =>
  [ownerId, kind, contentId, crypto.randomUUID() + "." + extension.replace(/[^a-zA-Z0-9]/g, "").slice(0, 10)].join("/");
export const closeFriendsMarker = (path: string) => CLOSE_FRIENDS_PREFIX + path;
export async function resolveCloseFriendsMedia(url: string): Promise<string> {
  if (!isCloseFriendsMedia(url)) return url;
  const path = url.slice(CLOSE_FRIENDS_PREFIX.length);
  const { data, error } = await supabase.storage.from(CLOSE_FRIENDS_BUCKET).createSignedUrl(path, CLOSE_FRIENDS_URL_TTL);
  if (error || !data?.signedUrl) throw error || new Error("Private media is unavailable");
  return data.signedUrl;
}
/** PostgREST returns PostgreSQL bytea visibility as a hex-prefixed string. */
export function normalizeStoryVisibility(value?: string | null): string {
  if (!value) return "public";
  if (!value.startsWith("\\x")) return value;
  try {
    return new TextDecoder().decode(Uint8Array.from(value.slice(2).match(/.{2}/g) || [], byte => parseInt(byte, 16)));
  } catch { return value; }
}
