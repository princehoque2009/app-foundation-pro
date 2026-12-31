import { ReactNode, useRef } from "react";
import { useLocation } from "react-router-dom";
import { useFloatingBars } from "@/hooks/useFloatingBars";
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
  navDimmed?: boolean;
  bottomNavigation?: ReactNode;
}

export const MainLayout = ({
  children,
  showHeader = true,
  showBottomNav = true,
  navDimmed = false,
  bottomNavigation,
}: MainLayoutProps) => {
  const newYearPhase = useNewYearPhase();
  const shellRef = useRef<HTMLDivElement>(null);
  const location = useLocation();
  useFloatingBars(shellRef, showHeader || showBottomNav || !!bottomNavigation, location.pathname);
  return (
    <div ref={shellRef} data-app-header={showHeader ? "true" : undefined} className={cn("min-h-screen bg-background page-bg prangon-shell", newYearPhase !== "inactive" && "prangon-newyear")}>
      {showHeader && <><TopHeader /><div className="prangon-floating-header-spacer" aria-hidden="true" /></>}
      <main
        key={location.pathname}
        className={cn(
          "page-enter prangon-main min-h-[calc(100vh-120px)]",
          showBottomNav && "pb-28"
        )}
      >
        {children}
      </main>
      {bottomNavigation ?? (showBottomNav && <BottomNav dimmed={navDimmed} />)}
    </div>
  );
};
