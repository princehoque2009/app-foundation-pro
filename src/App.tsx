import { NativeStartupGate, NativeUiReady } from "@/components/auth/NativeStartup";
import { NativeNavigationBridge } from "@/components/auth/NativeNavigationBridge";
import { isNativeAndroid } from "@/lib/platform";
import { PushEnrollmentNotice } from "@/components/notifications/PushEnrollmentNotice";
import { lazy, Suspense, useCallback, useEffect, useLayoutEffect, useState } from "react";
import { Toaster } from "@/components/ui/toaster";
import { Toaster as Sonner } from "@/components/ui/sonner";
import { TooltipProvider } from "@/components/ui/tooltip";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Routes, Route, useLocation } from "react-router-dom";
import { ThemeProvider } from "next-themes";
import { AuthProvider, useAuth } from "@/contexts/AuthContext";
import { useDeviceEnforcement } from "@/hooks/useDeviceEnforcement";
import { AppSettingsProvider } from "@/contexts/AppSettingsContext";
import { RolesProvider } from "@/contexts/RolesContext";
import { ProtectedRoute } from "@/components/auth/ProtectedRoute";
import { FeatureGate } from "@/components/layout/FeatureGate";
import { SplashScreen } from "@/components/SplashScreen";
import { useSessionTimeout } from "@/hooks/useSessionTimeout";
import { OnboardingSlides } from "@/components/onboarding/OnboardingSlides";
import { CallProvider } from "@/contexts/CallContext";
import { AnniversaryModal } from "@/components/anniversary/AnniversaryModal";
import { useAnniversaryActive } from "@/hooks/useAnniversary";
import { isAnniversaryModalDismissed } from "@/lib/anniversary";

// Split route code so sign-in and Home do not parse the entire social app.
const loadHome = () => import("./pages/Home");
const loadReels = () => import("./pages/Reels");
const loadProfile = () => import("./pages/Profile");
const loadCircles = () => import("./pages/Circles");
const loadMessages = () => import("./pages/Messages");
const loadSearch = () => import("./pages/Search");
const loadNotifications = () => import("./pages/Notifications");
const Home = lazy(loadHome);
const Reels = lazy(loadReels);
const Profile = lazy(loadProfile);
const Circles = lazy(loadCircles);
const Messages = lazy(loadMessages);
const Search = lazy(loadSearch);
const Notifications = lazy(loadNotifications);

const RouteWarmup = () => {
  const { user } = useAuth();
  useEffect(() => {
    if (!user?.id) return;
    const connection = (navigator as Navigator & {connection?: {saveData?: boolean; effectiveType?: string}}).connection;
    if (connection?.saveData || /(?:^|slow-)2g$/.test(connection?.effectiveType || "")) return;
    let cancelled = false;
    let timer: number | undefined;
    const routes = [loadMessages, loadCircles, loadReels, loadProfile, loadNotifications];
    let index = 0;
    // Ease network/CPU load: once signed in, warm one tab at a time, only while visible.
    const warm = async () => {
      if (cancelled || index >= routes.length) return;
      if (document.visibilityState !== "visible") { timer = window.setTimeout(warm, 3000); return; }
      try { await routes[index++](); } catch { /* actual route retries when opened */ }
      if (!cancelled && index < routes.length) timer = window.setTimeout(warm, 1300);
    };
    timer = window.setTimeout(warm, 2000);
    return () => { cancelled = true; if (timer) clearTimeout(timer); };
  }, [user?.id]);
  return null;
};

function RouteLoading() {
  return <div className="min-h-screen bg-background" role="status" aria-label="Loading page"><div className="max-w-2xl mx-auto px-4 pt-5 space-y-4"><div className="h-10 rounded-xl bg-muted" /><div className="h-12 rounded-full w-2/3 bg-muted" /><div className="h-40 rounded-xl bg-muted/60" /></div><span className="sr-only">Loading page</span></div>;
}

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30000,
      gcTime: 300000,
      refetchOnWindowFocus: false,
      retry: 1,
    },
  },
});

const SessionManager = () => { useSessionTimeout(); useDeviceEnforcement(); return null; };

