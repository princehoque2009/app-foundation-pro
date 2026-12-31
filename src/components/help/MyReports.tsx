import { useMemo, useState } from "react";
import { ArrowRight, CircleAlert, Clock, ClipboardList, CheckCircle2, Loader2, RefreshCw, ShieldCheck } from "lucide-react";
import { Button } from "@/components/ui/button";
import { REPORT_CATEGORIES, useMyReports } from "@/hooks/useReportReceipts";
import { cn } from "@/lib/utils";

const KNOWN_CATEGORY: Record<string, string> = {
  ...Object.fromEntries(REPORT_CATEGORIES.map(row => [row.value, row.label])),
  user: "Account", chat_user: "Chat account", message: "Message", post: "Post", comment: "Comment",
};
const STATUS: Record<string, { label: string; style: string; group: "active" | "closed"; icon: typeof Clock }> = {
  pending: { label: "Submitted", style: "pending", group: "active", icon: Clock },
  open: { label: "Open", style: "pending", group: "active", icon: Clock },
  reviewed: { label: "Reviewed", style: "reviewed", group: "active", icon: ShieldCheck },
  in_progress: { label: "In review", style: "reviewed", group: "active", icon: Clock },
  escalated: { label: "Escalated", style: "reviewed", group: "active", icon: CircleAlert },
  resolved: { label: "Resolved", style: "resolved", group: "closed", icon: CheckCircle2 },
  dismissed: { label: "Dismissed", style: "closed", group: "closed", icon: CheckCircle2 },
  closed: { label: "Closed", style: "closed", group: "closed", icon: CheckCircle2 },
};
const defaultStatus = { label: "Status unavailable", style: "closed", group: "active" as const, icon: CircleAlert };
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const formatDate = (date?: string | null) => date && Number.isFinite(Date.parse(date)) ? dateFormat.format(new Date(date)) : "Date unavailable";

export function MyReports({ onNewReport }: { onNewReport: () => void }) {
  const { data: receipts = [], isLoading, isError, isFetching, refetch } = useMyReports();
  const [filter, setFilter] = useState<"all" | "active" | "closed">("all");
  const visible = useMemo(() => receipts.filter(row => filter === "all" || (STATUS[row.status] || defaultStatus).group === filter), [receipts, filter]);

  return (
    <section className="prangon-my-reports">
      <div className="prangon-receipts-heading">
        <div className="min-w-0"><h2>My reports</h2><p>Track reports you've submitted. Details of moderation decisions remain private.</p></div>
        <button type="button" className="prangon-feature-icon" onClick={() => refetch()} disabled={isFetching} aria-label="Refresh report statuses"><RefreshCw size={19} className={cn(isFetching && "animate-spin")} /></button>
      </div>
      <div className="prangon-feature-filters" aria-label="Filter reports">
        {([["all","All"],["active","Open"],["closed","Closed"]] as const).map(([key,label]) =>
          <button type="button" key={key} aria-pressed={filter === key} onClick={() => setFilter(key)}>{label}</button>)}
      </div>
      {isLoading ? <div className="prangon-feature-state" role="status"><Loader2 className="animate-spin" /><p>Loading your reports…</p></div> :
       isError ? <div className="prangon-feature-state"><CircleAlert /><h3>Couldn't load reports</h3><p>Check your connection and try again.</p><Button variant="outline" onClick={() => refetch()}>Try again</Button></div> :
       visible.length === 0 ? <div className="prangon-feature-state"><ClipboardList /><h3>{receipts.length ? "No reports in this category" : "No reports submitted yet"}</h3><p>{receipts.length ? "Choose another filter to see your reports." : "Reports you submit will appear here."}</p>{receipts.length ? <Button variant="outline" onClick={()=>setFilter("all")}>Show all</Button> : <Button onClick={onNewReport}>Submit a report <ArrowRight size={16} /></Button>}</div> :
       <div className="prangon-receipt-list" aria-label="Submitted reports">
         {visible.map(row => {
           const status = STATUS[row.status] || defaultStatus;
           const Icon = status.icon;
           return <article key={row.id} className="prangon-receipt" data-glass="solid">
             <div className="prangon-receipt-top"><div className="min-w-0"><h3>{KNOWN_CATEGORY[row.report_type] || "Other report"}</h3><p className="prangon-receipt-reference">Receipt #{row.id.slice(0,8).toUpperCase()}</p></div><span className={`prangon-report-status prangon-report-${status.style}`}><Icon size={13} />{status.label}</span></div>
             <div className="prangon-receipt-dates"><span>Submitted <time dateTime={row.created_at}>{formatDate(row.created_at)}</time></span>{row.updated_at && row.updated_at !== row.created_at && <span>Updated <time dateTime={row.updated_at}>{formatDate(row.updated_at)}</time></span>}</div>
           </article>;
         })}
       </div>}
      {!isError && receipts.length >= 200 && <p className="text-xs text-muted-foreground">Showing your 200 most recent reports.</p>}
    </section>
  );
}
