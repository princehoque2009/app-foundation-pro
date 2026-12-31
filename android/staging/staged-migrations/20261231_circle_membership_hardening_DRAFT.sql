-- DRAFT ONLY: not applied. Test on isolated staging data with owner/member/invited/
-- outsider sessions and audit legacy public media before production deployment.
BEGIN;
CREATE SCHEMA IF NOT EXISTS private;
REVOKE ALL ON SCHEMA private FROM PUBLIC;
GRANT USAGE ON SCHEMA private TO authenticated;

CREATE OR REPLACE FUNCTION private.circle_owner(p_circle uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path = '' AS $$
 SELECT auth.uid() IS NOT NULL
 AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
 AND EXISTS (SELECT 1 FROM public.community_groups WHERE id=p_circle AND created_by=auth.uid());
$$;
REVOKE ALL ON FUNCTION private.circle_owner(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.circle_owner(uuid) TO authenticated;

CREATE OR REPLACE FUNCTION private.circle_member_insert_allowed(p_circle uuid,p_user uuid,p_role text)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT auth.uid() IS NOT NULL AND auth.uid()=p_user
 AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
 AND EXISTS (SELECT 1 FROM public.community_groups g WHERE g.id=p_circle AND (
   (g.created_by=auth.uid() AND p_role='admin')
   OR (g.created_by<>auth.uid() AND p_role='member' AND (
       g.privacy='public' OR EXISTS (
         SELECT 1 FROM public.circle_invitations i WHERE i.circle_id=g.id
         AND i.invited_user_id=auth.uid() AND i.status='pending' AND i.invited_by=g.created_by
       )
   ))
 ));
$$;
REVOKE ALL ON FUNCTION private.circle_member_insert_allowed(uuid,uuid,text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.circle_member_insert_allowed(uuid,uuid,text) TO authenticated;

CREATE OR REPLACE FUNCTION private.circle_not_owner(p_circle uuid,p_user uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT EXISTS(SELECT 1 FROM public.community_groups g WHERE g.id=p_circle AND g.created_by<>p_user)
 AND (auth.uid()=p_user OR private.circle_owner(p_circle));
$$;
REVOKE ALL ON FUNCTION private.circle_not_owner(uuid,uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private.circle_not_owner(uuid,uuid) TO authenticated;

DROP POLICY IF EXISTS "Users can join groups" ON public.community_group_members;
DROP POLICY IF EXISTS "Group creators can add themselves" ON public.community_group_members;
DROP POLICY IF EXISTS "Group admins can manage members" ON public.community_group_members;
DROP POLICY IF EXISTS "Users can leave groups" ON public.community_group_members;
CREATE POLICY "Members join by public access or pending invitation"
ON public.community_group_members FOR INSERT TO authenticated
WITH CHECK (private.circle_member_insert_allowed(group_id,user_id,role));
CREATE POLICY "Members may leave and owners remove nonowners"
ON public.community_group_members FOR DELETE TO authenticated
USING (private.circle_not_owner(group_id,user_id));
CREATE POLICY "Owners manage nonowner roles"
ON public.community_group_members FOR UPDATE TO authenticated
USING (private.circle_owner(group_id) AND private.circle_not_owner(group_id,user_id))
WITH CHECK (private.circle_owner(group_id) AND private.circle_not_owner(group_id,user_id)
 AND role IN ('member','moderator','admin'));

-- Private circle metadata must be visible to actual members, not only creator.
-- private.can_view_group_member_rows is an existing SECURITY DEFINER helper
-- that checks a public circle OR owner OR an actual membership, without recursive RLS.
-- Pending invitees do NOT become eligible for general group SELECT.
DROP POLICY IF EXISTS "Private groups viewable by members" ON public.community_groups;
CREATE POLICY "Actual private circle members see metadata" ON public.community_groups
FOR SELECT TO authenticated
USING (privacy='private' AND private.can_view_group_member_rows(id));

-- Invitees can see only their own pending invitation's circle title/category/privacy,
-- not full metadata, private posts, member list, logo/banner URLs or other invitations.
CREATE OR REPLACE FUNCTION public.get_my_circle_invitation_summaries()
RETURNS TABLE(invitation_id uuid, circle_id uuid, circle_name text, category text, privacy text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT i.id,g.id,g.name,g.category,g.privacy
 FROM public.circle_invitations i JOIN public.community_groups g ON g.id=i.circle_id
 WHERE i.invited_user_id=auth.uid() AND i.status='pending'
 AND i.invited_by=g.created_by AND auth.uid() IS NOT NULL
 AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false);
$$;
REVOKE ALL ON FUNCTION public.get_my_circle_invitation_summaries() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_circle_invitation_summaries() TO authenticated;

-- Membership identity cannot be moved between users or groups by UPDATE.
CREATE OR REPLACE FUNCTION private.circle_membership_identity_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.id IS DISTINCT FROM OLD.id OR NEW.group_id IS DISTINCT FROM OLD.group_id
 OR NEW.user_id IS DISTINCT FROM OLD.user_id OR NEW.joined_at IS DISTINCT FROM OLD.joined_at
 THEN RAISE EXCEPTION 'Membership identity cannot change' USING ERRCODE='42501'; END IF;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_membership_identity_guard() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS circle_membership_identity_guard ON public.community_group_members;
CREATE TRIGGER circle_membership_identity_guard BEFORE UPDATE ON public.community_group_members
FOR EACH ROW EXECUTE FUNCTION private.circle_membership_identity_guard();

-- Owner membership is part of the circle INSERT transaction. Compatible with existing
-- web/native clients, which already treat duplicate membership as successful.
CREATE OR REPLACE FUNCTION private.ensure_circle_owner_membership()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 INSERT INTO public.community_group_members(group_id,user_id,role)
 VALUES(NEW.id,NEW.created_by,'admin') ON CONFLICT(group_id,user_id) DO NOTHING;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.ensure_circle_owner_membership() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS ensure_circle_owner_membership ON public.community_groups;
CREATE TRIGGER ensure_circle_owner_membership AFTER INSERT ON public.community_groups
FOR EACH ROW EXECUTE FUNCTION private.ensure_circle_owner_membership();
INSERT INTO public.community_group_members(group_id,user_id,role)
SELECT id,created_by,'admin' FROM public.community_groups
ON CONFLICT(group_id,user_id) DO NOTHING;

-- Permit a new invitation after a previous accepted/declined invitation, without
-- losing historical rows or allowing multiple simultaneous pending invitations.
ALTER TABLE public.circle_invitations DROP CONSTRAINT IF EXISTS circle_invitations_circle_id_invited_user_id_status_key;
CREATE UNIQUE INDEX IF NOT EXISTS circle_invitations_one_pending_idx ON public.circle_invitations(circle_id,invited_user_id) WHERE status='pending';

-- Invited users can only respond to their own pending invite; cannot rewrite
-- the invitation identity or manufacture one. Existing accepted/declined retained.
DROP POLICY IF EXISTS "Invited users can respond" ON public.circle_invitations;
CREATE POLICY "Invited users respond to pending invitations" ON public.circle_invitations
FOR UPDATE TO authenticated
USING (invited_user_id=auth.uid() AND status='pending')
WITH CHECK (invited_user_id=auth.uid() AND status IN ('accepted','declined'));
CREATE OR REPLACE FUNCTION private.circle_invite_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.id IS DISTINCT FROM OLD.id OR NEW.circle_id IS DISTINCT FROM OLD.circle_id
 OR NEW.invited_by IS DISTINCT FROM OLD.invited_by OR NEW.invited_user_id IS DISTINCT FROM OLD.invited_user_id
 OR NEW.created_at IS DISTINCT FROM OLD.created_at
 THEN RAISE EXCEPTION 'Invitation identity cannot change' USING ERRCODE='42501'; END IF;
 IF NEW.status='accepted' AND NOT EXISTS (
   SELECT 1 FROM public.community_group_members m WHERE m.group_id=NEW.circle_id AND m.user_id=NEW.invited_user_id
 ) THEN RAISE EXCEPTION 'Membership required before accepting' USING ERRCODE='42501'; END IF;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_invite_guard() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS circle_invite_guard ON public.circle_invitations;
CREATE TRIGGER circle_invite_guard BEFORE UPDATE ON public.circle_invitations
FOR EACH ROW EXECUTE FUNCTION private.circle_invite_guard();

-- Enforce existing owner-only pin design at table level as well as through the RPC.
-- The legacy post-author UPDATE policy otherwise permits direct pin edits.
-- Count-maintenance triggers are untouched, because they do not change identity or pin.
CREATE OR REPLACE FUNCTION private.circle_post_identity_and_pin_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.id IS DISTINCT FROM OLD.id OR NEW.group_id IS DISTINCT FROM OLD.group_id
 OR NEW.user_id IS DISTINCT FROM OLD.user_id
 THEN RAISE EXCEPTION 'Circle post identity cannot change' USING ERRCODE='42501'; END IF;
 IF NEW.is_pinned IS DISTINCT FROM OLD.is_pinned AND auth.uid() IS NOT NULL
 AND NOT private.circle_owner(OLD.group_id)
 THEN RAISE EXCEPTION 'Only the circle owner can pin posts' USING ERRCODE='42501'; END IF;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_post_identity_and_pin_guard() FROM PUBLIC, anon, authenticated;
DROP TRIGGER IF EXISTS circle_post_identity_and_pin_guard ON public.community_group_posts;
CREATE TRIGGER circle_post_identity_and_pin_guard BEFORE UPDATE ON public.community_group_posts
FOR EACH ROW EXECUTE FUNCTION private.circle_post_identity_and_pin_guard();

-- Restrict interaction writes to posts visible to the signed-in audience.
DROP POLICY IF EXISTS "Users can like circle posts" ON public.circle_post_likes;
CREATE POLICY "Users can like visible circle posts" ON public.circle_post_likes
FOR INSERT TO authenticated WITH CHECK(auth.uid()=user_id AND EXISTS(
 SELECT 1 FROM public.community_group_posts p WHERE p.id=circle_post_likes.post_id
));
DROP POLICY IF EXISTS "Users can create circle comments" ON public.circle_post_comments;
CREATE POLICY "Users can comment on visible circle posts" ON public.circle_post_comments
FOR INSERT TO authenticated WITH CHECK(auth.uid()=user_id AND EXISTS(
 SELECT 1 FROM public.community_group_posts p WHERE p.id=circle_post_comments.post_id
));

-- SECURITY LIMIT: this draft does not migrate publicly stored old private media
-- or revoke their URLs. Do not assume circle membership RLS protects storage.
-- Private uploads remain disabled in native preview; a dedicated private-bucket
-- policy + signed media serving + legacy migration is a separate rollout.
COMMIT;
