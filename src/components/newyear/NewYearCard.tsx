import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { ArrowUpRight, X } from "lucide-react";
import { useNewYearPhase } from "@/hooks/useNewYear";
import { formatNewYearCountdown, NEW_YEAR_DISMISS_KEY } from "@/lib/newYearRules";
import { NewYearMark } from "./NewYearMark";

function Countdown() {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const update = () => setNow(Date.now());
    update();
    const timer = window.setInterval(update, 1000);
    document.addEventListener("visibilitychange", update);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", update);
    };
  }, []);

  return <div className="prangon-ny-countdown">
    {/* Don't announce every second to screen reader users. */}
    <span role="timer" aria-live="off" aria-label="Time until midnight in Bangladesh">{formatNewYearCountdown(now)}</span>
    <small>Dhaka time</small>
  </div>;
}

export function NewYearCard({ canPost }: { canPost: boolean }) {
  const phase = useNewYearPhase();
  const [dismissed, setDismissed] = useState(() => {
    try { return localStorage.getItem(NEW_YEAR_DISMISS_KEY) === "1"; } catch { return false; }
  });

  if (phase === "inactive" || dismissed) return null;

  const dismiss = () => {
    setDismissed(true);
    try { localStorage.setItem(NEW_YEAR_DISMISS_KEY, "1"); } catch { /* session dismissal still works */ }
  };

  return (
    <aside className="prangon-ny-card" aria-label={phase === "eve" ? "New Year's Eve" : "New Year celebration"} data-glass="solid">
      <span className="prangon-ny-art"><NewYearMark /></span>
      <div className="prangon-ny-copy">
        {phase === "eve" ? (
          <>
            <h2>2027 begins in</h2>
            <Countdown />
          </>
        ) : (
          <>
            <h2>Happy New Year!</h2>
            <p>Wishing you a wonderful 2027.</p>
            {canPost && <Link to="/create" className="prangon-ny-action">Share a wish <ArrowUpRight size={14} aria-hidden="true" /></Link>}
          </>
        )}
      </div>
      <button type="button" className="prangon-ny-dismiss" onClick={dismiss} aria-label="Dismiss New Year card"><X size={18} /></button>
    </aside>
  );
}
