import { activelySuspended, useAccountAccess } from "@/lib/accountAccess";
import { ReactNode } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { useRoles } from "@/contexts/RolesContext";
import Maintenance from "@/pages/Maintenance";

interface ProtectedRouteProps {
  children: ReactNode;
  unauthenticated?: ReactNode;
  requireAdmin?: boolean;
  requireModerator?: boolean;
  requireAdvisor?: boolean;
  requireSupport?: boolean;
  requireAnyRole?: ("admin" | "moderator" | "advisor" | "support")[];
}

export const ProtectedRoute = ({
  children,
  unauthenticated,
  requireAdmin = false,
  requireModerator = false,
  requireAdvisor = false,
  requireSupport = false,
  requireAnyRole,
}: ProtectedRouteProps) => {
  const { user, loading: authLoading, startupError: authError } = useAuth();
  const { settings, loading: settingsLoading, startupError: settingsError, refetch: refetchSettings } = useAppSettings();
  const { isAdmin, isModerator, isAdvisor, isSupport, hasAnyRole, loading: rolesLoading } = useRoles();
  const location = useLocation();
  const restriction=useAccountAccess(user?.id);

  if(authError) return <div role="alert" className="flex min-h-screen flex-col gap-4 items-center justify-center bg-background px-6 text-center"><p className="text-sm text-muted-foreground">Unable to verify your session. Check your connection and try again.</p><button className="rounded-lg border px-4 py-2" onClick={()=>window.location.reload()}>Retry</button></div>;
  // Show loading while checking auth
  if (authLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background">
        <div className="flex flex-col items-center gap-4">
          <div className="animate-spin h-8 w-8 border-4 border-primary border-t-transparent rounded-full" />
          <p className="text-sm text-muted-foreground animate-pulse">Loading...</p>
        </div>
      </div>
    );
  }

  // Redirect to auth if not logged in
  if (!user) {
    return unauthenticated ?? <Navigate to="/auth" replace state={{ from: location }} />;
  }

  if(restriction.isLoading) return <div className="flex min-h-screen items-center justify-center bg-background"><p className="text-sm text-muted-foreground">Checking account access…</p></div>;
  if(restriction.isError || !restriction.data) return <div className="flex min-h-screen flex-col gap-4 items-center justify-center bg-background"><p className="text-sm text-muted-foreground">Unable to check account access.</p><button className="rounded-lg border px-4 py-2" onClick={()=>restriction.refetch()}>Retry</button></div>;
  if(restriction.data&&activelySuspended(restriction.data)) return <Navigate to="/suspended" replace/>;

  // Ordinary pages do not need to wait on role lookup; privileged routes and
  // maintenance bypass must still wait for authorization to be known.
  const needsRoles = settings.maintenance_mode || requireAdmin || requireModerator || requireAdvisor || requireSupport || Boolean(requireAnyRole?.length);
  if (settingsLoading || (needsRoles && rolesLoading)) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background">
        <div className="flex flex-col items-center gap-4">
          <div className="animate-spin h-8 w-8 border-4 border-primary border-t-transparent rounded-full" />
          <p className="text-sm text-muted-foreground animate-pulse">Loading settings...</p>
        </div>
      </div>
    );
  }

  if(settingsError) return <div role="alert" className="flex min-h-screen flex-col gap-4 items-center justify-center bg-background px-6 text-center"><p className="text-sm text-muted-foreground">Unable to verify app settings. Check your connection and try again.</p><button className="rounded-lg border px-4 py-2" onClick={()=>void refetchSettings()}>Retry</button></div>;
  // Check maintenance mode - admins, moderators, advisors, support can bypass
  const canBypassMaintenance = isAdmin || isModerator || isAdvisor || isSupport;
  if (settings.maintenance_mode && !canBypassMaintenance) {
    return <Maintenance onRefresh={refetchSettings} />;
  }

  // Check role requirements
  if (requireAdmin && !isAdmin) {
    return <Navigate to="/" replace />;
  }

  if (requireModerator && !isModerator) {
    return <Navigate to="/" replace />;
  }

  if (requireAdvisor && !isAdvisor) {
    return <Navigate to="/" replace />;
  }

  if (requireSupport && !isSupport) {
    return <Navigate to="/" replace />;
  }

  // Check if user has any of the specified roles
  if (requireAnyRole && requireAnyRole.length > 0) {
    if (!hasAnyRole(requireAnyRole)) {
      return <Navigate to="/" replace />;
    }
  }

  return <>{children}</>;
};
