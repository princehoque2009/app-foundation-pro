import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "@/hooks/use-toast";

export const REPORT_CATEGORIES = [
  { value: "spam", label: "Spam" },
  { value: "harassment", label: "Harassment or bullying" },
  { value: "hate_speech", label: "Hate speech" },
  { value: "violence", label: "Violence or threats" },
  { value: "nudity", label: "Nudity or sexual content" },
  { value: "false_info", label: "False information" },
  { value: "other", label: "Other" },
] as const;
export type ReportCategory = typeof REPORT_CATEGORIES[number]["value"];
export interface ReportReceipt {
  id: string;
  report_type: string;
  status: string;
  created_at: string;
  updated_at: string | null;
}

export function useMyReports(enabled = true) {
  const { user } = useAuth();
  return useQuery({
    queryKey: ["my-report-receipts", user?.id],
    enabled: enabled && !!user?.id,
    queryFn: async (): Promise<ReportReceipt[]> => {
      // The RPC enforces authenticated reporter identity and returns only safe
      // receipt fields. There is deliberately no full-row fallback.
      const { data, error } = await (supabase as any).rpc("get_my_report_receipts");
      if (error) throw error;
      return (data || []).map((row: ReportReceipt) => ({
        id: row.id, report_type: row.report_type, status: row.status,
        created_at: row.created_at, updated_at: row.updated_at,
      }));
    },
    refetchOnMount: "always",
    refetchOnWindowFocus: true,
    retry: false,
    staleTime: 20_000,
  });
}

export function useSubmitReport() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ category, description, postId }: { category: ReportCategory; description: string; postId?: string }) => {
      if (!user?.id) throw new Error("Sign in to submit a report.");
      if (!REPORT_CATEGORIES.some(item => item.value === category)) throw new Error("Choose a report category.");
      const details = description.trim();
      if (details.length > 5000) throw new Error("Report details must be 5,000 characters or fewer.");
      const { error } = await supabase.from("reports").insert({
        reporter_id: user.id,
        report_type: category,
        description: details || null,
        ...(postId ? { reported_post_id: postId } : {}),
      });
      if (error) throw error;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["my-report-receipts", user?.id] });
      toast({ title: "Report submitted", description: "You can follow its status in My reports." });
    },
    onError: () => toast({ title: "Couldn't submit report", description: "Please try again. Your report hasn't been confirmed.", variant: "destructive" }),
  });
}
