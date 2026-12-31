import { ReactNode, useLayoutEffect, useRef } from "react";
import { useLocation } from "react-router-dom";
import { TopHeader } from "./TopHeader";
import { BottomNav } from "./BottomNav";
import { cn } from "@/lib/utils";
import { useNewYearPhase } from "@/hooks/useNewYear";
import "@/components/newyear/NewYear.css";
import "./PrangonShell.css";
import "./FloatingBars.css";

interface MainLayoutProps {
  children: ReactNode;
  showHeader?: boolean;
  showBottomNav?: boolean;
  bottomNavigation?: ReactNode;
}

export const MainLayout = ({
  children,
  showHeader = true,
  showBottomNav = true,
  bottomNavigation,
}: MainLayoutProps) => {
  const newYearPhase = useNewYearPhase();
  const shellRef = useRef<HTMLDivElement>(null);
  const location = useLocation();
  // A newly mounted route may have its own Radix scroll viewport even when
  // the window is already at zero. Do not react to in-page tabs or filters.
  useLayoutEffect(() => {
    if (location.hash) return;
    shellRef.current?.querySelectorAll<HTMLElement>("[data-radix-scroll-area-viewport], [data-route-scroll]").forEach(el => {
      el.scrollTop = 0;
    });
  }, [location.pathname]);
  return (
    <div ref={shellRef} data-app-header={showHeader ? "true" : undefined} className={cn("min-h-screen bg-background page-bg prangon-shell", newYearPhase !== "inactive" && "prangon-newyear")}>
      {showHeader && <><TopHeader /><div className="prangon-floating-header-spacer" aria-hidden="true" /></>}
      <main
        key={location.pathname}
        className={cn(
          "page-enter prangon-main min-h-[calc(100vh-120px)]",
          showBottomNav && "prangon-main-with-dock"
        )}
      >
        {children}
      </main>
      {bottomNavigation ?? (showBottomNav && <BottomNav />)}
    </div>
  );
};
