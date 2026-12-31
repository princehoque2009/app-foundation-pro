import { clearLocalPushSubscription } from "@/lib/push";
import { createContext, useContext, useEffect, useRef, useState, useCallback, ReactNode } from "react";
import { User, Session } from "@supabase/supabase-js";
import { useQueryClient } from "@tanstack/react-query";
import { isNativeAndroid } from "@/lib/platform";
import { supabase } from "@/integrations/supabase/client";

interface AuthContextType {
  user: User | null;
  session: Session | null;
  loading: boolean;
  startupError: boolean;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider = ({ children }: { children: ReactNode }) => {
  const [user, setUser] = useState<User | null>(null);
  const [session, setSession] = useState<Session | null>(null);
  const [loading, setLoading] = useState(true);
  const [startupError, setStartupError] = useState(false);

  const queryClient = useQueryClient();
  const identity = useRef<string | null | undefined>(undefined);

  useEffect(() => {
    let active = true;
    let authEventReceived = false;
    const updateSession = (nextSession: Session | null) => {
      if (!active) return;
      const nextId = nextSession?.user?.id ?? null;
      const previousId = identity.current;
      if (previousId !== undefined && previousId !== nextId) {
        // Cancel in-flight account queries and clear cached private data before rendering another user.
        void queryClient.cancelQueries();
        queryClient.clear();
        if (previousId !== null) void clearLocalPushSubscription().catch(console.warn);
      }
      identity.current = nextId;
      setSession(nextSession);
      setUser(nextSession?.user ?? null);
      setStartupError(false);
      setLoading(false);
    };
    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, nextSession) => {
      authEventReceived = true;
      updateSession(nextSession);
    });
    const failed = () => {
      if (!active || authEventReceived) return;
      if (isNativeAndroid) { setStartupError(true); setLoading(false); }
      else updateSession(null);
    };
    supabase.auth.getSession().then(({ data: { session }, error }) => {
      if (error && isNativeAndroid) { failed(); return; }
      if (!authEventReceived) updateSession(session);
    }).catch(failed);
    return () => { active = false; subscription.unsubscribe(); };
  }, [queryClient]);

  const signOut = useCallback(async () => {
    const { error } = await supabase.auth.signOut();
    if (error) throw error;
  }, []);

  return (
    <AuthContext.Provider value={{ user, session, loading, startupError, signOut }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
};
