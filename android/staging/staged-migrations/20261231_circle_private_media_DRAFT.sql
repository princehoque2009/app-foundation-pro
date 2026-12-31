-- DRAFT ONLY: apply AFTER circle membership hardening and compatible web/native
-- clients are ready. No existing private groups/media found in aggregate audit.
-- These are new private uploads only. No legacy asset relocation is attempted.
BEGIN;
-- Re-check the audited precondition under a lock. Fail closed if any legacy
-- private public-media row/branding appears before deployment.
LOCK TABLE public.community_groups,public.community_group_posts IN SHARE ROW EXCLUSIVE MODE;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM public.community_groups g WHERE g.privacy='private' AND (g.logo_url IS NOT NULL OR g.banner_url IS NOT NULL))
 OR EXISTS(SELECT 1 FROM public.community_group_posts p JOIN public.community_groups g ON g.id=p.group_id
 WHERE g.privacy='private' AND p.media_url IS NOT NULL AND p.media_url NOT LIKE 'circle-media:%')
 THEN RAISE EXCEPTION 'Legacy private Circle media found; stop and migrate it safely before deployment' USING ERRCODE='23514'; END IF;
END $$;
INSERT INTO storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
VALUES('circle-media','circle-media',false,52428800,ARRAY['image/jpeg','image/png','image/webp','image/gif','video/mp4','video/webm'])
ON CONFLICT(id) DO UPDATE SET public=false,file_size_limit=excluded.file_size_limit,allowed_mime_types=excluded.allowed_mime_types;

-- Exact canonical path: group UUID / uploader UUID / post UUID / random asset UUID.extension.
CREATE OR REPLACE FUNCTION private.circle_media_valid_path(p_path text)
RETURNS boolean LANGUAGE sql IMMUTABLE SET search_path='' AS $$
 SELECT COALESCE(p_path ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png|webp|gif|mp4|webm)$',false);
