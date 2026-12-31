import { attachmentName } from "@/lib/chatMedia";
// Shared chat items are derived from the already-decrypted, visible message
// list. Never re-fetch ciphertext or expose messages the user has hidden.
export const safeChatUrl = (value?: string | null): string | null => {
  if(!value) return null;
  try { const url=new URL(value); return ["https:","http:"].includes(url.protocol)?url.href:null; }
  catch { return null; }
};
export const chatUrls = (text?: string|null): string[] => {
  const found=text?.match(/https?:\/\/[^\s<>"']+/gi)||[];
  const links=found.map(value=>safeChatUrl(value.replace(/[.,;!?)\]}]+$/g,""))).filter((url):url is string=>!!url);
  return [...new Set(links)];
};
export const attachmentLabel=(url?: string|null): string=>{
  try {
    const name=attachmentName(url);if(name)return name;
    const pathname=new URL(url||"").pathname;
    const ext=pathname.split(".").pop()?.match(/^[a-z0-9]{1,8}$/i)?.[0]?.toUpperCase();
    return ext? `${ext} attachment`:"File attachment";
  } catch {return "File attachment";}
};
