import { House, CirclePlay, Plus, UsersRound } from "lucide-react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { motion, AnimatePresence } from "framer-motion";
import { useTranslation } from "react-i18next";
import { memo } from "react";
import { cn } from "@/lib/utils";
import { useScrollCollapse, usePrefersReducedMotion, SPRING } from "@/hooks/useScrollCollapse";
import { useCurrentProfile } from "@/hooks/useCurrentProfile";

interface BottomNavProps {
  forceCollapsed?: boolean;
  dimmed?: boolean;
}

const ProfileAvatar = memo(
  ({ size, active }: { size: number; active: boolean }) => {
    const { data: profile } = useCurrentProfile();
    const initials = (profile?.display_name || profile?.username || "?").charAt(0).toUpperCase();
    return (
      <span
        className={cn(
          "relative inline-flex items-center justify-center rounded-full overflow-hidden bg-muted transition-all duration-200",
          "border-0 shadow-none",
        )}
        style={{ width: size, height: size }}
      >
        {profile?.avatar_url ? (
          <img
            src={profile.avatar_url}
            alt=""
            className="h-full w-full object-cover"
            draggable={false}
          />
        ) : (
          <span className="text-[11px] font-semibold text-muted-foreground">{initials}</span>
        )}
      </span>
    );
  }
);
ProfileAvatar.displayName = "ProfileAvatar";

export const BottomNav = memo(({ forceCollapsed = false, dimmed = false }: BottomNavProps) => {
  const location = useLocation();
  const navigate = useNavigate();
  const { t } = useTranslation();
  const { collapsed: scrollCollapsed } = useScrollCollapse();
  const reduced = usePrefersReducedMotion();
  const collapsed = forceCollapsed || scrollCollapsed;
  const spring = reduced ? { duration: 0.18 } : SPRING;

  const items = [
    { key: "home", icon: House, label: t("nav.home"), path: "/", persist: true },
    { key: "reels", icon: CirclePlay, label: t("nav.reels"), path: "/reels", persist: false },
    { key: "circles", icon: UsersRound, label: t("nav.circles"), path: "/circles", persist: false },
    { key: "profile", icon: null, label: t("nav.profile"), path: "/profile", persist: true },
  ];

  const visible = items.filter((i) => (collapsed ? i.persist : true));
  const leading = visible.filter((i) => i.key === "home" || i.key === "reels");
  const trailing = visible.filter((i) => i.key === "circles" || i.key === "profile");

  const renderItem = (item: (typeof items)[number]) => {
    const isActive = location.pathname === item.path;
    const Icon = item.icon;
    return (
      <motion.div
        key={item.key}
        layout
        initial={reduced ? { opacity: 0 } : { opacity: 0, width: 0, scale: 0.9 }}
        animate={reduced ? { opacity: 1 } : { opacity: 1, width: "auto", scale: 1 }}
        exit={reduced ? { opacity: 0 } : { opacity: 0, width: 0, scale: 0.9 }}
        transition={spring}
        className="overflow-hidden"
      >
        <Link
          to={item.path}
          aria-current={isActive ? "page" : undefined}
          aria-label={item.label}
          data-nav-item={item.key}
          data-active={isActive ? "true" : "false"}
          className={cn(
            "bottom-nav-item relative flex flex-col items-center justify-center gap-0.5 rounded-full lg-press lg-focus transition-all",
            collapsed ? "h-11 w-[52px]" : "h-[58px] w-[64px]"
          )}
        >
          {isActive && (
            <motion.span
              layoutId="bottomNavPill"
              className="bottom-nav-active-pill absolute left-1/2 top-1 h-8 w-8 -translate-x-1/2 rounded-full"
              transition={reduced ? { duration: 0.15 } : SPRING}
            />
          )}
          {Icon ? (
            <span className="bottom-nav-icon-well relative z-10 flex h-8 w-8 items-center justify-center rounded-full transition-all duration-200">
              <Icon
                className={cn("bottom-nav-icon h-[21px] w-[21px] transition-all duration-200", isActive ? "is-active" : "")}
                strokeWidth={isActive ? 2.3 : 1.9}
              />
            </span>
          ) : (
            <span className="bottom-nav-avatar relative z-10 flex h-8 w-8 items-center justify-center rounded-full">
              <ProfileAvatar size={collapsed ? 30 : 26} active={isActive} />
            </span>
          )}
          {!collapsed && (
            <span
              className={cn(
                "bottom-nav-label relative z-10 text-[10.5px] font-medium tracking-[0.15px] transition-colors duration-200",
                isActive ? "is-active font-semibold" : ""
              )}
            >
              {item.label}
            </span>
          )}
        </Link>
      </motion.div>
    );
  };

  return (
    <nav
      aria-label="Primary navigation"
      data-testid="bottom-navigation"
      className="fixed bottom-0 left-0 right-0 z-50 safe-area-bottom pointer-events-none"
      style={{ paddingBottom: "max(18px, env(safe-area-inset-bottom))" }}
    >
      <div className="mx-auto max-w-screen-sm px-4">
        <motion.div
          layout
          transition={spring}
          animate={{ opacity: dimmed ? 0.5 : 1, y: dimmed ? 4 : 0 }}
          className="bottom-nav-glass liquid-glass-pill lg-sheen pointer-events-auto mx-auto flex w-fit items-center gap-1.5 px-2.5 py-2"
        >
          <AnimatePresence initial={false} mode="popLayout">
            {leading.map(renderItem)}
          </AnimatePresence>

          <motion.button
            layout
            whileTap={reduced ? undefined : { scale: 0.92 }}
            whileHover={reduced ? undefined : { scale: 1.04, y: -1 }}
            transition={spring}
            onClick={() => navigate("/create")}
            aria-label="Create"
            className="lg-fab lg-focus mx-1 flex h-[54px] w-[54px] shrink-0 items-center justify-center rounded-full"
          >
            <Plus className="h-6 w-6" strokeWidth={2.4} />
          </motion.button>

          <AnimatePresence initial={false} mode="popLayout">
            {trailing.map(renderItem)}
          </AnimatePresence>
        </motion.div>
      </div>
    </nav>
  );
});

BottomNav.displayName = "BottomNav";
