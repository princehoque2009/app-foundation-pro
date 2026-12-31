import { useEffect } from "react";
import { useNavigate } from "react-router-dom";
import { useAuth } from "@/contexts/AuthContext";
import { isNativeAndroid } from "@/lib/platform";
import { consumeNativeNavigation, subscribeNativeNavigation, nativeRequest } from "@/lib/nativeBridge";

/** The native host already resolves a notification for this account; verify
 * again against the current React auth owner before using its relative route.
 * Cold starts recover the real web incoming call ring through normal RLS and
 * existing expiry logic, never auto-answer or start native WebRTC. */
export const NativeNavigationBridge=()=>{
  const {user,loading}=useAuth();
  const navigate=useNavigate();
  useEffect(()=>{
    if(!isNativeAndroid||loading||!user?.id)return;
    const consume=()=>{const path=consumeNativeNavigation(user.id);if(path)navigate(path);};
    const unsubscribe=subscribeNativeNavigation(consume);
    consume();
    return unsubscribe;
  },[user?.id,loading,navigate]);
  useEffect(()=>{
    if(!isNativeAndroid)return;
    const send=()=>{void nativeRequest("ui/theme",{dark:document.documentElement.classList.contains("dark")},4000).catch(()=>{});};
    const observer=new MutationObserver(send);
    observer.observe(document.documentElement,{attributes:true,attributeFilter:["class"]});
    send();return()=>observer.disconnect();
  },[]);
  return null;
};
