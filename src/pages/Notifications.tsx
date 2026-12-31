import { MainLayout } from "@/components/layout/MainLayout";
import { NotificationsList } from "@/components/notifications/NotificationsList";
import { ArrowLeft, Bell } from "lucide-react";
import { useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { useNotifications } from "@/hooks/useNotifications";

const Notifications = () => {
  const navigate = useNavigate();
  const { t } = useTranslation();
  const { unreadCount } = useNotifications();

  return (
    <MainLayout showBottomNav={false}>
      <div className="max-w-2xl mx-auto px-4 pb-12 pt-3">
        <div className="flex items-start gap-3 pb-5">
          <button
            onClick={() => navigate(-1)}
            className="h-11 w-11 shrink-0 rounded-2xl border border-border/60 bg-card hover:bg-muted/70 lg-press flex items-center justify-center"
            aria-label="Go back"
          >
            <ArrowLeft className="h-5 w-5" />
          </button>
          <div className="flex-1 min-w-0"><h1 className="prangon-screen-title">{t("notifications.title")}</h1><p className="text-sm text-muted-foreground mt-1">Stay up to date with your connections and activity.</p></div>
          <span className="relative shrink-0 flex items-center justify-center h-11 w-11 rounded-2xl bg-primary/10 text-primary">
            <Bell className="h-[19px] w-[19px]" />
            {unreadCount > 0 && (
              <span className="absolute top-1 right-1 min-w-[16px] h-4 px-1 rounded-full bg-primary text-primary-foreground text-[9px] font-bold flex items-center justify-center ring-2 ring-background">
                {unreadCount > 99 ? "99+" : unreadCount}
              </span>
            )}
          </span>
        </div>
        <div className="rounded-3xl border border-border/60 bg-card/90 p-3 sm:p-4 shadow-sm">
          <NotificationsList />
        </div>
      </div>
    </MainLayout>
  );
};

export default Notifications;
