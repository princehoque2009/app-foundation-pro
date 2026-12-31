import { House, CirclePlay, Plus, UsersRound } from "lucide-react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { motion } from "framer-motion";
import { useTranslation } from "react-i18next";
import { memo } from "react";
import { usePrefersReducedMotion, SPRING } from "@/hooks/useScrollCollapse";
import { useCurrentProfile } from "@/hooks/useCurrentProfile";
import "./BottomNav.css";

interface BottomNavProps {
  dimmed?: boolean;
}

const ProfileAvatar = memo(() => {
  const { data: profile } = useCurrentProfile();
  const initials = (profile?.display_name || profile?.username || "?").charAt(0).toUpperCase();
  return (
    <span className="pbn-avatar" aria-hidden="true">
      {profile?.avatar_url ? (
        <img src={profile.avatar_url} alt="" draggable={false} />
      ) : (
        <span>{initials}</span>
      )}
    </span>
  );
});
ProfileAvatar.displayName = "ProfileAvatar";

export const BottomNav = memo(({ dimmed = false }: BottomNavProps) => {
  const location = useLocation();
  const navigate = useNavigate();
  const { t } = useTranslation();
  const reduced = usePrefersReducedMotion();
  const spring = reduced ? { duration: 0 } : SPRING;

  const items = [
    { key: "home", icon: House, label: t("nav.home"), path: "/" },
    { key: "reels", icon: CirclePlay, label: t("nav.reels"), path: "/reels" },
    { key: "circles", icon: UsersRound, label: t("nav.circles"), path: "/circles" },
    { key: "profile", icon: null, label: t("nav.profile"), path: "/profile" },
  ];

  const activeLens = (
    <motion.span
      layoutId={reduced ? undefined : "bottomNavPill"}
      className="pbn-active-lens"
      transition={spring}
      aria-hidden="true"
    />
  );

  const renderItem = (item: (typeof items)[number]) => {
    const isActive = location.pathname === item.path;
    const Icon = item.icon;
    return (
      <Link
        key={item.key}
        to={item.path}
        aria-current={isActive ? "page" : undefined}
        aria-label={item.label}
        data-nav-item={item.key}
        data-active={isActive ? "true" : "false"}
        className="pbn-item"
      >
        {isActive && activeLens}
        <span className="pbn-icon-well" aria-hidden="true">
          {Icon ? <Icon strokeWidth={isActive ? 2.3 : 1.85} /> : <ProfileAvatar />}
        </span>
        <span className="pbn-label">{item.label}</span>
      </Link>
    );
  };

  const createLabel = t("nav.create");
  const isCreateActive = location.pathname === "/create";

  return (
    <nav
      aria-label="Primary navigation"
      data-testid="bottom-navigation"
      data-floating-bar="bottom"
      className="prangon-bottom-nav safe-area-bottom"
    >
      <motion.div
        transition={spring}
        animate={{ opacity: dimmed ? 0.94 : 1, y: dimmed && !reduced ? 4 : 0 }}
        className="pbn-glass"
      >
        {items.slice(0, 2).map(renderItem)}
        <motion.button
          type="button"
          whileTap={reduced ? undefined : { scale: 0.96 }}
          transition={spring}
          onClick={() => navigate("/create")}
          aria-label={createLabel}
          aria-current={isCreateActive ? "page" : undefined}
          data-nav-item="create"
          data-active={isCreateActive ? "true" : "false"}
          className="pbn-item pbn-create"
        >
          {isCreateActive && activeLens}
          <span className="pbn-icon-well" aria-hidden="true">
            <Plus strokeWidth={2.4} />
          </span>
          <span className="pbn-label">{createLabel}</span>
        </motion.button>
        {items.slice(2).map(renderItem)}
      </motion.div>
    </nav>
  );
});

BottomNav.displayName = "BottomNav";
