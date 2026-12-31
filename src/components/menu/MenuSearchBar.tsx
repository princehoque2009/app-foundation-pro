import { useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { Input } from "@/components/ui/input";
import { Search, X, ArrowUpRight } from "lucide-react";
import { cn } from "@/lib/utils";

export interface MenuSearchItem {
  id: string;
  label: string;
  description?: string;
  path?: string;
  category: string;
  keywords?: string;
  onClick?: () => void;
}

// Actual subsection destinations; menu rows themselves are supplied by Menu,
// so visible entries and role-gated results cannot drift apart.
export const MENU_SEARCH_DESTINATIONS: MenuSearchItem[] = [
  {id:"home",label:"Home Feed",description:"See posts",path:"/",category:"Menu",keywords:"timeline"},
  {id:"profile",label:"My Profile",description:"View and edit profile",path:"/profile",category:"Menu",keywords:"avatar bio"},
  {id:"circles",label:"Circles",path:"/circles",category:"Menu"},
  {id:"create",label:"Create Post",path:"/create",category:"Menu",keywords:"publish"},
  {id:"discover",label:"Discover People",path:"/friends?tab=discover",category:"People",keywords:"suggestions friends"},
  {id:"find-people",label:"Search People",path:"/friends?tab=search",category:"People",keywords:"find people friends username"},
  {id:"account",label:"Account Settings",description:"Email, password, personal info",path:"/settings?section=account",category:"Settings"},
  {id:"privacy",label:"Privacy",description:"Account visibility",path:"/settings?section=privacy",category:"Settings",keywords:"account type two factor 2fa"},
  {id:"security",label:"Security",description:"Devices and login activity",path:"/settings?section=security",category:"Settings",keywords:"device management login activity"},
  {id:"notification-settings",label:"Notification Settings",description:"Push and email alerts",path:"/settings?section=notifications",category:"Settings",keywords:"push notifications sound"},
  {id:"appearance",label:"Appearance",description:"Theme, language, sound",path:"/settings?section=appearance",category:"Settings"},
  {id:"dark-mode",label:"Dark Mode",description:"Light, dark and system theme",path:"/settings?section=appearance&focus=theme",category:"Settings",keywords:"light mode theme"},
  {id:"language",label:"Language",path:"/settings?section=appearance&focus=language",category:"Settings",keywords:"english bangla bengali"},
  {id:"sound",label:"Sound & Vibration",path:"/settings?section=appearance&focus=sound",category:"Settings",keywords:"haptics"},
  {id:"data-storage",label:"Data & Storage",path:"/settings?section=data",category:"Settings",keywords:"cache download export"},
  {id:"safety",label:"Safety",path:"/settings?section=safety",category:"Settings"},
  {id:"verification",label:"Verification",path:"/settings?section=verification",category:"Settings",keywords:"verified badge"},
  {id:"terms",label:"Privacy & Terms",path:"/settings?section=terms",category:"Settings"},
  {id:"account-control",label:"Account Control",description:"Sign out and account deletion",path:"/settings?section=account-control",category:"Settings",keywords:"log out logout deactivate"},
  {id:"support-ticket",label:"Contact Support",path:"/help?tab=support",category:"Support",keywords:"help feedback ticket"},
  {id:"report",label:"Report a Problem",path:"/help?tab=report",category:"Support",keywords:"bug issue abuse"},
  {id:"my-reports",label:"My reports",description:"Track submitted report statuses",path:"/help?tab=my-reports",category:"Support",keywords:"report history submitted moderation receipt"},
  {id:"policies",label:"Help Policies",path:"/help?tab=policies",category:"Support",keywords:"guidelines rules"},
];

const normalize = (value: string) => value.toLowerCase().replace(/[^\p{L}\p{N}]+/gu," ").trim();
const rank = (item: MenuSearchItem, query: string) => {
  const label=normalize(item.label), detail=normalize([item.description,item.keywords,item.category].filter(Boolean).join(" "));
  if(label===query) return 0;
  if(label.startsWith(query)) return 1;
  if(label.includes(query)) return 2;
  if(query.split(" ").every(word=>label.includes(word))) return 3;
  if(query.split(" ").every(word=>`${label} ${detail}`.includes(word))) return 4;
  return Infinity;
};

export const MenuSearchBar = ({ items, onItemSelect }: { items: MenuSearchItem[]; onItemSelect?: () => void }) => {
  const navigate = useNavigate();
  const inputRef=useRef<HTMLInputElement>(null);
  const [query,setQuery]=useState("");
  const [isFocused,setIsFocused]=useState(false);
  const [active,setActive]=useState(0);
  const filteredItems=useMemo(()=>{
    const normalized=normalize(query);
    if(!normalized)return [];
    return items.map(item=>({item,rank:rank(item,normalized)})).filter(x=>Number.isFinite(x.rank)).sort((a,b)=>a.rank-b.rank).slice(0,12).map(x=>x.item);
  },[items,query]);
  const showResults=isFocused&&!!query.trim();
  const selected=filteredItems[Math.min(active,Math.max(0,filteredItems.length-1))];

  const handleSelect=(item: MenuSearchItem)=>{
    setQuery("");setActive(0);setIsFocused(false);
    if(item.onClick)item.onClick();else if(item.path)navigate(item.path);
    onItemSelect?.();
  };

  return (
    <div className="relative" onFocusCapture={()=>setIsFocused(true)} onBlurCapture={event=>{if(!event.currentTarget.contains(event.relatedTarget as Node))setIsFocused(false);}}>
      <div className="relative">
        <Search className="absolute z-10 pointer-events-none left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted-foreground" aria-hidden="true"/>
        <Input ref={inputRef} value={query} role="combobox" aria-label="Search menu" aria-autocomplete="list"
          aria-expanded={showResults} aria-controls={showResults?"menu-search-results":undefined}
          aria-activedescendant={showResults&&selected?`menu-search-${selected.id}`:undefined}
          onChange={e=>{setQuery(e.target.value);setActive(0);setIsFocused(true);}}
          onKeyDown={e=>{
            if(e.key==="Escape"){setIsFocused(false);return;}
            if(!filteredItems.length)return;
            if(e.key==="ArrowDown"||e.key==="ArrowUp"){e.preventDefault();setIsFocused(true);const next=(active+(e.key==="ArrowDown"?1:-1)+filteredItems.length)%filteredItems.length;setActive(next);document.getElementById(`menu-search-${filteredItems[next].id}`)?.scrollIntoView({block:"nearest"});}
            if(e.key==="Enter"&&showResults&&selected){e.preventDefault();handleSelect(selected);}
          }}
          placeholder="Search menu and settings" className="pl-10 pr-10 bg-muted border-0 rounded-full"/>
        {query&&<button type="button" aria-label="Clear menu search" onClick={()=>{setQuery("");setActive(0);inputRef.current?.focus();}} className="absolute right-3 top-1/2 -translate-y-1/2 p-1 rounded-full hover:bg-background/50"><X className="h-4 w-4 text-muted-foreground"/></button>}
      </div>
      {showResults&&<div className="absolute top-full left-0 right-0 mt-2 bg-background border border-border rounded-xl shadow-lg z-50 overflow-y-auto max-h-[min(55vh,420px)]" id="menu-search-results" role="listbox" aria-label="Menu search destinations">
        {filteredItems.length===0?<p className="p-4 text-sm text-muted-foreground" role="status">No matching menu destinations.</p>:filteredItems.map((item,index)=>(
          <button key={item.id} id={`menu-search-${item.id}`} type="button" role="option" aria-selected={item.id===selected?.id}
            onPointerDown={event=>event.preventDefault()} onMouseEnter={()=>setActive(index)} onClick={()=>handleSelect(item)}
            className={cn("w-full px-4 py-3 text-left flex items-center gap-3 hover:bg-muted/65 transition-colors",index!==filteredItems.length-1&&"border-b border-border/50",item.id===selected?.id&&"bg-muted/65")}>
            <span className="flex-1 min-w-0"><span className="block font-medium text-sm">{item.label}</span><span className="block text-xs text-muted-foreground">{item.category}{item.description&&` · ${item.description}`}</span></span><ArrowUpRight className="h-4 w-4 text-muted-foreground shrink-0"/>
          </button>
        ))}
      </div>}
    </div>
  );
};
