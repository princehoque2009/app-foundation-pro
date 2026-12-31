-- Notification types were restricted to six initial values, breaking later
-- story reactions, replies, mentions and staff announcements at INSERT time.
ALTER TABLE public.notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
ALTER TABLE public.notifications ADD CONSTRAINT notifications_type_check
  CHECK (char_length(btrim(type)) BETWEEN 1 AND 80);

CREATE INDEX IF NOT EXISTS idx_notifications_unread_user
  ON public.notifications (user_id) WHERE is_read = false;

-- Trusted triggers and service-role callers may generate notifications.
-- Direct authenticated RPC calls are retained for staff tools, but the actor
-- must be the signed-in staff member (or omitted for a system-style notice).
CREATE OR REPLACE FUNCTION public.create_notification(
  p_user_id uuid, p_from_user_id uuid, p_type text, p_title text,
  p_message text, p_action_url text DEFAULT NULL
) RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_id uuid;
  v_actor uuid := auth.uid();
  v_is_trigger boolean := pg_trigger_depth() > 0;
  v_is_service boolean := COALESCE(auth.role() = 'service_role', false)
    OR COALESCE(current_setting('role', true) = 'service_role', false);
BEGIN
  IF NOT v_is_trigger AND NOT v_is_service THEN
    IF v_actor IS NULL
      OR COALESCE((auth.jwt()->>'is_anonymous')::boolean, false)
      OR (p_from_user_id IS NOT NULL AND p_from_user_id <> v_actor)
      OR NOT (
        public.has_role(v_actor, 'admin'::public.app_role)
        OR public.has_role(v_actor, 'moderator'::public.app_role)
        OR public.has_role(v_actor, 'advisor'::public.app_role)
        OR public.has_role(v_actor, 'support'::public.app_role)
        OR public.has_role(v_actor, 'COO'::public.app_role)
      )
    THEN RAISE EXCEPTION 'Not authorized to create notifications' USING ERRCODE = '42501';
    END IF;
  END IF;

  IF p_user_id IS NULL THEN RETURN NULL; END IF;
  -- Suppress social self-alerts and FK errors during cascaded account deletion;
  -- service-role security notifications must still reach the account itself.
  IF v_is_trigger AND (p_user_id = p_from_user_id OR NOT EXISTS (
    SELECT 1 FROM auth.users WHERE id = p_user_id
  )) THEN RETURN NULL; END IF;
  IF p_from_user_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM public.profiles WHERE id = p_from_user_id
  ) THEN p_from_user_id := NULL; END IF;
  INSERT INTO public.notifications (user_id, from_user_id, type, title, message, action_url)
  VALUES (p_user_id, p_from_user_id, p_type, p_title, p_message, p_action_url)
  RETURNING id INTO v_id;
  RETURN v_id;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.create_notification(uuid, uuid, text, text, text, text)
  FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_notification(uuid, uuid, text, text, text, text)
  TO authenticated, service_role;

-- Recipients should only be able to modify their own read flag.
REVOKE UPDATE ON public.notifications FROM PUBLIC, anon, authenticated;
GRANT UPDATE (is_read) ON public.notifications TO authenticated;

-- Instant follows use an accepted request INSERT, rather than an UPDATE.
CREATE OR REPLACE FUNCTION public.notify_new_friend_request()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
BEGIN
  IF NEW.status = 'accepted' THEN
    PERFORM public.create_notification(NEW.to_user_id, NEW.from_user_id,
      'follow', 'New follower', 'started following you', '/profile/' || NEW.from_user_id::text);
  ELSIF NEW.status = 'pending' THEN
    PERFORM public.create_notification(NEW.to_user_id, NEW.from_user_id,
      'friend_request', 'New follow request', 'requested to follow you', '/friends');
  END IF;
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION public.notify_friend_request_accept()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
BEGIN
  IF NEW.status = 'accepted' AND OLD.status = 'pending' THEN
    PERFORM public.create_notification(NEW.from_user_id, NEW.to_user_id,
      'friend_accept', 'Follow request accepted', 'accepted your follow request',
      '/profile/' || NEW.to_user_id::text);
  END IF;
  RETURN NEW;
END;
$$;

