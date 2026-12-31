import { useState } from "react";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { REPORT_CATEGORIES, useSubmitReport, type ReportCategory } from "@/hooks/useReportReceipts";
import { Flag, Loader2 } from "lucide-react";
import "./UserFeatures.css";

export function ReportPostDialog({ postId, open, onOpenChange }: { postId: string; open: boolean; onOpenChange: (open: boolean) => void }) {
  const [category, setCategory] = useState<ReportCategory | "">("");
  const [description, setDescription] = useState("");
  const report = useSubmitReport();
  const close = (open: boolean) => { if (!report.isPending) onOpenChange(open); };
  return (
    <Dialog open={open} onOpenChange={close}>
      <DialogContent className="max-w-md max-h-[86dvh] overflow-y-auto">
        <DialogHeader><DialogTitle className="flex items-center gap-2"><Flag size={19} /> Report post</DialogTitle><DialogDescription>Choose why you're reporting this post. Your report will be reviewed by the moderation team.</DialogDescription></DialogHeader>
        <form className="space-y-4" onSubmit={event => {
          event.preventDefault();
          if (!category || report.isPending) return;
          report.mutate({ category, description, postId }, { onSuccess: () => { setCategory(""); setDescription(""); onOpenChange(false); } });
        }}>
          <div className="space-y-2">
            <label className="text-sm font-semibold" htmlFor="post-report-category">Category</label>
            <select id="post-report-category" className="prangon-feature-select w-full" value={category} onChange={event => setCategory(event.target.value as ReportCategory)} disabled={report.isPending}>
              <option value="">Select a reason</option>{REPORT_CATEGORIES.map(item => <option value={item.value} key={item.value}>{item.label}</option>)}
            </select>
          </div>
          <div className="space-y-2"><label className="text-sm font-semibold" htmlFor="post-report-description">Additional details (optional)</label><Textarea id="post-report-description" value={description} onChange={e=>setDescription(e.target.value)} maxLength={5000} rows={3} disabled={report.isPending} placeholder="Tell us what happened." /></div>
          <Button type="submit" variant="destructive" className="w-full min-h-11" disabled={!category || report.isPending}>{report.isPending ? <><Loader2 size={16} className="animate-spin" /> Submitting…</> : "Submit report"}</Button>
        </form>
      </DialogContent>
    </Dialog>
  );
}
