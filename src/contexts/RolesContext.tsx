import { createContext, useContext, useEffect, ReactNode } from "react";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { startupDeadline,startupHttpError,retryStartup,retryStartupDelay } from "@/lib/startupRequests";

type AppRole = "admin" | "moderator" | "user" | "advisor" | "support";

interface RolesContextType {
  roles: AppRole[];
  loading: boolean;
  isAdmin: boolean;
  isModerator: boolean;
  isAdvisor: boolean;
  isSupport: boolean;
  hasRole: (role: AppRole) => boolean;
  hasAnyRole: (roles: AppRole[]) => boolean;
  refetch: () => Promise<void>;
}

const RolesContext = createContext<RolesContextType | undefined>(undefined);

export const RolesProvider = ({ children }: { children: ReactNode }) => {
  const { user, loading: authLoading } = useAuth();
  const client=useQueryClient();const id=user?.id;
  const roleQuery=useQuery({queryKey:["startup-roles",id],enabled:!!id&&!authLoading,networkMode:"always",staleTime:10000,retry:retryStartup,retryDelay:retryStartupDelay,
    queryFn:({signal})=>startupDeadline(signal,6500,async abort=>{const {data,error,status}=await supabase.from("user_roles").select("user_id,role").eq("user_id",id!).abortSignal(abort);if(error)throw startupHttpError(status,"Could not verify account roles");const allowed=new Set<AppRole>(["admin","moderator","user","advisor","support"]);return (data??[]).filter(r=>r.user_id===id&&allowed.has(r.role as AppRole)).map(r=>r.role as AppRole);})});
  const roles=id&&!roleQuery.isError?roleQuery.data??[]:[];const loading=!!id&&roleQuery.isLoading;
  const fetchRoles=async()=>{if(id)await roleQuery.refetch();};
  // An account switch cannot reuse another user's roles or late response.
  useEffect(()=>{if(!id)return;const channel=supabase.channel(`user-roles-${id}`).on("postgres_changes",{event:"*",schema:"public",table:"user_roles",filter:`user_id=eq.${id}`},()=>{void client.invalidateQueries({queryKey:["startup-roles",id],exact:true});}).subscribe();return()=>{void supabase.removeChannel(channel);};},[client,id]);

  const hasRole = (role: AppRole): boolean => roles.includes(role);
  const hasAnyRole = (checkRoles: AppRole[]): boolean => 
    checkRoles.some((role) => roles.includes(role));
  
  const isAdmin = roles.includes("admin");
  const isModerator = roles.includes("moderator") || isAdmin;
  const isAdvisor = roles.includes("advisor") || isAdmin;
  const isSupport = roles.includes("support") || isAdmin;

  return (
    <RolesContext.Provider
      value={{
        roles,
        loading: authLoading || loading,
        isAdmin,
        isModerator,
        isAdvisor,
        isSupport,
        hasRole,
        hasAnyRole,
        refetch: fetchRoles,
      }}
    >
      {children}
    </RolesContext.Provider>
  );
};

export const useRoles = () => {
  const context = useContext(RolesContext);
  if (context === undefined) {
    // Return safe defaults if used outside provider
    return {
      roles: [] as AppRole[],
      loading: false,
      isAdmin: false,
      isModerator: false,
      isAdvisor: false,
      isSupport: false,
      hasRole: () => false,
      hasAnyRole: () => false,
      refetch: async () => {},
    };
  }
  return context;
};