-- All message send paths (including encrypted chat, media and forwarded
-- messages) use this table. Never copy message content into notifications.
CREATE OR REPLACE FUNCTION public.notify_new_message()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE recipient uuid;
BEGIN
  IF NEW.message_type = 'call_log' OR COALESCE(NEW.is_deleted, false) THEN RETURN NEW; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM public.conversation_participants
    WHERE conversation_id = NEW.conversation_id AND user_id = NEW.sender_id
  ) THEN RETURN NEW; END IF;
  FOR recipient IN SELECT DISTINCT user_id FROM public.conversation_participants
    WHERE conversation_id = NEW.conversation_id AND user_id <> NEW.sender_id
  LOOP
    PERFORM public.create_notification(recipient, NEW.sender_id, 'message',
      'New message', 'sent you a message', '/messages?conversation=' || NEW.conversation_id::text);
  END LOOP;
  RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS on_message_notify ON public.messages;
CREATE TRIGGER on_message_notify AFTER INSERT ON public.messages
FOR EACH ROW EXECUTE FUNCTION public.notify_new_message();

-- Older clients still create likes in the legacy likes table.
DROP TRIGGER IF EXISTS on_legacy_like_notify ON public.likes;
CREATE TRIGGER on_legacy_like_notify AFTER INSERT ON public.likes
FOR EACH ROW EXECUTE FUNCTION public.notify_post_reaction();

-- Reactions are eligible for push; passive story views remain in-app only.
CREATE OR REPLACE FUNCTION public.notify_story_reaction()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE owner_id uuid;
BEGIN
  SELECT user_id INTO owner_id FROM public.stories WHERE id = NEW.story_id;
  PERFORM public.create_notification(owner_id, NEW.user_id, 'story_reaction',
    'Story reaction', 'reacted to your story', '/notifications');
  RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION public.notify_story_view()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE owner_id uuid;
BEGIN
  SELECT user_id INTO owner_id FROM public.stories WHERE id = NEW.story_id;
  PERFORM public.create_notification(owner_id, NEW.viewer_id, 'story_view',
    'Story viewed', 'viewed your story', NULL);
  RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS on_story_view_notify ON public.story_views;
CREATE TRIGGER on_story_view_notify AFTER INSERT ON public.story_views
FOR EACH ROW EXECUTE FUNCTION public.notify_story_view();

-- Circle notices are produced by actual membership mutations, not arbitrary
-- client RPCs. The group owner may change/remove members; members may leave.
CREATE OR REPLACE FUNCTION public.notify_circle_membership_change()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
  v_actor uuid := auth.uid();
  v_circle public.community_groups%ROWTYPE;
BEGIN
  IF v_actor IS NULL THEN RETURN NULL; END IF;
  SELECT * INTO v_circle FROM public.community_groups WHERE id = OLD.group_id;
  -- No notice during a circle's cascading deletion.
  IF NOT FOUND THEN RETURN NULL; END IF;

  IF TG_OP = 'UPDATE' THEN
    IF v_actor = v_circle.created_by
      AND OLD.user_id = NEW.user_id AND OLD.group_id = NEW.group_id
      AND OLD.role IS DISTINCT FROM NEW.role
      AND NEW.role IN ('member', 'moderator', 'admin')
    THEN
      PERFORM public.create_notification(NEW.user_id, v_actor, 'circle_role',
        'Role updated', 'Your role in "' || v_circle.name || '" was changed to ' || NEW.role, '/circles');
    END IF;
  ELSIF TG_OP = 'DELETE' THEN
    IF v_actor = OLD.user_id THEN
      PERFORM public.create_notification(v_circle.created_by, v_actor, 'circle_leave',
        'Member left', 'A member left your circle "' || v_circle.name || '"', '/circles');
    ELSIF v_actor = v_circle.created_by THEN
      PERFORM public.create_notification(OLD.user_id, v_actor, 'circle_remove',
        'Removed from circle', 'You were removed from "' || v_circle.name || '"', '/circles');
    END IF;
  END IF;
  RETURN NULL;
END;
$$;
DROP TRIGGER IF EXISTS on_circle_membership_notify ON public.community_group_members;
CREATE TRIGGER on_circle_membership_notify AFTER UPDATE OF role OR DELETE ON public.community_group_members
FOR EACH ROW EXECUTE FUNCTION public.notify_circle_membership_change();

-- One push attempt per authoritative inbox notification. This server-only
-- table prevents replaying the same notification with repeated RPC calls.
CREATE TABLE IF NOT EXISTS public.notification_push_claims (
  notification_id uuid PRIMARY KEY REFERENCES public.notifications(id) ON DELETE CASCADE,
  claimed_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.notification_push_claims ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.notification_push_claims FROM PUBLIC, anon, authenticated;
GRANT SELECT, INSERT, DELETE ON public.notification_push_claims TO service_role;
