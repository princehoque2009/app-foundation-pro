import { createContext, useContext, useEffect, useState, useRef, useCallback, ReactNode } from "react";
import { supabase, fetchPublicStartupSettings } from "@/integrations/supabase/client";
import { StartupRequestError, startupDeadline, retryStartup } from "@/lib/startupRequests";
import { toast } from "@/hooks/use-toast";

export interface AppSettings {
  maintenance_mode: boolean;
  messaging_enabled: boolean;
  group_chats_enabled: boolean;
  voice_messages_enabled: boolean;
  calls_enabled: boolean;
  message_requests_enabled: boolean;
  phone_login_enabled: boolean;
  require_dob: boolean;
  min_age_required: number;
  // Feature toggles managed via Admin → System Controls
  stories_enabled: boolean;
  explore_enabled: boolean;
  notifications_enabled: boolean;
  posting_enabled: boolean;
  profile_editing_enabled: boolean;
}

interface AppSettingsContextType {
  settings: AppSettings;
  loading: boolean;
  startupError: boolean;
  refetch: () => Promise<void>;
  isFeatureEnabled: (feature: keyof AppSettings) => boolean;
}

const DEFAULT_SETTINGS: AppSettings = {
  maintenance_mode: false,
  messaging_enabled: true,
  group_chats_enabled: true,
  voice_messages_enabled: true,
  calls_enabled: true,
  message_requests_enabled: true,
  phone_login_enabled: true,
  require_dob: true,
  min_age_required: 13,
  stories_enabled: true,
  explore_enabled: true,
  notifications_enabled: true,
  posting_enabled: true,
  profile_editing_enabled: true,
};

const AppSettingsContext = createContext<AppSettingsContextType | undefined>(undefined);

export const AppSettingsProvider = ({ children }: { children: ReactNode }) => {
  const [settings, setSettings] = useState<AppSettings>(DEFAULT_SETTINGS);
  const [loading, setLoading] = useState(true);
  const [startupError, setStartupError] = useState(false);

  const alive=useRef(true),pending=useRef<Promise<void>|null>(null),queued=useRef(false);
  const fetchSettings=useCallback((refresh=false):Promise<void>=>{
    if(pending.current){if(refresh)queued.current=true;return pending.current;}
    const work=async()=>{
      do {
        queued.current=false;
        try{
          let rows:Awaited<ReturnType<typeof fetchPublicStartupSettings>>;
          try{rows=await startupDeadline(undefined,5500,fetchPublicStartupSettings);}catch(e){
            if(!retryStartup(0,e)&&!(e instanceof TypeError))throw e;
            await new Promise(resolve=>setTimeout(resolve,250));rows=await startupDeadline(undefined,5500,fetchPublicStartupSettings);
          }
          if(!rows.some(r=>r.setting_key==="maintenance_mode"&&(r.setting_value===true||r.setting_value===false||r.setting_value==="true"||r.setting_value==="false")))throw new StartupRequestError("Could not verify maintenance status");
          const next:AppSettings={...DEFAULT_SETTINGS};
          for(const row of rows){const key=row.setting_key as keyof AppSettings,value=row.setting_value;if(!(key in next))continue;if(typeof DEFAULT_SETTINGS[key]==="boolean"){if(value===true||value===false||value==="true"||value==="false")(next[key] as boolean)=value===true||value==="true";}else if(typeof DEFAULT_SETTINGS[key]==="number"){const n=Number(value);if(Number.isFinite(n))(next[key] as number)=n;}}
          if(alive.current){setSettings(next);setStartupError(false);}
        }catch{if(alive.current)setStartupError(true);}
        finally{if(alive.current)setLoading(false);}
      }while(queued.current&&alive.current);
    };
    const started=work().finally(()=>{pending.current=null;});pending.current=started;return started;
  },[]);
  // Public settings can start alongside auth; do not wait for encrypted/native session.
  useEffect(()=>{alive.current=true;void fetchSettings();return()=>{alive.current=false;};},[fetchSettings]);

  // Real-time subscription for immediate updates
  useEffect(() => {
    const channel = supabase
      .channel("app-settings-changes")
      .on(
        "postgres_changes",
        {
          event: "*",
          schema: "public",
          table: "app_settings",
        },
        (payload) => {
          // Immediately refetch to ensure consistency
          void fetchSettings(true);
          
          // Show toast for important changes
          if (payload.new && typeof payload.new === "object" && "setting_key" in payload.new) {
            const key = payload.new.setting_key;
            if (key === "maintenance_mode") {
              const isEnabled = payload.new.setting_value === true || payload.new.setting_value === "true";
              if (isEnabled) {
                toast({
                  title: "Maintenance Mode Activated",
                  description: "The app is now in maintenance mode.",
                  variant: "destructive",
                });
              }
            }
          }
        }
      )
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [fetchSettings]);

  const isFeatureEnabled = (feature: keyof AppSettings): boolean => {
    const value = settings[feature];
    return typeof value === "boolean" ? value : true;
  };

  return (
    <AppSettingsContext.Provider
      value={{
        settings,
        loading,
        startupError,
        refetch: () => fetchSettings(true),
        isFeatureEnabled,
      }}
    >
      {children}
    </AppSettingsContext.Provider>
  );
};

export const useAppSettings = () => {
  const context = useContext(AppSettingsContext);
  if (context === undefined) {
    // Return safe defaults if used outside provider
    return {
      settings: DEFAULT_SETTINGS,
      loading: false,
      startupError: true,
      refetch: async () => {},
      isFeatureEnabled: () => true,
    };
  }
  return context;
};
