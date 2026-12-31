import { useEffect } from "react";
import prangonLogo from "@/assets/prangon-logo.png";
interface SplashScreenProps { onComplete: () => void }
export const SplashScreen = ({ onComplete }: SplashScreenProps) => {
  useEffect(() => {
    const timer = window.setTimeout(onComplete, 280);
    return () => window.clearTimeout(timer);
  }, [onComplete]);
  return <div className="fixed inset-0 z-[100] grid place-items-center bg-background" role="status" aria-label="Opening Prangon">
    <img src={prangonLogo} alt="Prangon" className="w-28 h-auto object-contain" width="112" fetchPriority="high" decoding="async" />
  </div>;
};
