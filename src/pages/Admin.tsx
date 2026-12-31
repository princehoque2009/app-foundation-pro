import { useSearchParams } from "react-router-dom";
import { useRoles } from "@/contexts/RolesContext";
import { AdminLayout, ADMIN_SECTIONS } from "@/components/admin/AdminLayout";
import { AdminDashboard } from "@/components/admin/AdminDashboard";
import { AdminUserManagement } from "@/components/admin/AdminUserManagement";
import { AdminMessengerControl } from "@/components/admin/AdminMessengerControl";
import { AdminReports } from "@/components/admin/AdminReports";
import { AdminVerifications } from "@/components/admin/AdminVerifications";
import { AdminNotifications } from "@/components/admin/AdminNotifications";
import { AdminAppSettings } from "@/components/admin/AdminAppSettings";
import { AdminLogsViewer } from "@/components/admin/AdminLogsViewer";
import { AdminAnnouncements } from "@/components/admin/AdminAnnouncements";
import { AdvancedRevenuePanel } from "@/components/admin/AdvancedRevenuePanel";
import { AdvertisementPanel } from "@/components/admin/AdvertisementPanel";
import { AdminSupport } from "@/components/admin/AdminSupport";
import { AdminContentOverview } from "@/components/admin/AdminContentOverview";
import { AdminFeatureControls } from "@/components/admin/AdminFeatureControls";

const Admin = () => {
  const { isAdmin, loading } = useRoles();
  const [params,setParams]=useSearchParams();
  const activeSection=ADMIN_SECTIONS.some(s=>s.id===params.get("section"))?params.get("section")!:"dashboard";
  const filter=params.get("filter")||undefined;
  const setActiveSection=(section:string,filter?:string)=>setParams(section==="dashboard"?{}:{section,...(filter?{filter}:{})});

  // Loading state is handled by ProtectedRoute with requireAdmin
  if (loading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background">
        <div className="animate-spin h-8 w-8 border-4 border-primary border-t-transparent rounded-full" />
      </div>
    );
  }

  // Access control is now handled by ProtectedRoute with requireAdmin prop
  if (!isAdmin) return null;

  const renderContent = () => {
    switch (activeSection) {
      case "dashboard":
        return <AdminDashboard onNavigate={setActiveSection} />;
      case "users":
        return <AdminUserManagement initialMember={filter} />;
      case "content": return <AdminContentOverview onNavigate={setActiveSection}/>;
      case "support": return <AdminSupport initialFilter={filter}/>;
      case "messenger":
        return <AdminMessengerControl />;
      case "reports":
        return <AdminReports initialFilter={filter} />;
      case "verification":
        return <AdminVerifications initialFilter={filter} />;
      case "notifications":
        return (
          <div className="space-y-6">
            <AdminAnnouncements />
            <AdminNotifications />
          </div>
        );
      case "advertisements":
        return <AdvertisementPanel />;
      case "settings":
        return <AdminFeatureControls showConfiguration />;
      case "revenue":
        return <AdvancedRevenuePanel />;
      case "logs":
        return <AdminLogsViewer />;
      case "features":
        return <AdminFeatureControls />;
      default:
        return <AdminDashboard onNavigate={setActiveSection} />;
    }
  };

  return (
    <AdminLayout activeSection={activeSection} onSectionChange={setActiveSection}>
      {renderContent()}
    </AdminLayout>
  );
};

export default Admin;
