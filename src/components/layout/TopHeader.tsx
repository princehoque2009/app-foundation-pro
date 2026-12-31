import { Search, Bell, Users, Menu as MenuIcon, MessageCircle, ArrowLeft } from "lucide-react";
import { Link, useNavigate, useLocation } from "react-router-dom";
import { useNotifications } from "@/hooks/useNotifications";
import { useConversations } from "@/hooks/useConversations";
import prangonLogo from "@/assets/prangon-logo.png";
import { cn } from "@/lib/utils";
import { useMemo, memo } from "react";
import { AnniversaryBadge } from "@/components/anniversary/AnniversaryBadge";
import { NewYearMark } from "@/components/newyear/NewYearMark";
import { useNewYearPhase } from "@/hooks/useNewYear";

const IconLink = ({
  to,
  onClick,
  label,
  children,
  count = 0,
  active,
}: {
  to?: string;
  onClick?: () => void;
  label: string;
  children: React.ReactNode;
  count?: number;
  active?: boolean;
}) => {
  const cls = cn(
    "prangon-header-action relative lg-press lg-focus transition-all duration-200",
    active 
      ? "prangon-header-action-active"
      : "text-foreground hover:text-primary"
  );
  const badge = count > 0 && (
    <span className="absolute -top-0.5 -right-0.5 min-w-[16px] sm:min-w-[18px] h-[16px] sm:h-[18px] px-0.5 sm:px-1 rounded-full bg-primary text-primary-foreground text-[9px] sm:text-[10px] font-bold flex items-center justify-center ring-2 ring-background shadow-sm animate-bounce-in">
      {count > 99 ? "99+" : count}
    </span>
  );
  if (to) {
    return (
      <Link to={to} aria-label={label} aria-current={active ? "page" : undefined} className={cls}>
        {children}
        {badge}
      </Link>
    );
  }
  return (
    <button onClick={onClick} aria-label={label} className={cls}>
      {children}
      {badge}
    </button>
  );
};

export const TopHeader = memo(() => {
  const newYearPhase = useNewYearPhase();
  const { unreadCount } = useNotifications();
  const { conversations } = useConversations();
  const navigate = useNavigate();
  const location = useLocation();
  const isHome = location.pathname === "/";

  const unreadMessages = useMemo(() => {
    if (!conversations) return 0;
    return conversations.filter((c: any) => c?.lastMessage && !c.lastMessage.is_read).length;
  }, [conversations]);

  return (
    <header data-liquid-floating="true" data-floating-bar="top" className="prangon-header prangon-floating-top">
      <div className="prangon-header-inner">
        {/* Left - logo + back - can shrink */}
        <div className="flex min-w-0 flex-1 items-center gap-1">
          {!isHome && (
            <button
              onClick={() => (window.history.length > 1 ? navigate(-1) : navigate("/"))}
              aria-label="Back"
              className="prangon-header-action shrink-0 lg-press lg-focus"
            >
              <ArrowLeft className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={2} />
            </button>
          )}
          <Link to="/" className="flex min-w-0 shrink items-center gap-2 pl-0.5 sm:pl-1 lg-press lg-focus rounded-full group overflow-hidden">
            <img
              src={prangonLogo}
              alt="Prangon"
              className="pointer-events-none h-[23px] sm:h-[33px] w-auto max-w-full shrink select-none object-contain object-left transition-transform duration-200 group-hover:scale-[1.02]"
              decoding="async"
              draggable={false}
              onContextMenu={(e) => e.preventDefault()}
            />
          </Link>
          {newYearPhase !== "inactive" && <span className="prangon-ny-header-mark" title="New Year 2027"><NewYearMark /> 2027</span>}
          <Link to="/anniversary" aria-label="Prangon v2.0 Anniversary" className="shrink-0 hidden sm:block">
            <AnniversaryBadge />
          </Link>
        </div>

        {/* Right - icons - always shrink-0, tight gap on mobile */}
        <div className="flex shrink-0 items-center gap-0.5 sm:gap-1 ml-auto">
          <div className="shrink-0">
            <IconLink to="/search" label="Search" active={location.pathname === "/search"}>
              <Search className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={1.75} />
            </IconLink>
          </div>
          <div className="hidden sm:flex shrink-0">
            <IconLink to="/friends" label="Followers" active={location.pathname === "/friends"}>
              <Users className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={1.75} />
            </IconLink>
          </div>

          <div className="h-5 sm:h-6 w-px bg-border/60 mx-0.5 sm:mx-1 hidden sm:block shrink-0" />

          <IconLink to="/messages" label="Messages" active={location.pathname === "/messages"} count={unreadMessages}>
            <MessageCircle className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={1.75} />
          </IconLink>
          <IconLink to="/notifications" label="Notifications" active={location.pathname === "/notifications"} count={unreadCount}>
            <Bell className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={1.75} />
          </IconLink>

          {/* Menu - ALWAYS visible, never collapse - fixes hamburger going outside */}
          <IconLink onClick={() => navigate("/menu")} label="Menu">
            <MenuIcon className="h-[18px] w-[18px] sm:h-[20px] sm:w-[20px]" strokeWidth={1.75} />
          </IconLink>
        </div>
      </div>
    </header>
  );
});

TopHeader.displayName = "TopHeader";
