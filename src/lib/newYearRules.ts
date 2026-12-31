/** 2027 celebrations use Bangladesh local time (UTC+06:00), independent of a
 * visitor's time zone. The ten celebration days are January 1–10 inclusive. */
export const NEW_YEAR_EVE_START = Date.parse("2026-12-31T00:00:00+06:00");
export const NEW_YEAR_MIDNIGHT = Date.parse("2027-01-01T00:00:00+06:00");
export const NEW_YEAR_END = Date.parse("2027-01-11T00:00:00+06:00");
export const NEW_YEAR_DISMISS_KEY = "prangon.newyear.2027.dismissed";
export type NewYearPhase = "inactive" | "eve" | "celebration";

export function getNewYearPhase(now: number): NewYearPhase {
  if (!Number.isFinite(now) || now < NEW_YEAR_EVE_START || now >= NEW_YEAR_END) return "inactive";
  return now < NEW_YEAR_MIDNIGHT ? "eve" : "celebration";
}

export function nextNewYearBoundary(now: number): number | null {
  if (!Number.isFinite(now)) return null;
  return [NEW_YEAR_EVE_START, NEW_YEAR_MIDNIGHT, NEW_YEAR_END].find(boundary => boundary > now) ?? null;
}

export function getNewYearCountdown(now: number) {
  const seconds = Number.isFinite(now) ? Math.max(0, Math.ceil((NEW_YEAR_MIDNIGHT - now) / 1000)) : 0;
  return { hours: Math.floor(seconds / 3600), minutes: Math.floor(seconds / 60) % 60, seconds: seconds % 60 };
}

export function formatNewYearCountdown(now: number): string {
  const { hours, minutes, seconds } = getNewYearCountdown(now);
  return [hours, minutes, seconds].map(value => String(value).padStart(2, "0")).join(":");
}