// Secondary pages stay lazy
const Create = lazy(() => import("./pages/Create"));
const UserProfile = lazy(() => import("./pages/UserProfile"));
const Live = lazy(() => import("./pages/Live"));
const Friends = lazy(() => import("./pages/Friends"));
const Settings = lazy(() => import("./pages/Settings"));
const Auth = lazy(() => import("./pages/Auth"));
const NotFound = lazy(() => import("./pages/NotFound"));
const Menu = lazy(() => import("./pages/Menu"));
const HelpSupport = lazy(() => import("./pages/HelpSupport"));
const Admin = lazy(() => import("./pages/Admin"));
const Groups = lazy(() => import("./pages/Groups"));
const GroupChat = lazy(() => import("./pages/GroupChat"));
const Favourites = lazy(() => import("./pages/Favourites"));
const SupportPanel = lazy(() => import("./pages/SupportPanel"));
const ModeratorPanel = lazy(() => import("./pages/ModeratorPanel"));
const AdvisorPanel = lazy(() => import("./pages/AdvisorPanel"));
const About = lazy(() => import("./pages/About"));
const CommunityStandards = lazy(() => import("./pages/CommunityStandards"));
const CookiesPolicy = lazy(() => import("./pages/CookiesPolicy"));
const ManageInfo = lazy(() => import("./pages/ManageInfo"));
const Lab = lazy(() => import("./pages/Lab"));
const SuspendedAccount = lazy(() => import("./pages/SuspendedAccount"));
const PostView = lazy(() => import("./pages/PostView"));
const ActivityLog = lazy(() => import("./pages/ActivityLog"));
const Memories = lazy(() => import("./pages/Memories"));
const Gaming = lazy(() => import("./pages/Gaming"));
const Anniversary = lazy(() => import("./pages/Anniversary"));


const readStartupFlag = (storage: "localStorage"|"sessionStorage",key:string) => {
  try { return window[storage].getItem(key); } catch { return null; }
};
const writeStartupFlag = (storage: "localStorage"|"sessionStorage",key:string) => {
  try { window[storage].setItem(key,"true"); } catch { /* UI still advances */ }
};

const RouteScrollReset = () => {
  const { pathname, hash } = useLocation();
  useEffect(() => {
    const previous = history.scrollRestoration;
    history.scrollRestoration = "manual";
    return () => { history.scrollRestoration = previous; };
  }, []);
  useLayoutEffect(() => {
    if (hash) return; // Preserve actual anchor navigation.
    window.scrollTo({top:0,left:0,behavior:"instant"});
    if (document.scrollingElement) document.scrollingElement.scrollTop = 0;
  }, [pathname]); // Search params/hash changes on the same route do not reset.
  return null;
};


