import { MainLayout } from "@/components/layout/MainLayout";
import { NotificationsList } from "@/components/notifications/NotificationsList";
import { ArrowLeft, BellRing } from "lucide-react";
import { Link, useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";

const Notifications = () => {
  const navigate = useNavigate();
  const { t } = useTranslation();

  return (
    <MainLayout showHeader={false} showBottomNav={false}>
      <div className="prangon-notifications-page max-w-2xl mx-auto px-4 pb-12 pt-3" style={{ paddingTop: "max(12px, env(safe-area-inset-top))" }}>
        <div className="flex items-start gap-3 pb-5">
          <button
            onClick={() => window.history.length > 1 ? navigate(-1) : navigate("/")}
            className="h-11 w-11 shrink-0 rounded-2xl border border-border/60 bg-card hover:bg-muted/70 lg-press flex items-center justify-center"
            aria-label="Go back"
          >
            <ArrowLeft className="h-5 w-5" />
          </button>
          <div className="flex-1 min-w-0"><h1 className="prangon-screen-title">{t("notifications.title")}</h1><Link to="/settings?section=notifications" className="inline-flex min-h-8 items-center text-sm font-medium text-primary hover:underline">Push notification settings</Link></div>
          <span aria-hidden="true" className="relative shrink-0 flex items-center justify-center h-11 w-11 rounded-2xl bg-primary/10 text-primary">
            <BellRing className="h-[19px] w-[19px]" />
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
