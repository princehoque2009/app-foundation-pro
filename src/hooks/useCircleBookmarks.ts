import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { toast } from "@/hooks/use-toast";

export function useCircleBookmarks(userId?: string) {
  const queryClient = useQueryClient();
  const key = ["circle-bookmarks",userId] as const;
  const query = useQuery({
    queryKey:key, enabled:!!userId,
    queryFn:async():Promise<string[]>=>{
      const {data,error}=await supabase.from("circle_post_bookmarks" as any).select("post_id").eq("user_id",userId!).order("created_at",{ascending:false});
      if(error)throw error;
      return (data||[]).map((row:any)=>row.post_id);
    },
  });
  const mutation=useMutation({
    mutationFn:async({postId,saved}:{postId:string;saved:boolean})=>{
      if(!userId)throw new Error("Sign in to save a post");
      const table=supabase.from("circle_post_bookmarks" as any);
      const result=saved?await table.delete().eq("user_id",userId).eq("post_id",postId):await table.insert({user_id:userId,post_id:postId});
      if(result.error)throw result.error;
      return {postId,saved};
    },
    onSuccess:({postId,saved})=>{
      queryClient.setQueryData<string[]>(key,old=>saved?(old||[]).filter(id=>id!==postId):[postId,...(old||[]).filter(id=>id!==postId)]);
      queryClient.invalidateQueries({queryKey:key});
      toast({title:saved?"Removed from saved posts":"Post saved"});
    },
    onError:(error)=>toast({title:"Couldn't update saved posts",description:(error as Error).message,variant:"destructive"}),
  });
  return { ids:query.data||[],loading:query.isLoading,available:query.isSuccess,error:query.isError,toggle:mutation.mutate,pending:mutation.isPending };
}
