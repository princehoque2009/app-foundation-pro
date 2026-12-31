import { useEffect } from "react";
import prangonLogo from "@/assets/prangon-logo.png";
import { isNativeAndroid } from "@/lib/platform";
interface SplashScreenProps { onComplete: () => void }
export const SplashScreen = ({ onComplete }: SplashScreenProps) => {
  useEffect(() => {
    const timer = window.setTimeout(onComplete, isNativeAndroid ? 620 : 280);
    return () => window.clearTimeout(timer);
  }, [onComplete]);
  if (isNativeAndroid) return <div className="fixed inset-0 z-[100] grid place-items-center bg-background" role="status" aria-label="Opening Prangon">
    <div className="flex flex-col items-center gap-7">
      <img src={prangonLogo} alt="Prangon" className="block h-auto object-contain" style={{width:"clamp(180px, 59vw, 236px)"}} width="508" height="155" fetchPriority="high" decoding="sync" />
      <span aria-hidden="true" className="h-[3px] w-[38px] rounded-full bg-primary/80" />
    </div>
  </div>;
  return <div className="fixed inset-0 z-[100] grid place-items-center bg-background" role="status" aria-label="Opening Prangon">
    <img src={prangonLogo} alt="Prangon" className="w-28 h-auto object-contain" width="112" fetchPriority="high" decoding="async" />
  </div>;
};
