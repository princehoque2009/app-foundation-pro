import { MessageCircle, Phone, Users, Settings2 } from "lucide-react";
import { motion } from "framer-motion";
import { memo } from "react";
import { usePrefersReducedMotion, SPRING } from "@/hooks/useScrollCollapse";
import "@/components/layout/BottomNav.css";

export type MessengerTab = "chats" | "calls" | "people" | "settings";

const TABS = [
  { key: "chats", label: "Chats", icon: MessageCircle },
  { key: "calls", label: "Calls", icon: Phone },
  { key: "people", label: "People", icon: Users },
  { key: "settings", label: "Settings", icon: Settings2 },
] as const;

interface MessengerTabBarProps {
  active: MessengerTab;
  onChange: (tab: MessengerTab) => void;
  unreadCount?: number;
}

// The same shared lens, optical material, safe-area geometry and touch targets
// used by the primary app; only the number of tabs and their actions differ.
export const MessengerTabBar = memo(({ active, onChange, unreadCount = 0 }: MessengerTabBarProps) => {
  const reduced = usePrefersReducedMotion();
  const spring = reduced ? { duration: 0 } : SPRING;
  return (
    <nav aria-label="Messenger navigation" data-testid="messenger-bottom-navigation" data-floating-bar="bottom" className="prangon-bottom-nav messenger-bottom-nav safe-area-bottom">
      <div className="pbn-glass">
        {TABS.map(({ key, label, icon: Icon }) => {
          const isActive = active === key;
          return (
            <motion.button key={key} type="button" onClick={() => onChange(key)}
              whileTap={reduced ? undefined : { scale: 0.96 }} transition={spring}
              aria-current={isActive ? "page" : undefined} aria-label={key === "chats" && unreadCount > 0 ? `Chats, ${unreadCount} unread messages` : label}
              data-nav-item={key} data-active={isActive ? "true" : "false"} className="pbn-item">
              {isActive && <motion.span layoutId={reduced ? undefined : "messengerNavPill"} className="pbn-active-lens" transition={spring} aria-hidden="true" />}
              <span className="pbn-icon-well" aria-hidden="true">
                <Icon strokeWidth={isActive ? 2.3 : 1.85} />
                {key === "chats" && unreadCount > 0 && (
                  <span className="pbn-unread-badge">{unreadCount > 99 ? "99+" : unreadCount}</span>
                )}
              </span>
              <span className="pbn-label">{label}</span>
            </motion.button>
          );
        })}
      </div>
    </nav>
  );
});
MessengerTabBar.displayName = "MessengerTabBar";
