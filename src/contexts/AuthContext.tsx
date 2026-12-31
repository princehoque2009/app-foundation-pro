import { installRichWebPush, clearWebMessageNotifications, setWebPreview } from "@/lib/richWebPush";
import { clearLocalPushSubscription } from "@/lib/push";
import { createContext, useContext, useEffect, useRef, useState, useCallback, ReactNode } from "react";
import { User, Session } from "@supabase/supabase-js";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";

interface AuthContextType {
  user: User | null;
  session: Session | null;
  loading: boolean;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider = ({ children }: { children: ReactNode }) => {
  const [user, setUser] = useState<User | null>(null);
  const [session, setSession] = useState<Session | null>(null);
  const [loading, setLoading] = useState(true);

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
        if (previousId !== null) {
          try { setWebPreview(previousId, false); } catch {}
          void clearWebMessageNotifications().catch(() => {});
          void clearLocalPushSubscription().catch(console.warn);
        }
      }
      identity.current = nextId;
      setSession(nextSession);
      setUser(nextSession?.user ?? null);
      setLoading(false);
    };
    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, nextSession) => {
      authEventReceived = true;
      updateSession(nextSession);
    });
    supabase.auth.getSession().then(({ data: { session } }) => {
      if (!authEventReceived) updateSession(session);
    }).catch(() => { if (!authEventReceived) updateSession(null); });
    return () => { active = false; subscription.unsubscribe(); };
  }, [queryClient]);

  useEffect(() => installRichWebPush(() => identity.current), []);
  const signOut = useCallback(async () => {
    if (identity.current) { try { setWebPreview(identity.current, false); } catch {} }
    void clearWebMessageNotifications().catch(() => {});
    const { error } = await supabase.auth.signOut();
    if (error) throw error;
  }, []);

  return (
    <AuthContext.Provider value={{ user, session, loading, signOut }}>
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
