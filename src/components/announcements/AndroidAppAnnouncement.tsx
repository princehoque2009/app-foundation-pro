import { useState } from "react";
import { Download, X, Smartphone } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { androidRelease, isAndroidReleaseAvailable } from "@/lib/androidRelease";
import { isNativeAndroid } from "@/lib/platform";

const dismissalKey = `prangon-native-release-dismissed:${androidRelease.version}`;

export const AndroidAppAnnouncement = () => {
  const [dismissed, setDismissed] = useState(() => {
    try { return localStorage.getItem(dismissalKey) === "1"; } catch { return false; }
  });
  const { data: available } = useQuery({
    queryKey: ["android-release", androidRelease.sha256],
    queryFn: isAndroidReleaseAvailable,
    enabled: !isNativeAndroid && !dismissed,
    staleTime: 5 * 60 * 1000,
    retry: false,
  });
  if (isNativeAndroid || dismissed || !available) return null;
  const dismiss = () => {
    try { localStorage.setItem(dismissalKey, "1"); } catch {}
    setDismissed(true);
  };
  return (
    <aside aria-label="Prangon Android app" className="flex items-start gap-3 rounded-2xl border border-primary/15 bg-card p-4 shadow-sm">
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-primary"><Smartphone size={20} aria-hidden="true" /></div>
      <div className="min-w-0 flex-1">
        <h2 className="text-sm font-semibold">Prangon · Native Android preview</h2>
        <p className="mt-1 text-xs text-muted-foreground">A real native app with the same account: feed, photos, Circles, direct text chats, notes, public stories and reels. Calls, group chats, private media and native background push are still in development.</p>
        <a href={androidRelease.url} download={androidRelease.filename} className="mt-3 inline-flex min-h-9 items-center gap-1.5 rounded-xl bg-primary px-3 text-xs font-semibold text-primary-foreground"><Download size={15} /> Download native APK</a>
      </div>
      <button onClick={dismiss} aria-label="Dismiss Android app announcement" className="shrink-0 rounded-lg p-2 text-muted-foreground hover:bg-muted"><X size={16} /></button>
    </aside>
  );
};
