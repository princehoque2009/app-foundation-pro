import { ReactNode } from "react";
import { TopHeader } from "./TopHeader";
import { BottomNav } from "./BottomNav";
import { cn } from "@/lib/utils";
import { useNewYearPhase } from "@/hooks/useNewYear";
import "@/components/newyear/NewYear.css";
import "./PrangonShell.css";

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
  return (
    <div className={cn("min-h-screen bg-background page-bg prangon-shell", newYearPhase !== "inactive" && "prangon-newyear")}>
      {showHeader && <TopHeader />}
      <main
        key={typeof window !== "undefined" ? window.location.pathname : ""}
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