$$;
REVOKE ALL ON FUNCTION private.circle_media_valid_path(text) FROM PUBLIC,anon,authenticated;
CREATE OR REPLACE FUNCTION private.circle_media_member(p_group uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT auth.uid() IS NOT NULL AND NOT COALESCE((auth.jwt()->>'is_anonymous')::boolean,false)
 AND EXISTS(SELECT 1 FROM public.community_group_members m WHERE m.group_id=p_group AND m.user_id=auth.uid());
$$;
REVOKE ALL ON FUNCTION private.circle_media_member(uuid) FROM PUBLIC,anon,authenticated;

CREATE OR REPLACE FUNCTION private.circle_media_upload(p_path text,p_owner text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NOT private.circle_media_valid_path(p_path) OR auth.uid() IS NULL OR p_owner IS DISTINCT FROM auth.uid()::text
 OR split_part(p_path,'/',2)<>auth.uid()::text THEN RETURN false; END IF;
 RETURN private.circle_media_member(split_part(p_path,'/',1)::uuid)
 AND EXISTS(SELECT 1 FROM public.community_groups g WHERE g.id=split_part(p_path,'/',1)::uuid AND g.privacy='private')
 AND NOT EXISTS(SELECT 1 FROM public.community_group_posts p WHERE p.id=split_part(p_path,'/',3)::uuid);
END;
$$;

CREATE OR REPLACE FUNCTION private.circle_media_read(p_path text,p_owner text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NOT private.circle_media_valid_path(p_path) OR auth.uid() IS NULL
 OR p_owner IS DISTINCT FROM split_part(p_path,'/',2)
 OR NOT private.circle_media_member(split_part(p_path,'/',1)::uuid) THEN RETURN false; END IF;
 -- Only published media for other members; uploader can read their unlinked upload
 -- for safe rollback, while still a member. Revocation blocks both cases.
 RETURN EXISTS(SELECT 1 FROM public.community_group_posts p
 WHERE p.id=split_part(p_path,'/',3)::uuid AND p.group_id=split_part(p_path,'/',1)::uuid
 AND p.user_id=split_part(p_path,'/',2)::uuid AND p.media_url='circle-media:'||p_path)
 OR (auth.uid()::text=p_owner AND NOT EXISTS(
 SELECT 1 FROM public.community_group_posts p WHERE p.id=split_part(p_path,'/',3)::uuid));
END;
$$;

CREATE OR REPLACE FUNCTION private.circle_media_delete(p_path text,p_owner text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NOT private.circle_media_valid_path(p_path) OR auth.uid() IS NULL OR p_owner IS DISTINCT FROM auth.uid()::text
 OR split_part(p_path,'/',2)<>auth.uid()::text THEN RETURN false; END IF;
 RETURN private.circle_media_member(split_part(p_path,'/',1)::uuid)
 AND NOT EXISTS(SELECT 1 FROM public.community_group_posts p WHERE p.media_url='circle-media:'||p_path);
END;
$$;
REVOKE ALL ON FUNCTION private.circle_media_upload(text,text),private.circle_media_read(text,text),private.circle_media_delete(text,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.circle_media_upload(text,text),private.circle_media_read(text,text),private.circle_media_delete(text,text) TO authenticated,anon;

-- Restrictive guards are required even if unrelated legacy permissive policies exist.
CREATE POLICY "Circle media member read" ON storage.objects FOR SELECT TO authenticated
USING(bucket_id='circle-media' AND private.circle_media_read(name,owner_id));
CREATE POLICY "Circle media read guard" ON storage.objects AS RESTRICTIVE FOR SELECT TO PUBLIC
USING(bucket_id<>'circle-media' OR private.circle_media_read(name,owner_id));
CREATE POLICY "Circle media own upload" ON storage.objects FOR INSERT TO authenticated
WITH CHECK(bucket_id='circle-media' AND private.circle_media_upload(name,owner_id));
CREATE POLICY "Circle media insert guard" ON storage.objects AS RESTRICTIVE FOR INSERT TO PUBLIC
WITH CHECK(bucket_id<>'circle-media' OR private.circle_media_upload(name,owner_id));
CREATE POLICY "Circle media own orphan cleanup" ON storage.objects FOR DELETE TO authenticated
USING(bucket_id='circle-media' AND private.circle_media_delete(name,owner_id));
CREATE POLICY "Circle media delete guard" ON storage.objects AS RESTRICTIVE FOR DELETE TO PUBLIC
USING(bucket_id<>'circle-media' OR private.circle_media_delete(name,owner_id));
CREATE POLICY "Circle media immutable objects" ON storage.objects AS RESTRICTIVE FOR UPDATE TO PUBLIC
USING(bucket_id<>'circle-media') WITH CHECK(bucket_id<>'circle-media');

-- Protect predictable old and new Circle post paths in the legacy public bucket
-- too. Non-Circle paths are unchanged. Older web clients use circles/group/user;
-- compatible clients use user/circles/group/post. Both require a real public group
-- and actual membership. Unknown/malformed Circle-marked paths fail closed.
CREATE OR REPLACE FUNCTION private.circle_public_media_path_allowed(p_path text,p_owner text)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE group_part text; user_part text;
BEGIN
 IF lower(split_part(p_path,'/',1))='circles' THEN
   group_part=split_part(p_path,'/',2);user_part=split_part(p_path,'/',3);
 ELSIF lower(split_part(p_path,'/',2))='circles' THEN
   group_part=split_part(p_path,'/',3);user_part=split_part(p_path,'/',1);
 ELSE RETURN true;
 END IF;
 IF auth.uid() IS NULL OR p_owner IS DISTINCT FROM auth.uid()::text OR user_part<>auth.uid()::text
 OR group_part !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 THEN RETURN false; END IF;
 RETURN private.circle_media_member(group_part::uuid)
 AND EXISTS(SELECT 1 FROM public.community_groups g WHERE g.id=group_part::uuid AND g.privacy='public');
END;
$$;
REVOKE ALL ON FUNCTION private.circle_public_media_path_allowed(text,text) FROM PUBLIC,anon;
GRANT EXECUTE ON FUNCTION private.circle_public_media_path_allowed(text,text) TO authenticated,anon;
CREATE POLICY "Public post-media circle upload guard" ON storage.objects AS RESTRICTIVE FOR INSERT TO PUBLIC
WITH CHECK(bucket_id<>'post-media' OR private.circle_public_media_path_allowed(name,owner_id));
CREATE POLICY "Public post-media circle update guard" ON storage.objects AS RESTRICTIVE FOR UPDATE TO PUBLIC
USING(bucket_id<>'post-media' OR private.circle_public_media_path_allowed(name,owner_id))
WITH CHECK(bucket_id<>'post-media' OR private.circle_public_media_path_allowed(name,owner_id));

-- Storage policy alone is not a substitute for row-media integrity. A private post can
-- only refer to an existing matching object in the nonpublic bucket. No signed or
-- public URI is stored; a reference is an opaque identifier, not a credential.
CREATE OR REPLACE FUNCTION private.circle_media_row_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE group_privacy text; object_path text; object_owner text; extension text;
BEGIN
 -- Serialize against the group's privacy UPDATE, including public→private races.
 SELECT g.privacy INTO group_privacy FROM public.community_groups g WHERE g.id=NEW.group_id FOR SHARE;
 IF group_privacy IS NULL THEN RAISE EXCEPTION 'Circle unavailable' USING ERRCODE='23503'; END IF;
 IF NEW.media_url IS NULL THEN
   IF NEW.media_type IS NOT NULL THEN RAISE EXCEPTION 'Media type requires media' USING ERRCODE='23514'; END IF;
   RETURN NEW;
 END IF;
 IF group_privacy='private' AND NEW.media_url NOT LIKE 'circle-media:%' THEN
   RAISE EXCEPTION 'Private circle posts must use private circle storage' USING ERRCODE='23514';
 END IF;
 IF NEW.media_url LIKE 'circle-media:%' THEN
   IF group_privacy<>'private' THEN RAISE EXCEPTION 'Private circle media requires a private circle' USING ERRCODE='23514'; END IF;
   object_path=substring(NEW.media_url FROM length('circle-media:')+1);
   IF NOT private.circle_media_valid_path(object_path)
     OR split_part(object_path,'/',1)<>NEW.group_id::text
     OR split_part(object_path,'/',2)<>NEW.user_id::text
     OR split_part(object_path,'/',3)<>NEW.id::text
   THEN RAISE EXCEPTION 'Media reference does not match post identity' USING ERRCODE='23514'; END IF;
   extension=substring(object_path FROM '\.([a-z]+)$');
   IF NOT COALESCE(((NEW.media_type='image' AND extension IN ('jpg','png','webp','gif')) OR (NEW.media_type='video' AND extension IN ('mp4','webm'))),false) THEN
      RAISE EXCEPTION 'Media type mismatch' USING ERRCODE='23514';
   END IF;
   SELECT o.owner_id INTO object_owner FROM storage.objects o WHERE o.bucket_id='circle-media' AND o.name=object_path FOR SHARE;
   IF object_owner IS DISTINCT FROM NEW.user_id::text THEN RAISE EXCEPTION 'Private media object missing or not owned by author' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_media_row_guard() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER circle_media_row_guard BEFORE INSERT OR UPDATE OF media_url,media_type,group_id,user_id,id
ON public.community_group_posts FOR EACH ROW EXECUTE FUNCTION private.circle_media_row_guard();

-- Storage delete is coordinated with the media row lock: a linked private blob
-- cannot disappear after being referenced, even during a publish/delete race.
CREATE OR REPLACE FUNCTION private.circle_media_linked_delete_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF OLD.bucket_id='circle-media' AND EXISTS(
    SELECT 1 FROM public.community_group_posts p WHERE p.media_url='circle-media:'||OLD.name)
 THEN RAISE EXCEPTION 'Remove the referencing Circle post before removing media' USING ERRCODE='23514'; END IF;
 RETURN OLD;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_media_linked_delete_guard() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER circle_media_linked_delete_guard BEFORE DELETE ON storage.objects
FOR EACH ROW EXECUTE FUNCTION private.circle_media_linked_delete_guard();

-- No legacy private brand imagery: private cover/logo disabled on both clients.
-- Reject public→private when any linked public media exists, plus private→public
-- when secure media exists (secure media cannot be silently made public).
CREATE OR REPLACE FUNCTION private.circle_media_privacy_guard()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.privacy NOT IN ('public','private') OR NEW.privacy IS NULL THEN RAISE EXCEPTION 'Invalid circle visibility' USING ERRCODE='23514'; END IF;
 IF NEW.privacy='private' AND (NEW.logo_url IS NOT NULL OR NEW.banner_url IS NOT NULL) THEN
   RAISE EXCEPTION 'Private circles cannot use public cover or logo images' USING ERRCODE='23514';
 END IF;
 IF TG_OP='UPDATE' THEN
   IF OLD.privacy='public' AND NEW.privacy='private' AND
     (OLD.logo_url IS NOT NULL OR OLD.banner_url IS NOT NULL OR EXISTS(
      SELECT 1 FROM public.community_group_posts p WHERE p.group_id=OLD.id AND p.media_url IS NOT NULL))
   THEN RAISE EXCEPTION 'Remove or safely migrate existing public media before making this circle private' USING ERRCODE='23514'; END IF;
   IF OLD.privacy='private' AND NEW.privacy='public' AND EXISTS(
      SELECT 1 FROM public.community_group_posts p WHERE p.group_id=OLD.id AND p.media_url LIKE 'circle-media:%')
   THEN RAISE EXCEPTION 'Remove or safely migrate private media before making this circle public' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION private.circle_media_privacy_guard() FROM PUBLIC,anon,authenticated;
CREATE TRIGGER circle_media_privacy_guard BEFORE INSERT OR UPDATE OF privacy,logo_url,banner_url
ON public.community_groups FOR EACH ROW EXECUTE FUNCTION private.circle_media_privacy_guard();

-- A linked object cannot be removed via client RLS. For owner moderation/deleted
-- accounts/circles, inaccessible orphan blobs need service-role garbage collection
-- using Storage API, not direct storage.objects deletes. Existing issued signed URLs
-- expire by design; new signing immediately fails after membership removal.
COMMIT;
