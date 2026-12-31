import { countries, findCountry } from "@/lib/countries";
import { Label } from "@/components/ui/label";
import { Select, SelectTrigger, SelectValue, SelectContent, SelectItem } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Button } from "@/components/ui/button";
import { CountryFlag } from "./CountryFlag";
import type { ProfileCountryPreference } from "./useProfileCountryPreference";

const NO_COUNTRY = "__no_country_selected__";
interface Props { preference: ProfileCountryPreference; disabled?: boolean }

export function ProfileCountryEditor({ preference, disabled = false }: Props) {
  const { country, showCountry, status, setCountry, setShowCountry, retry } = preference;
  const record = findCountry(country);
  // Preserve a legacy raw name/code if not edited, but show its matching option.
  const selected = record?.name ?? (country || NO_COUNTRY);
  const selectable = !disabled && (status === "ready" || status === "legacy");
  const unknown = !!country && !record;
  return <div className="space-y-2">
    <Label htmlFor="profile-country-select">Country</Label>
    <Select value={selected} onValueChange={value => setCountry(value === NO_COUNTRY ? "" : value)} disabled={!selectable}>
      <SelectTrigger id="profile-country-select" aria-label="Country">
        <SelectValue placeholder={status === "loading" ? "Loading country…" : "Select country"}>
          {status === "loading" ? "Loading country…" : status === "error" ? "Country unavailable" :
            country ? <span className="inline-flex items-center gap-2"><CountryFlag country={country} />{record?.name ?? country}</span> :
              <span className="text-muted-foreground">Select country</span>}
        </SelectValue>
      </SelectTrigger>
      <SelectContent className="max-h-[min(22rem,60vh)]">
        <SelectItem value={NO_COUNTRY}>No country selected</SelectItem>
        {unknown && <SelectItem value={country}><span className="inline-flex items-center gap-2"><CountryFlag country={country} />{country}</span></SelectItem>}
        {countries.map(c => <SelectItem key={c.code} value={c.name} textValue={c.name}>
          <span className="inline-flex items-center gap-2"><CountryFlag country={c.code} />{c.name}</span>
        </SelectItem>)}
      </SelectContent>
    </Select>
    <div className="flex items-center justify-between gap-3 rounded-2xl border border-border p-3">
      <div className="min-w-0">
        <Label htmlFor="profile-country-visible" className="text-sm font-medium">Show country on profile</Label>
        <p id="profile-country-visible-description" className="mt-1 text-xs text-muted-foreground">
          {status === "ready" ? (showCountry ? "People who can view your profile can see your selected country." : "When saved, your selection stays private and hidden from your profile.") :
            status === "legacy" ? "Country visibility will be available after the server update. Your current country remains visible to people who can view your profile." :
            status === "loading" ? "Checking your saved preference…" : "Country visibility couldn't be loaded. Your saved setting won't be changed."}
        </p>
        {status === "error" && <Button variant="ghost" size="sm" type="button" className="mt-1 h-8 px-0 text-xs" onClick={retry} disabled={disabled}>Try again</Button>}
      </div>
      <Switch id="profile-country-visible" checked={status === "ready" ? showCountry : status === "legacy"} disabled={disabled || status !== "ready"}
        onCheckedChange={setShowCountry} aria-label="Show country on profile" aria-describedby="profile-country-visible-description" />
    </div>
  </div>;
}
