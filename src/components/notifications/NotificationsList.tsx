import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useNotifications } from "@/hooks/useNotifications";
import { useViewedNotifications } from "@/hooks/useViewedNotifications";
import { useRef,useState } from "react";
import {
  Heart, MessageCircle, UserPlus, Eye, Bell, UserCircle, AtSign, Settings, Send,
  Star, Users, Megaphone, ThumbsUp, Reply, PhoneIncoming,
} from "lucide-react";
import { formatDistanceToNow, isToday, isThisWeek } from "date-fns";
import { useNavigate } from "react-router-dom";
import { cn } from "@/lib/utils";

const getIcon = (type: string) => {
  switch (type) {
    case "like":
      return <Heart className="h-4 w-4 text-pink-500" />;
    case "comment":
      return <MessageCircle className="h-4 w-4 text-blue-500" />;
    case "comment_reply":
      return <Reply className="h-4 w-4 text-blue-400" />;
    case "friend_request":
    case "follow_request":
      return <UserPlus className="h-4 w-4 text-emerald-500" />;
    case "friend_accept":
    case "follow_accept":
    case "follow":
      return <UserPlus className="h-4 w-4 text-emerald-500" />;
    case "story_view":
    case "story_reaction":
      return <Eye className="h-4 w-4 text-purple-500" />;
    case "mention":
      return <AtSign className="h-4 w-4 text-amber-500" />;
    case "incoming_call":
      return <PhoneIncoming className="h-4 w-4 text-emerald-500" />;
    case "message":
    case "support_response":
      return <Send className="h-4 w-4 text-primary" />;
    case "circle_join":
    case "circle_post":
      return <Users className="h-4 w-4 text-indigo-500" />;
    case "advisor_suggestion":
    case "advisor_guidance":
    case "advisor_feedback":
      return <Star className="h-4 w-4 text-amber-500" />;
    case "system_warning":
      return <Settings className="h-4 w-4 text-amber-500" />;
    case "reaction":
      return <ThumbsUp className="h-4 w-4 text-pink-500" />;
    default:
      return <Bell className="h-4 w-4 text-muted-foreground" />;
  }
};

const getCategory = (type: string): "social" | "messages" | "system" => {
  switch (type) {
    case "like":
    case "comment":
    case "comment_reply":
    case "friend_request":
    case "follow_request":
    case "friend_accept":
    case "follow_accept":
    case "follow":
    case "story_view":
    case "story_reaction":
    case "mention":
    case "reaction":
    case "circle_join":
    case "circle_post":
      return "social";
    case "incoming_call":
    case "message":
    case "support_response":
      return "messages";
    default:
      return "system";
  }
};

type TimeGroup = "today" | "this_week" | "earlier";

const getTimeGroup = (dateStr: string): TimeGroup => {
  const date = new Date(dateStr);
  if (isToday(date)) return "today";
  if (isThisWeek(date)) return "this_week";
  return "earlier";
};

const TIME_GROUP_LABELS: Record<TimeGroup, string> = {
  today: "Today",
  this_week: "This Week",
  earlier: "Earlier",
};

type Notification = ReturnType<typeof useNotifications>["notifications"][number];

// Stable component identity prevents rows from remounting on query refresh.
const NotificationItem = ({ notification, onSelect }: { notification: Notification; onSelect: (notification: Notification) => void }) => (
    <div data-notification-id={notification.id} data-unread={!notification.is_read}>
      <button
        className={cn(
          "w-full flex items-start gap-3 p-3 rounded-2xl transition-colors text-left hover:bg-muted/50",
          !notification.is_read && "bg-primary/[0.07]"
        )}
        onClick={() => onSelect(notification)}
      >
        <div className="relative shrink-0">
          <Avatar className="h-12 w-12 ring-1 ring-border">
            <AvatarImage src={notification.from_user?.avatar_url} />
            <AvatarFallback className="bg-muted">
              <UserCircle className="h-6 w-6 text-muted-foreground" />
            </AvatarFallback>
          </Avatar>
          <div className="absolute -bottom-1 -right-1 h-6 w-6 rounded-full lg-surface flex items-center justify-center">
            {getIcon(notification.type)}
          </div>
        </div>
        <div className="flex-1 min-w-0 pt-0.5">
          <p className="text-[14px] leading-snug">
            <span className="font-semibold">
              {getCategory(notification.type) === "system" ? notification.title : notification.from_user?.display_name || notification.from_user?.username || notification.title}
            </span>{" "}
            <span className="font-normal text-muted-foreground">{notification.from_user && ["comment_reply", "mention"].includes(notification.type) ? (notification.message ?? "").replace(/^Someone /, "") : notification.message}</span>
          </p>
          <p className="text-[11.5px] text-muted-foreground/80 mt-1">
            {notification.created_at && !Number.isNaN(Date.parse(notification.created_at)) ? formatDistanceToNow(new Date(notification.created_at), { addSuffix: true }) : ""}
          </p>
        </div>
        <span aria-label={notification.is_read ? "Read" : "Unread"} className={cn("w-2 h-2 rounded-full shrink-0 mt-3.5", !notification.is_read && "bg-primary")} />
      </button>
    </div>
  );


const GroupedNotifications = ({ items, onSelect }: { items: Notification[]; onSelect: (notification: Notification) => void }) => {
    const groups: Record<TimeGroup, Notification[]> = { today: [], this_week: [], earlier: [] };
    items.forEach((n) => {
      groups[getTimeGroup(n.created_at)].push(n);
    });

    return (
      <div className="space-y-1">
        {(["today", "this_week", "earlier"] as TimeGroup[]).map(
          (group) =>
            groups[group].length > 0 && (
              <div key={group}>
                <p className="text-xs font-semibold text-muted-foreground uppercase tracking-wider px-3.5 py-2 mt-2">
                  {TIME_GROUP_LABELS[group]}
                </p>
                {groups[group].map((notification) => (
                  <NotificationItem key={notification.id} notification={notification} onSelect={onSelect} />
                ))}
              </div>
            )
        )}
      </div>
    );
  };

