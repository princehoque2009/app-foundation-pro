import { useState } from "react";
import { useAuth } from "@/contexts/AuthContext";
import { useStories } from "@/hooks/useStories";
import { StoryViewer } from "./StoryViewer";
import { StoryAvatar } from "./StoryAvatar";
import { StoryComposer } from "@/components/stories/StoryComposer";
import { motion } from "framer-motion";
import { useQuery } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";

export const Stories = () => {
  const { user } = useAuth();
  const { storyGroups, isLoading } = useStories();
  const [composerOpen, setComposerOpen] = useState(false);
  const [viewerOpen, setViewerOpen] = useState(false);
  const [viewerGroupIndex, setViewerGroupIndex] = useState(0);

  const { data: currentUserProfile } = useQuery({
    queryKey: ["profile", user?.id],
    queryFn: async () => {
      if (!user?.id) return null;
      const { data, error } = await supabase
        .from("profiles")
        .select("*")
        .eq("id", user.id)
        .single();
      if (error) throw error;
      return data;
    },
    enabled: !!user?.id,
  });

  const currentUserGroup = storyGroups.find(g => g.user.id === user?.id);
  const hasOwnStory = !!currentUserGroup && currentUserGroup.stories.length > 0;

  const handleStoryTap = (groupIndex: number) => {
    setViewerGroupIndex(groupIndex);
    setViewerOpen(true);
  };

  const handleOwnDpTap = () => {
    if (hasOwnStory) {
      const idx = storyGroups.findIndex(g => g.user.id === user?.id);
      if (idx >= 0) handleStoryTap(idx);
    } else {
      setComposerOpen(true);
    }
  };

  const handleAddStory = () => {
    setComposerOpen(true);
  };

  return (
    <>
      <div className="stories-bar relative py-3">
        <div className="flex gap-3.5 overflow-x-auto px-3.5 scrollbar-hide">
          <motion.div
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            transition={{ duration: 0.3 }}
            className="shrink-0"
          >
            <StoryAvatar
              imageUrl={currentUserProfile?.avatar_url || user?.user_metadata?.avatar_url}
              name="Your Story"
              isAddStory
              size="sm"
              hasActiveStory={hasOwnStory}
              hasUnviewedStory={false}
              onClick={handleOwnDpTap}
              onPlusClick={handleAddStory}
            />
          </motion.div>

          {!isLoading && storyGroups
            .filter(g => g.user.id !== user?.id)
            .map((group, index) => {
              const actualIndex = storyGroups.findIndex(g => g.user.id === group.user.id);
              return (
                <motion.div
                  key={group.user.id}
                  initial={{ opacity: 0, scale: 0.9 }}
                  animate={{ opacity: 1, scale: 1 }}
                  transition={{ duration: 0.3, delay: index * 0.04 }}
                  className="shrink-0"
                >
                  <StoryAvatar
                    imageUrl={group.user.avatar_url || undefined}
                    name={group.user.display_name || group.user.username}
                    hasActiveStory
                    size="sm"
                    hasUnviewedStory={group.hasUnviewed}
                    closeFriends={group.stories.some(story => story.visibility === "close_friends")}
                    onClick={() => handleStoryTap(actualIndex)}
                  />
                </motion.div>
              );
            })}

          {isLoading && [...Array(5)].map((_, i) => (
            <div key={i} className="flex flex-col items-center gap-2 flex-shrink-0 animate-pulse">
              <div className="h-14 w-14 rounded-full bg-muted" />
              <div className="h-3 w-12 rounded-full bg-muted" />
            </div>
          ))}
        </div>
      </div>

      <StoryComposer open={composerOpen} onOpenChange={setComposerOpen} />

      {viewerOpen && storyGroups.length > 0 && (
        <StoryViewer
          storyGroups={storyGroups}
          initialGroupIndex={viewerGroupIndex}
          open={viewerOpen}
          onOpenChange={setViewerOpen}
        />
      )}
    </>
  );
};
