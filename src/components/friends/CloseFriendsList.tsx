import { useMemo, useState } from "react";
import { Search, Star, UserRound, Check, Plus, Loader2 } from "lucide-react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useCloseFriends, type CloseFriendProfile } from "@/hooks/useCloseFriends";

export function CloseFriendsList() {
  const [search, setSearch] = useState("");
  const { list, following, update } = useCloseFriends();
  const ids = new Set(list.data?.map(row => row.id) || []);
  const profiles = useMemo(() => {
    const byId = new Map<string, CloseFriendProfile>();
    for (const row of list.data || []) if (row.profile) byId.set(row.id, row.profile);
    for (const profile of following.data || []) byId.set(profile.id, profile);
    return [...byId.values()].sort((a, b) => (a.display_name || a.username).localeCompare(b.display_name || b.username));
  }, [list.data, following.data]);
  const eligible = new Set(following.data?.map(row => row.id) || []);
  const filtered = profiles.filter(profile => (profile.username + " " + (profile.display_name || "")).toLowerCase().includes(search.trim().toLowerCase()));
  const isLoading = list.isLoading || following.isLoading;
  const isError = list.isError || following.isError;
  return (
    <section className="space-y-4">
      <div className="flex items-start gap-3 rounded-2xl border bg-card p-4" data-glass="solid">
        <span className="grid h-11 w-11 place-items-center rounded-full bg-emerald-500 text-white shrink-0"><Star size={22} fill="currentColor" /></span>
        <div><h2 className="font-semibold">Close Friends</h2><p className="text-sm text-muted-foreground mt-1">Your list is private. People are not notified when you add or remove them. Only people you follow and select can access your Close Friends posts, reels, stories and notes. Changes to your list apply to existing restricted content too.</p><p className="text-xs text-muted-foreground mt-2">{ids.size} selected</p></div>
      </div>
      <div className="relative"><Search className="absolute left-3 top-3 h-4 w-4 text-muted-foreground" /><Input aria-label="Search people you follow" placeholder="Search people you follow" value={search} onChange={e => setSearch(e.target.value)} className="pl-9 rounded-xl" /></div>
      {isLoading ? <div className="py-12 flex justify-center"><Loader2 className="animate-spin text-primary" /></div> : isError ? <div className="text-center py-8"><p className="text-sm text-muted-foreground">Couldn't load Close Friends.</p><Button variant="outline" className="mt-3" onClick={() => {list.refetch();following.refetch();}}>Try again</Button></div> :
        filtered.length === 0 ? <p className="text-center text-sm text-muted-foreground py-8">{search ? "No matching people." : "Follow people to start building your list."}</p> :
        <div className="divide-y divide-border/60 rounded-2xl border bg-card overflow-hidden" data-glass="solid">
          {[...filtered].sort((a,b) => Number(ids.has(b.id))-Number(ids.has(a.id))).map(profile => {
            const selected = ids.has(profile.id);
            const name = profile.display_name || profile.username;
            return <div key={profile.id} className="flex min-w-0 items-center gap-3 p-3">
              <Avatar className="h-10 w-10 shrink-0"><AvatarImage src={profile.avatar_url || undefined} alt="" /><AvatarFallback><UserRound size={20} /></AvatarFallback></Avatar>
              <div className="min-w-0 flex-1"><p className="truncate font-semibold text-sm">{name}</p><p className="truncate text-xs text-muted-foreground">@{profile.username}{selected && !eligible.has(profile.id) ? " · No longer following" : ""}</p></div>
              <Button size="sm" variant={selected ? "outline" : "ghost"} disabled={update.isPending || (!selected && !eligible.has(profile.id))} aria-label={selected ? `Remove ${name} from Close Friends` : `Add ${name} to Close Friends`} aria-pressed={selected} onClick={() => update.mutate({id: profile.id, include: !selected})} className={selected ? "text-emerald-600 dark:text-emerald-400 shrink-0 min-w-[80px]" : "shrink-0 min-w-[80px]"}>{selected ? <><Check size={16} /> Added</> : <><Plus size={16} /> Add</>}</Button>
            </div>;
          })}
        </div>}
    </section>
  );
}
