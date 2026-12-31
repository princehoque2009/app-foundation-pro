import { useState, useRef } from "react";
import { createGroup, groupError } from "@/lib/groupChat";
import { useNavigate } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Label } from "@/components/ui/label";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Checkbox } from "@/components/ui/checkbox";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/contexts/AuthContext";
import { toast } from "@/hooks/use-toast";
import { Users, Upload, Search, UserCircle, Check, X, Loader2 } from "lucide-react";
import { cn } from "@/lib/utils";

interface CreateGroupDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export const CreateGroupDialog = ({ open, onOpenChange }: CreateGroupDialogProps) => {
  const navigate = useNavigate();
  const { user } = useAuth();
  const queryClient = useQueryClient();
  
  const [step, setStep] = useState<"details" | "members">("details");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const requestId = useRef<string | null>(null);
  const [selectedMembers, setSelectedMembers] = useState<string[]>([]);
  const [searchQuery, setSearchQuery] = useState("");

  // Fetch friends
  const { data: friends, isLoading: friendsLoading, isError: friendsError, refetch: refetchFriends } = useQuery({
    queryKey: ["friends", user?.id],
    queryFn: async () => {
      const { data, error } = await supabase
        .from("friendships")
        .select(`
          friend:profiles!friendships_friend_id_fkey (
            id,
            username,
            display_name,
            avatar_url
          )
        `)
        .eq("user_id", user?.id);

      if (error) throw error;
      return data?.map((f) => f.friend) || [];
    },
    enabled: !!user?.id && open,
  });

  const filteredFriends = friends?.filter((f: any) =>
    f?.username?.toLowerCase().includes(searchQuery.toLowerCase()) ||
    f?.display_name?.toLowerCase().includes(searchQuery.toLowerCase())
  );

  const createGroupMutation = useMutation({
    mutationFn: async () => {
      if (!user?.id) throw new Error("Sign in required");
      requestId.current ||= crypto.randomUUID();
      return createGroup(requestId.current, name, description, selectedMembers);
    },
    onSuccess: (group) => {
      queryClient.invalidateQueries({ queryKey: ["user-groups"] });
      toast({ title: "Group created!", description: `${name} is ready to use` });
      resetForm();
      onOpenChange(false);
      navigate(`/groups/${group.id}`);
    },
    onError: (error: Error) => {
      toast({ title: "Error", description: groupError(error), variant: "destructive" });
    },
  });

  const toggleMember = (memberId: string) => {
    setSelectedMembers((prev) =>
      prev.includes(memberId)
        ? prev.filter((id) => id !== memberId)
        : prev.length < 50 ? [...prev, memberId] : prev
    );
  };

  const resetForm = () => {
    setStep("details");
    setName("");
    setDescription("");
    requestId.current = null;
    setSelectedMembers([]);
    setSearchQuery("");
  };

  const canProceed = name.trim().length >= 2 && name.trim().length <= 80 && description.trim().length <= 500;
  const canCreate = canProceed;

  return (
    <Dialog open={open} onOpenChange={(v) => { if (createGroupMutation.isPending) return; if (!v) resetForm(); onOpenChange(v); }}>
      <DialogContent className="max-w-md max-h-[85vh] flex flex-col p-0 gap-0 rounded-2xl overflow-hidden">
        <DialogHeader className="px-4 py-3 border-b border-border shrink-0">
          <DialogTitle className="text-center font-semibold">
            {step === "details" ? "Create Group" : "Add Members"}
          </DialogTitle>
        </DialogHeader>

        {step === "details" ? (
          <div className="p-6 space-y-6">
            {/* Group Name */}
            <div className="space-y-2">
              <Label htmlFor="name">Group Name</Label>
              <Input
                id="name" maxLength={80}
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Enter group name"
                className="bg-muted border-0"
              />
            </div>

            {/* Description */}
            <div className="space-y-2">
              <Label htmlFor="description">Description (optional)</Label>
              <Textarea
                id="description" maxLength={500}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="What's this group about?"
                className="bg-muted border-0 resize-none"
                rows={3}
              />
            </div>

            <div className="flex gap-3 pt-2">
              <Button
                variant="outline"
                className="flex-1"
                onClick={() => onOpenChange(false)}
              >
                Cancel
              </Button>
              <Button
                className="flex-1"
                disabled={!canProceed}
                onClick={() => setStep("members")}
              >
                Next
              </Button>
            </div>
          </div>
        ) : (
          <>
            {/* Search */}
            <div className="p-4 border-b border-border">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted-foreground" />
                <Input
                  placeholder="Search friends..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="pl-9 bg-muted border-0 rounded-full"
                />
              </div>
              {selectedMembers.length > 0 && (
                <p className="text-sm text-muted-foreground mt-2">
                  {selectedMembers.length} member{selectedMembers.length !== 1 ? "s" : ""} selected
                </p>
              )}
            </div>

            {/* Friends List */}
            <ScrollArea className="flex-1 p-4">
              <div className="space-y-2">
                {friendsLoading ? <p className="text-center text-sm text-muted-foreground">Loading friends…</p> : friendsError ? <div role="alert" className="text-center space-y-2"><p>Could not load friends.</p><Button variant="outline" onClick={() => refetchFriends()}>Retry</Button></div> : filteredFriends && filteredFriends.length > 0 ? (
                  filteredFriends.map((friend: any) => {
                    const isSelected = selectedMembers.includes(friend?.id);
                    return (
                      <button
                        key={friend?.id} aria-pressed={isSelected}
                        onClick={() => friend?.id && toggleMember(friend.id)}
                        className={cn(
                          "w-full p-3 rounded-xl flex items-center gap-3 transition-all",
                          isSelected ? "bg-primary/10" : "hover:bg-muted"
                        )}
                      >
                        <Avatar className="h-11 w-11">
                          <AvatarImage src={friend?.avatar_url || ""} />
                          <AvatarFallback className="bg-muted text-muted-foreground">
                            {friend?.display_name?.[0] || friend?.username?.[0] || (
                              <UserCircle className="h-5 w-5" />
                            )}
                          </AvatarFallback>
                        </Avatar>
                        <div className="flex-1 text-left">
                          <h4 className="font-medium text-sm">
                            {friend?.display_name || friend?.username}
                          </h4>
                          <p className="text-xs text-muted-foreground">
                            @{friend?.username}
                          </p>
                        </div>
                        <div
                          className={cn(
                            "h-6 w-6 rounded-full border-2 flex items-center justify-center transition-colors",
                            isSelected
                              ? "bg-primary border-primary text-primary-foreground"
                              : "border-muted-foreground/30"
                          )}
                        >
                          {isSelected && <Check className="h-4 w-4" />}
                        </div>
                      </button>
                    );
                  })
                ) : (
                  <div className="text-center py-8 text-muted-foreground">
                    {searchQuery ? "No friends found" : "Add friends to invite them"}
                  </div>
                )}
              </div>
            </ScrollArea>

            {/* Actions */}
            <div className="p-4 border-t border-border flex gap-3">
              <Button
                variant="outline"
                className="flex-1"
                disabled={createGroupMutation.isPending}
                onClick={() => setStep("details")}
              >
                Back
              </Button>
              <Button
                className="flex-1"
                disabled={!canCreate || createGroupMutation.isPending || friendsLoading || friendsError}
                onClick={() => createGroupMutation.mutate()}
              >
                {createGroupMutation.isPending ? (
                  <>
                    <Loader2 className="h-4 w-4 mr-2 animate-spin" />
                    Creating...
                  </>
                ) : (
                  "Create Group"
                )}
              </Button>
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
};
