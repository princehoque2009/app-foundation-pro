-- The member directory must include private accounts for moderation, without
-- adding an admin bypass to the ordinary profiles RLS or exposing raw profiles.
CREATE OR REPLACE FUNCTION public.admin_member_directory(p_search text DEFAULT '', p_filter text DEFAULT 'all', p_page integer DEFAULT 0, p_size integer DEFAULT 30, p_member_id uuid DEFAULT NULL)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE actor uuid:=auth.uid(); result jsonb; term text:=lower(left(btrim(coalesce(p_search,'')),120)); page_size integer:=greatest(1,least(coalesce(p_size,30),50)); page_no integer:=greatest(0,least(coalesce(p_page,0),100000));
BEGIN
 IF actor IS NULL OR NOT public.has_role(actor,'admin'::public.app_role) OR COALESCE((auth.jwt()->>'is_anonymous')::boolean,false) THEN RAISE EXCEPTION 'Administrator required' USING ERRCODE='42501'; END IF;
 IF p_filter NOT IN ('all','verified','suspended','restricted') THEN RAISE EXCEPTION 'Invalid member filter'; END IF;
 IF p_member_id IS NOT NULL THEN
   SELECT jsonb_build_object('id',p.id,'username',p.username,'display_name',p.display_name,'avatar_url',p.avatar_url,
      'cover_photo_url',CASE WHEN p.account_type='public' OR p.id=actor THEN p.cover_photo_url ELSE NULL END,
      'bio',CASE WHEN p.account_type='public' OR p.id=actor THEN p.bio ELSE NULL END,
      'account_type',p.account_type,'profile_theme',p.profile_theme,'auth_provider',p.auth_provider,'created_at',p.created_at,'updated_at',p.updated_at,
      'country',p.country,'is_verified',p.is_verified,'is_suspended',p.is_suspended,'suspended_until',p.suspended_until,
      'suspension_reason',p.suspension_reason,'messaging_disabled',p.messaging_disabled,'posting_disabled',p.posting_disabled,
      'can_create_groups',p.can_create_groups,'followers_count',p.followers_count,'following_count',p.following_count)
     INTO result FROM public.profiles p WHERE p.id=p_member_id;
   IF result IS NULL THEN RAISE EXCEPTION 'Member not found'; END IF;
   RETURN result;
 END IF;
 term:=ltrim(term,'@');
 WITH matches AS (
    SELECT p.id,p.username,p.display_name,p.avatar_url,p.is_verified,p.is_suspended,p.suspended_until,p.messaging_disabled,p.posting_disabled,p.can_create_groups,p.created_at
    FROM public.profiles p
    WHERE (term='' OR p.id::text=term OR strpos(lower(coalesce(p.username,'')),term)>0 OR strpos(lower(coalesce(p.display_name,'')),term)>0)
    AND (p_filter='all' OR p_filter='verified' AND p.is_verified OR p_filter='suspended' AND p.is_suspended AND (p.suspended_until IS NULL OR p.suspended_until>now()) OR p_filter='restricted' AND (p.messaging_disabled OR p.posting_disabled OR p.can_create_groups IS FALSE))
 ), result_page AS (
    SELECT * FROM matches ORDER BY created_at DESC NULLS LAST,id LIMIT page_size OFFSET page_no*page_size
 )
 SELECT jsonb_build_object('count',(SELECT count(*) FROM matches),'rows',coalesce((SELECT jsonb_agg(to_jsonb(r) ORDER BY r.created_at DESC NULLS LAST,r.id) FROM result_page r),'[]'::jsonb)) INTO result;
 RETURN result;
END;
$$;
REVOKE ALL ON FUNCTION public.admin_member_directory(text,text,integer,integer,uuid) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION public.admin_member_directory(text,text,integer,integer,uuid) TO authenticated;
