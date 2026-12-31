import { useEffect, useState } from "react";
import { getNewYearPhase, nextNewYearBoundary, type NewYearPhase } from "@/lib/newYearRules";

/** Long-running pages update at phase boundaries, including when a sleeping
 * device returns to the tab. Unlike a countdown, shell state doesn't tick
 * every second, so the rest of the feed stays stable. */
export function useNewYearPhase(): NewYearPhase {
  const [phase, setPhase] = useState(() => getNewYearPhase(Date.now()));
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const refresh = () => {
      if (timer) clearTimeout(timer);
      const now = Date.now();
      setPhase(getNewYearPhase(now));
      const boundary = nextNewYearBoundary(now);
      if (boundary !== null) timer = setTimeout(refresh, Math.min(2_147_483_647, Math.max(1, boundary - now)));
    };
    refresh();
    document.addEventListener("visibilitychange", refresh);
    window.addEventListener("focus", refresh);
    return () => {
      if (timer) clearTimeout(timer);
      document.removeEventListener("visibilitychange", refresh);
      window.removeEventListener("focus", refresh);
    };
  }, []);
  return phase;
}