const App = () => {
  const [showSplash, setShowSplash] = useState(() => !readStartupFlag("sessionStorage","hasSeenSplash"));
  const [showOnboarding, setShowOnboarding] = useState(() => !readStartupFlag("localStorage","hasCompletedOnboarding"));
  const anniversaryActive = useAnniversaryActive();
  const [showAnniversary, setShowAnniversary] = useState(
    () => anniversaryActive && !isAnniversaryModalDismissed()
  );

  useEffect(() => {
    document.documentElement.classList.toggle("prangon-v2", anniversaryActive);
    return () => document.documentElement.classList.remove("prangon-v2");
  }, [anniversaryActive]);

  const handleSplashComplete = useCallback(() => {
    writeStartupFlag("sessionStorage","hasSeenSplash");
    setShowSplash(false);
  }, []);

  const handleOnboardingComplete = useCallback(() => {
    writeStartupFlag("localStorage","hasCompletedOnboarding");
    setShowOnboarding(false);
  }, []);

  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider attribute="class" defaultTheme="system" enableSystem>
        <TooltipProvider>
          <Toaster />
          <Sonner />
          {showSplash && <SplashScreen onComplete={handleSplashComplete} />}
          {!showSplash && showOnboarding && (
            <OnboardingSlides onComplete={handleOnboardingComplete} />
          )}
          <BrowserRouter future={{ v7_startTransition: true }}>
            <RouteScrollReset />
            {!showSplash && !showOnboarding && anniversaryActive && showAnniversary && (
              <AnniversaryModal onClose={() => setShowAnniversary(false)} />
            )}
            <AuthProvider>
              <NativeStartupGate>
              <NativeNavigationBridge />
              <SessionManager />
              <RouteWarmup />
              <AppSettingsProvider>
                <RolesProvider>
                  <CallProvider>
                  {!isNativeAndroid && !showSplash && !showOnboarding && <PushEnrollmentNotice />}
                  <Suspense fallback={<RouteLoading />}>
                    <Routes>
                    <Route path="/auth" element={<><Auth />{isNativeAndroid && <NativeUiReady />}</>} />
                    <Route path="/" element={<ProtectedRoute><Home /></ProtectedRoute>} />
                    <Route path="/reels" element={<ProtectedRoute><Reels /></ProtectedRoute>} />
                    <Route path="/create" element={<ProtectedRoute><Create /></ProtectedRoute>} />
                    <Route path="/messages" element={<ProtectedRoute><Messages /></ProtectedRoute>} />
                    <Route path="/profile" element={<ProtectedRoute><Profile /></ProtectedRoute>} />
                    <Route path="/profile/:userId" element={<ProtectedRoute><UserProfile /></ProtectedRoute>} />
                    <Route path="/search" element={<ProtectedRoute><Search /></ProtectedRoute>} />
                    <Route path="/notifications" element={<ProtectedRoute><Notifications /></ProtectedRoute>} />
                    <Route path="/circles" element={<ProtectedRoute><Circles /></ProtectedRoute>} />
                    <Route path="/live" element={<ProtectedRoute><Live /></ProtectedRoute>} />
                    <Route path="/friends" element={<ProtectedRoute><Friends /></ProtectedRoute>} />
                    <Route path="/settings" element={<ProtectedRoute><Settings /></ProtectedRoute>} />
                    <Route path="/menu" element={<ProtectedRoute><Menu /></ProtectedRoute>} />
                    <Route path="/help" element={<ProtectedRoute><HelpSupport /></ProtectedRoute>} />
                    <Route path="/help-support" element={<ProtectedRoute><HelpSupport /></ProtectedRoute>} />
                    <Route path="/admin" element={<ProtectedRoute requireAdmin><Admin /></ProtectedRoute>} />
                    <Route path="/support-panel" element={<ProtectedRoute requireSupport><SupportPanel /></ProtectedRoute>} />
                    <Route path="/moderator-panel" element={<ProtectedRoute requireModerator><ModeratorPanel /></ProtectedRoute>} />
                    <Route path="/advisor-panel" element={<ProtectedRoute requireAdvisor><AdvisorPanel /></ProtectedRoute>} />
                    <Route path="/groups" element={<ProtectedRoute><Groups /></ProtectedRoute>} />
                    <Route path="/groups/:groupId" element={<ProtectedRoute><GroupChat /></ProtectedRoute>} />
                    <Route path="/favourites" element={<ProtectedRoute><Favourites /></ProtectedRoute>} />
                    <Route path="/lab" element={<ProtectedRoute><Lab /></ProtectedRoute>} />
                    <Route path="/page/:pageId" element={<ProtectedRoute><Lab /></ProtectedRoute>} />
                    <Route path="/community/:groupId" element={<ProtectedRoute><Lab /></ProtectedRoute>} />
                    <Route path="/about" element={<About />} />
                    <Route path="/community-standards" element={<CommunityStandards />} />
                    <Route path="/cookies-policy" element={<CookiesPolicy />} />
                    <Route path="/manage-info" element={<ManageInfo />} />
                    <Route path="/post/:postId" element={<ProtectedRoute><PostView /></ProtectedRoute>} />
                    <Route path="/activity-log" element={<ProtectedRoute><ActivityLog /></ProtectedRoute>} />
                    <Route path="/memories" element={<ProtectedRoute><Memories /></ProtectedRoute>} />
                    <Route path="/gaming" element={<ProtectedRoute><Gaming /></ProtectedRoute>} />
                    <Route path="/anniversary" element={<ProtectedRoute><Anniversary /></ProtectedRoute>} />
                    <Route path="/suspended" element={<SuspendedAccount />} />
                    <Route path="*" element={<NotFound />} />
                    </Routes>
                  </Suspense>
                  </CallProvider>
                </RolesProvider>
              </AppSettingsProvider>
            </NativeStartupGate>
            </AuthProvider>
          </BrowserRouter>
        </TooltipProvider>
      </ThemeProvider>
    </QueryClientProvider>
  );
};

export default App;