const EmptyState = ({ message }: { message: string }) => (
    <div className="text-center py-16">
      <div className="w-16 h-16 rounded-full bg-muted/60 flex items-center justify-center mx-auto mb-4">
        <Bell className="h-7 w-7 text-muted-foreground/50" />
      </div>
      <p className="text-muted-foreground text-sm">{message}</p>
    </div>
  );


export const NotificationsList = () => {
  const { notifications, isLoading, isError, refetch, unreadCount,userId,markViewed } = useNotifications();
  const [tab,setTab]=useState("all");const list=useRef<HTMLDivElement>(null);
  const viewed=useViewedNotifications(list,userId,notifications.filter(n=>!n.is_read).map(n=>n.id),tab,(owner,ids)=>markViewed.mutateAsync({owner,ids}));
  const navigate = useNavigate();

  const handleNotificationClick = (notification: Notification) => {
    viewed(notification.id);
    if (typeof notification.action_url === "string" && /^\/(?![\/\\])/.test(notification.action_url)) {
      navigate(notification.action_url);
    }
  };

  const socialNotifications = notifications.filter((n) => getCategory(n.type) === "social");
  const messageNotifications = notifications.filter((n) => getCategory(n.type) === "messages");
  const systemNotifications = notifications.filter((n) => getCategory(n.type) === "system");

  if (isLoading) {
    return (
      <div className="space-y-3">
        {[1, 2, 3, 4].map((i) => (
          <div key={i} className="flex items-center gap-3 p-4 animate-pulse">
            <div className="w-12 h-12 bg-muted rounded-full shrink-0" />
            <div className="flex-1 space-y-2">
              <div className="h-4 bg-muted rounded w-3/4" />
              <div className="h-3 bg-muted rounded w-1/2" />
            </div>
          </div>
        ))}
      </div>
    );
  }

  if (isError && notifications.length === 0) return (
    <div className="text-center py-12 space-y-3">
      <p role="alert">Couldn’t load notifications.</p>
      <Button variant="outline" onClick={() => refetch()}>Try again</Button>
    </div>
  );


  return (
    <div ref={list} className="space-y-3">
      {/* Only viewed notifications are marked read. */}
      <div className="flex min-h-11 items-center justify-between gap-2 px-1">
          <Badge variant={unreadCount > 0 ? "default" : "secondary"} className="px-2.5 py-0.5 rounded-full text-xs">
            {unreadCount > 0 ? `${unreadCount} unread` : "All caught up"}
          </Badge>

      </div>

      {notifications.length === 0 ? (
        <div className="text-center py-16">
          <div className="w-20 h-20 rounded-full bg-muted/60 flex items-center justify-center mx-auto mb-4">
            <Bell className="h-9 w-9 text-muted-foreground/40" />
          </div>
          <h3 className="font-semibold mb-1 text-foreground">No notifications yet</h3>
          <p className="text-sm text-muted-foreground max-w-xs mx-auto">
            When someone interacts with your posts or sends you a request, you'll see it here
          </p>
        </div>
      ) : (
        <Tabs value={tab} onValueChange={setTab} className="w-full">
          <TabsList className="lg-bar w-full grid grid-cols-4 h-11 rounded-2xl p-1 gap-1">
            <TabsTrigger
              value="all"
              className="text-xs rounded-xl data-[state=active]:bg-primary/10 data-[state=active]:text-primary data-[state=active]:shadow-none"
            >
              All
            </TabsTrigger>
            <TabsTrigger
              value="social"
              className="text-xs rounded-xl data-[state=active]:bg-primary/10 data-[state=active]:text-primary data-[state=active]:shadow-none"
            >
              Social
            </TabsTrigger>
            <TabsTrigger
              value="messages"
              className="text-xs rounded-xl data-[state=active]:bg-primary/10 data-[state=active]:text-primary data-[state=active]:shadow-none"
            >
              Chats
            </TabsTrigger>
            <TabsTrigger
              value="system"
              className="text-xs rounded-xl data-[state=active]:bg-primary/10 data-[state=active]:text-primary data-[state=active]:shadow-none"
            >
              System
            </TabsTrigger>
          </TabsList>


          <TabsContent value="all" className="mt-2">
            <div className="min-w-0">
              <GroupedNotifications items={notifications} onSelect={handleNotificationClick} />
            </div>
          </TabsContent>

          <TabsContent value="social" className="mt-2">
            <div className="min-w-0">
              {socialNotifications.length === 0 ? (
                <EmptyState message="No social notifications" />
              ) : (
                <GroupedNotifications items={socialNotifications} onSelect={handleNotificationClick} />
              )}
            </div>
          </TabsContent>

          <TabsContent value="messages" className="mt-2">
            <div className="min-w-0">
              {messageNotifications.length === 0 ? (
                <EmptyState message="No message notifications" />
              ) : (
                <GroupedNotifications items={messageNotifications} onSelect={handleNotificationClick} />
              )}
            </div>
          </TabsContent>

          <TabsContent value="system" className="mt-2">
            <div className="min-w-0">
              {systemNotifications.length === 0 ? (
                <EmptyState message="No system notifications" />
              ) : (
                <GroupedNotifications items={systemNotifications} onSelect={handleNotificationClick} />
              )}
            </div>
          </TabsContent>
        </Tabs>
      )}
    </div>
  );
};
