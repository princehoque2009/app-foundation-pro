import { useEffect, useRef, useState } from "react";
import { supabase } from "@/integrations/supabase/client";

type Status = "loading" | "ready" | "legacy" | "error" | "inactive";
interface Preference { country: string; showCountry: boolean }
interface State extends Preference { owner: string | null; initial: Preference; status: Status }
const blank: Preference = { country: "", showCountry: true };
const empty: State = { ...blank, owner: null, initial: blank, status: "inactive" };
const rpcMissing = (error: { code?: string } | null) => error?.code === "PGRST202" || error?.code === "42883";

function parsePreference(value: unknown): Preference | null {
  if (!Array.isArray(value) || value.length !== 1) return null;
  const row = value[0];
  if (!row || typeof row !== "object" || typeof row.show_country !== "boolean" ||
    (row.country !== null && typeof row.country !== "string")) return null;
  return { country: row.country ?? "", showCountry: row.show_country };
}

/** Private country values live only in this open owner editor. They are never
 * copied into shared profile/query caches or ordinary profile update payloads. */
export function useProfileCountryPreference(open: boolean, userId?: string, profileId?: string, publicCountry?: string | null) {
  const owner = open && userId && userId === profileId ? userId : null;
  const [state, setState] = useState<State>(empty);
  const [attempt, setAttempt] = useState(0);
  const publicCountryRef = useRef(publicCountry);
  publicCountryRef.current = publicCountry;
  // Hide prior account's state immediately on owner change, before the effect.
  const visible = owner && state.owner === owner ? state : { ...empty, status: owner ? "loading" as const : "inactive" as const };
  const dirty = visible.country !== visible.initial.country || visible.showCountry !== visible.initial.showCountry;

  useEffect(() => {
    if (!owner) { setState(empty); return; }
    let cancelled = false;
    setState({ ...empty, owner, status: "loading" });
    async function load() {
      try {
        const { data: { session } } = await supabase.auth.getSession();
        if (cancelled || session?.user.id !== owner) { if (!cancelled) setState({ ...empty, owner, status: "error" }); return; }
        const { data, error } = await (supabase.rpc as any)("get_my_profile_country", { p_expected_user: owner });
        if (cancelled) return;
        if (error) {
          // Only an absent RPC is pre-migration compatibility. A denial,
          // outage or malformed response must never fall back to public writes.
          if (rpcMissing(error)) {
            const initial = { country: publicCountryRef.current ?? "", showCountry: true };
            setState({ ...initial, owner, initial, status: "legacy" });
          } else setState({ ...empty, owner, status: "error" });
          return;
        }
        const parsed = parsePreference(data);
        if (!parsed) { setState({ ...empty, owner, status: "error" }); return; }
        const { data: { session: latest } } = await supabase.auth.getSession();
        if (!cancelled && latest?.user.id === owner) setState({ ...parsed, owner, initial: parsed, status: "ready" });
      } catch {
        if (!cancelled) setState({ ...empty, owner, status: "error" });
      }
    }
    void load();
    return () => { cancelled = true; };
  }, [owner, attempt]);

  function setCountry(country: string) {
    setState(s => s.owner === owner && (s.status === "ready" || s.status === "legacy") ? { ...s, country } : s);
  }
  function setShowCountry(showCountry: boolean) {
    setState(s => s.owner === owner && s.status === "ready" ? { ...s, showCountry } : s);
  }

  /** Apply secure country only after the ordinary profile update succeeds.
   * If it fails, surface the error rather than silently suggesting it is saved. */
  async function saveSecure() {
    if (visible.status !== "ready" || !dirty || !owner) return;
    const expected = { country: visible.country.trim() ? visible.country : "", showCountry: visible.showCountry };
    const { data: { session } } = await supabase.auth.getSession();
    if (session?.user.id !== owner) throw new Error("The account changed. Reopen Edit Profile and try again.");
    const { data, error } = await (supabase.rpc as any)("set_my_profile_country", {
      p_expected_user: owner, p_country: expected.country || null, p_show_country: expected.showCountry,
    });
    if (error) throw error;
    const saved = parsePreference(data);
    if (!saved || saved.showCountry !== expected.showCountry || saved.country !== expected.country)
      throw new Error("The saved country preference could not be confirmed.");
    setState(s => s.owner === owner ? { ...s, ...saved, initial: saved } : s);
    return saved;
  }
  return {
    ...visible, dirty,
    setCountry, setShowCountry, saveSecure,
    retry: () => setAttempt(v => v + 1),
  };
}

export type ProfileCountryPreference = ReturnType<typeof useProfileCountryPreference>;
