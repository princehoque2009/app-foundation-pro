import { useEffect, ReactNode } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { isNativeAndroid } from "@/lib/platform";
import { nativeRequest } from "@/lib/nativeBridge";
export function NativeUiReady() {
  useEffect(() => {
    if (isNativeAndroid) void nativeRequest("bridge/ui-ready",{},2500).catch(()=>{});
  }, []);
  return null;
}
export function NativeStartupError({ message }: {message:string}) {
  return <div role="alert" className="min-h-screen flex items-center justify-center bg-background px-6">
    <NativeUiReady />
    <div className="max-w-sm text-center space-y-4">
      <h1 className="font-semibold text-xl text-foreground">Couldn't open Prangon</h1>
      <p className="text-sm text-muted-foreground">{message}</p>
      <button className="rounded-xl bg-primary text-primary-foreground font-medium px-6 py-3" onClick={()=>window.location.reload()}>Try again</button>
    </div>
  </div>;
}
export function NativeStartupGate({children}:{children:ReactNode}) {
  const {loading,startupError}=useAuth();
  if(!isNativeAndroid)return <>{children}</>;
  if(startupError)return <NativeStartupError message="We couldn't verify your Android session. Check your connection and try again." />;
  if(loading)return <div className="min-h-screen flex flex-col gap-4 items-center justify-center bg-background" role="status"><div className="animate-spin h-8 w-8 border-4 border-primary border-t-transparent rounded-full"/><p className="text-sm text-muted-foreground">Connecting to Prangon…</p></div>;
  return <>{children}</>;
}
