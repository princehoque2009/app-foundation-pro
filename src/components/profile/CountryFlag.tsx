import { useState } from "react";
import { Globe2 } from "lucide-react";
import { getCountryFlagPath } from "@/lib/countries";
import { cn } from "@/lib/utils";

interface CountryFlagProps { country?: string | null; className?: string }

/** Country names are adjacent text; the SVG is decorative and never relies on
 * Windows/Android flag emoji support. Unknown countries get a neutral icon. */
export function CountryFlag({ country, className }: CountryFlagProps) {
  const path = getCountryFlagPath(country);
  const [failedPath, setFailedPath] = useState<string | null>(null);
  if (!path || path === failedPath) {
    return <Globe2 aria-hidden="true" className={cn("h-[15px] w-[20px] shrink-0 text-muted-foreground", className)} />;
  }
  return <img src={path} alt="" aria-hidden="true" width={20} height={15}
    className={cn("h-[15px] w-[20px] shrink-0 rounded-[2px] object-contain", className)}
    onError={() => setFailedPath(path)} draggable={false} />;
}
