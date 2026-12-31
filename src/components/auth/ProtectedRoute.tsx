import { activelySuspended, useAccountAccess } from "@/lib/accountAccess";
import { ReactNode, useEffect, useState } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { useAppSettings } from "@/contexts/AppSettingsContext";
import { useRoles } from "@/contexts/RolesContext";
import { isNativeAndroid } from "@/lib/platform";
import { NativeStartupError, NativeUiReady } from "./NativeStartup";
import Maintenance from "@/pages/Maintenance";

interface ProtectedRouteProps {
  children: ReactNode;
  requireAdmin?: boolean;
  requireModerator?: boolean;
  requireAdvisor?: boolean;
  requireSupport?: boolean;
  requireAnyRole?: ("admin" | "moderator" | "advisor" | "support")[];
}

export const ProtectedRoute = ({
  children,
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

  // Independent UI deadline: fetch clients may retry internally or pause even
  // after an aborted fetch. Never leave Android's startup on an access spinner.
  const requiresRoles = settings.maintenance_mode || requireAdmin || requireModerator || requireAdvisor || requireSupport || Boolean(requireAnyRole?.length);
  const accessPending = !!user && (restriction.isLoading || settingsLoading || requiresRoles && rolesLoading);
  const [startupTimedOut,setStartupTimedOut] = useState(false);
  useEffect(()=>{
    setStartupTimedOut(false);
    if(!isNativeAndroid || !accessPending) return;
    const timer=window.setTimeout(()=>setStartupTimedOut(true),12000);
    return ()=>window.clearTimeout(timer);
  },[accessPending,user?.id,location.pathname]);
  if(isNativeAndroid && startupTimedOut && accessPending) return <NativeStartupError message={restriction.isLoading ? "We couldn't verify account access. Check your connection and try again." : "We couldn't load app settings. Check your connection and try again."} />;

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
    return <Navigate to="/auth" replace state={{ from: location }} />;
  }

  if(restriction.isLoading) return <div className="flex min-h-screen items-center justify-center bg-background"><p className="text-sm text-muted-foreground">Checking account access…</p></div>;
  if(isNativeAndroid && (restriction.isError || !restriction.isLoading && !restriction.data)) return <NativeStartupError message="We couldn't verify account access. Check your connection and try again." />;
  if(restriction.isError || !restriction.data) return <div className="flex min-h-screen flex-col gap-4 items-center justify-center bg-background"><p className="text-sm text-muted-foreground">Unable to check account access.</p><button className="rounded-lg border px-4 py-2" onClick={()=>restriction.refetch()}>Retry</button></div>;
  if(restriction.data&&activelySuspended(restriction.data)) return <Navigate to="/suspended" replace/>;

  // Ordinary pages do not need to wait on role lookup; privileged routes and
  // maintenance bypass must still wait for authorization to be known.
  const needsRoles = requiresRoles;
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

  if(isNativeAndroid && settingsError) return <NativeStartupError message="We couldn't load app settings. Check your connection and try again." />;
  if(settingsError) return <div role="alert" className="flex min-h-screen flex-col gap-4 items-center justify-center bg-background px-6"><p className="text-sm text-muted-foreground">Unable to verify app settings.</p><button onClick={()=>void refetchSettings()}>Retry</button></div>;
  
  // Check maintenance mode - admins, moderators, advisors, support can bypass
  const canBypassMaintenance = isAdmin || isModerator || isAdvisor || isSupport;
  if (settings.maintenance_mode && !canBypassMaintenance) {
    return <><Maintenance onRefresh={refetchSettings} />{isNativeAndroid && <NativeUiReady />}</>;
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

  return <>{children}{isNativeAndroid && <NativeUiReady />}</>;
};
