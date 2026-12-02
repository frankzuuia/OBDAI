-- ============================================================================
-- Migration 04: Security Surface Hardening (private_security schema + REVOKE anon)
-- Project: obdAI Enterprise Multi-Tenant Platform
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS private_security;
REVOKE ALL ON SCHEMA private_security FROM PUBLIC, anon;
GRANT USAGE ON SCHEMA private_security TO authenticated, service_role;

-- 1. Move internal RLS & Auth Trigger SECURITY DEFINER functions to private_security
CREATE OR REPLACE FUNCTION private_security.is_tenant_member(p_tenant_id uuid)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.tenant_members tm
    WHERE tm.tenant_id = p_tenant_id
      AND tm.user_id = (SELECT auth.uid())
      AND tm.is_active = true
  );
$$;

CREATE OR REPLACE FUNCTION private_security.has_tenant_role(
  p_tenant_id uuid,
  p_allowed_roles public.tenant_role[]
)
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
  SELECT EXISTS (
    SELECT 1
    FROM public.tenant_members tm
    WHERE tm.tenant_id = p_tenant_id
      AND tm.user_id = (SELECT auth.uid())
      AND tm.is_active = true
      AND tm.role = ANY(p_allowed_roles)
  );
$$;

REVOKE ALL ON FUNCTION private_security.is_tenant_member(uuid) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION private_security.has_tenant_role(uuid, public.tenant_role[]) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION private_security.is_tenant_member(uuid) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION private_security.has_tenant_role(uuid, public.tenant_role[]) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION private_security.handle_new_auth_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_tenant_id uuid;
  v_display_name text;
  v_slug text;
  v_requested_type public.tenant_type;
BEGIN
  v_display_name := COALESCE(
    NULLIF(btrim(NEW.raw_user_meta_data ->> 'full_name'), ''),
    split_part(COALESCE(NEW.email, 'conductor'), '@', 1)
  );

  v_requested_type := CASE
    WHEN (NEW.raw_user_meta_data ->> 'tenant_type') IN ('personal', 'workshop', 'fleet')
      THEN (NEW.raw_user_meta_data ->> 'tenant_type')::public.tenant_type
    ELSE 'personal'::public.tenant_type
  END;

  v_slug := 't-' || replace(NEW.id::text, '-', '');

  INSERT INTO public.tenants (name, slug, tenant_type, created_by)
  VALUES (
    COALESCE(NULLIF(btrim(NEW.raw_user_meta_data ->> 'tenant_name'), ''), 'Garage ' || left(v_display_name, 80)),
    v_slug,
    v_requested_type,
    NEW.id
  )
  RETURNING id INTO v_tenant_id;

  INSERT INTO public.profiles (id, full_name, default_tenant_id)
  VALUES (NEW.id, v_display_name, v_tenant_id);

  INSERT INTO public.tenant_members (tenant_id, user_id, role, is_active)
  VALUES (v_tenant_id, NEW.id, 'owner', true);

  RETURN NEW;
END;
$$;

REVOKE ALL ON FUNCTION private_security.handle_new_auth_user() FROM PUBLIC, anon, authenticated;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION private_security.handle_new_auth_user();

-- 2. Update functions & RLS policies to reference private_security helpers
CREATE OR REPLACE FUNCTION public.match_tenant_manual_chunks(
  p_tenant_id uuid,
  p_vehicle_id uuid,
  p_query_embedding extensions.vector(1536),
  p_match_count integer DEFAULT 6,
  p_min_similarity double precision DEFAULT 0.35
)
RETURNS TABLE (
  chunk_id uuid,
  manual_id uuid,
  manual_title text,
  page_number integer,
  section_heading text,
  content text,
  similarity double precision
)
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  IF NOT private_security.is_tenant_member(p_tenant_id) THEN
    RAISE EXCEPTION 'ACCESS_DENIED: Caller does not belong to target tenant'
      USING ERRCODE = '42501';
  END IF;

  RETURN QUERY
  SELECT
    mc.id AS chunk_id,
    mc.manual_id,
    vm.title AS manual_title,
    mc.page_number,
    mc.section_heading,
    mc.content,
    (1.0 - (mc.embedding OPERATOR(extensions.<=>) p_query_embedding))::double precision AS similarity
  FROM public.manual_chunks mc
  JOIN public.vehicle_manuals vm ON vm.id = mc.manual_id
  WHERE mc.tenant_id = p_tenant_id
    AND (p_vehicle_id IS NULL OR mc.vehicle_id = p_vehicle_id)
    AND mc.embedding IS NOT NULL
    AND (1.0 - (mc.embedding OPERATOR(extensions.<=>) p_query_embedding)) >= p_min_similarity
  ORDER BY mc.embedding OPERATOR(extensions.<=>) p_query_embedding ASC
  LIMIT LEAST(GREATEST(p_match_count, 1), 25);
END;
$$;

-- Convert create_organization_tenant to SECURITY INVOKER with strict RLS
CREATE OR REPLACE FUNCTION public.create_organization_tenant(
  p_name text,
  p_slug text,
  p_tenant_type public.tenant_type DEFAULT 'workshop'
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
DECLARE
  v_caller uuid;
  v_tenant_id uuid;
BEGIN
  v_caller := (SELECT auth.uid());
  IF v_caller IS NULL THEN
    RAISE EXCEPTION 'UNAUTHENTICATED: Must be signed in to create a tenant'
      USING ERRCODE = '42501';
  END IF;

  INSERT INTO public.tenants (name, slug, tenant_type, created_by)
  VALUES (btrim(p_name), lower(btrim(p_slug)), p_tenant_type, v_caller)
  RETURNING id INTO v_tenant_id;

  INSERT INTO public.tenant_members (tenant_id, user_id, role, is_active, invited_by)
  VALUES (v_tenant_id, v_caller, 'owner', true, v_caller);

  INSERT INTO public.audit_logs (tenant_id, actor_id, action, entity_type, entity_id, metadata)
  VALUES (
    v_tenant_id,
    v_caller,
    'tenant.created',
    'tenant',
    v_tenant_id,
    jsonb_build_object('tenant_type', p_tenant_type, 'slug', lower(btrim(p_slug)))
  );

  RETURN v_tenant_id;
END;
$$;

REVOKE ALL ON FUNCTION public.create_organization_tenant(text, text, public.tenant_type) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_organization_tenant(text, text, public.tenant_type) TO authenticated;

-- Update Vault gatekeepers to use private_security.has_tenant_role and REVOKE anon
CREATE OR REPLACE FUNCTION public.upsert_tenant_ai_credential(
  p_tenant_id uuid,
  p_provider public.ai_provider_kind,
  p_raw_api_key text,
  p_default_model text DEFAULT NULL,
  p_label text DEFAULT '',
  p_capabilities jsonb DEFAULT '{"tool_calling": true, "vision": false, "realtime_voice": false}'::jsonb
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_clean_key text;
  v_last4 text;
  v_existing_id uuid;
  v_vault_id uuid;
  v_secret_name text;
BEGIN
  IF NOT private_security.has_tenant_role(p_tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]) THEN
    RAISE EXCEPTION 'ACCESS_DENIED: Only tenant owner or admin can manage BYOK credentials'
      USING ERRCODE = '42501';
  END IF;

  v_clean_key := btrim(COALESCE(p_raw_api_key, ''));
  IF char_length(v_clean_key) < 8 THEN
    RAISE EXCEPTION 'INVALID_API_KEY: API key must contain at least 8 characters'
      USING ERRCODE = '22023';
  END IF;

  v_last4 := right(v_clean_key, 4);
  v_secret_name := 'obdai_tenant_' || p_tenant_id::text || '_' || p_provider::text;

  SELECT id, vault_secret_id
  INTO v_existing_id, v_vault_id
  FROM public.tenant_ai_credentials
  WHERE tenant_id = p_tenant_id
    AND provider = p_provider
  FOR UPDATE;

  IF v_existing_id IS NULL THEN
    v_vault_id := vault.create_secret(
      v_clean_key,
      v_secret_name,
      'Encrypted BYOK credential for tenant ' || p_tenant_id::text || ' provider ' || p_provider::text
    );

    INSERT INTO public.tenant_ai_credentials (
      tenant_id,
      provider,
      label,
      default_model,
      key_hint_last4,
      vault_secret_id,
      capabilities,
      is_enabled,
      updated_by
    )
    VALUES (
      p_tenant_id,
      p_provider,
      COALESCE(p_label, ''),
      p_default_model,
      v_last4,
      v_vault_id,
      COALESCE(p_capabilities, '{}'::jsonb),
      true,
      (SELECT auth.uid())
    )
    RETURNING id INTO v_existing_id;
  ELSE
    PERFORM vault.update_secret(
      v_vault_id,
      v_clean_key,
      v_secret_name,
      'Encrypted BYOK credential for tenant ' || p_tenant_id::text || ' provider ' || p_provider::text
    );

    UPDATE public.tenant_ai_credentials
    SET label = COALESCE(p_label, label),
        default_model = COALESCE(p_default_model, default_model),
        key_hint_last4 = v_last4,
        capabilities = COALESCE(p_capabilities, capabilities),
        is_enabled = true,
        updated_by = (SELECT auth.uid())
    WHERE id = v_existing_id;
  END IF;

  RETURN v_existing_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.delete_tenant_ai_credential(
  p_tenant_id uuid,
  p_provider public.ai_provider_kind
)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_vault_id uuid;
BEGIN
  IF NOT private_security.has_tenant_role(p_tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]) THEN
    RAISE EXCEPTION 'ACCESS_DENIED: Only tenant owner or admin can delete BYOK credentials'
      USING ERRCODE = '42501';
  END IF;

  DELETE FROM public.tenant_ai_credentials
  WHERE tenant_id = p_tenant_id
    AND provider = p_provider
  RETURNING vault_secret_id INTO v_vault_id;

  IF v_vault_id IS NULL THEN
    RETURN false;
  END IF;

  DELETE FROM vault.secrets WHERE id = v_vault_id;
  RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION public.upsert_tenant_ai_credential(uuid, public.ai_provider_kind, text, text, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.upsert_tenant_ai_credential(uuid, public.ai_provider_kind, text, text, text, jsonb) TO authenticated;

REVOKE ALL ON FUNCTION public.delete_tenant_ai_credential(uuid, public.ai_provider_kind) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_tenant_ai_credential(uuid, public.ai_provider_kind) TO authenticated;

-- 3. Repoint all RLS policies to private_security.* so public.* helpers can be dropped
ALTER POLICY tenants_select ON public.tenants
  USING (created_by = (SELECT auth.uid()) OR private_security.is_tenant_member(id));
CREATE POLICY tenants_insert ON public.tenants
  FOR INSERT TO authenticated
  WITH CHECK (created_by = (SELECT auth.uid()));
ALTER POLICY tenants_update ON public.tenants
  USING (private_security.has_tenant_role(id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (private_security.has_tenant_role(id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));
ALTER POLICY tenants_delete ON public.tenants
  USING (private_security.has_tenant_role(id, ARRAY['owner'::public.tenant_role]));

ALTER POLICY tenant_members_select ON public.tenant_members
  USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY tenant_members_insert ON public.tenant_members
  WITH CHECK (
    private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role])
    OR (
      user_id = (SELECT auth.uid())
      AND role = 'owner'::public.tenant_role
      AND EXISTS (
        SELECT 1 FROM public.tenants t
        WHERE t.id = tenant_id
          AND t.created_by = (SELECT auth.uid())
      )
    )
  );
ALTER POLICY tenant_members_update ON public.tenant_members
  USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));
ALTER POLICY tenant_members_delete ON public.tenant_members
  USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

ALTER POLICY tenant_ai_credentials_select ON public.tenant_ai_credentials
  USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY tenant_ai_credentials_update ON public.tenant_ai_credentials
  USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

ALTER POLICY scanner_adapters_select ON public.scanner_adapters USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY scanner_adapters_insert ON public.scanner_adapters WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY scanner_adapters_update ON public.scanner_adapters USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY scanner_adapters_delete ON public.scanner_adapters USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY vehicles_select ON public.vehicles USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicles_insert ON public.vehicles WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicles_update ON public.vehicles USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicles_delete ON public.vehicles USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY work_orders_select ON public.work_orders USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY work_orders_insert ON public.work_orders WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY work_orders_update ON public.work_orders USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY work_orders_delete ON public.work_orders USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY scan_sessions_select ON public.scan_sessions USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY scan_sessions_insert ON public.scan_sessions WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY scan_sessions_update ON public.scan_sessions USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY scan_sessions_delete ON public.scan_sessions USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY detected_dtcs_select ON public.detected_dtcs USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY detected_dtcs_insert ON public.detected_dtcs WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY detected_dtcs_update ON public.detected_dtcs USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY detected_dtcs_delete ON public.detected_dtcs USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY dtc_clear_audits_select ON public.dtc_clear_audits USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY dtc_clear_audits_insert ON public.dtc_clear_audits
  WITH CHECK (
    authorized_by = (SELECT auth.uid())
    AND private_security.has_tenant_role(
      tenant_id,
      ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role, 'technician'::public.tenant_role]
    )
  );

ALTER POLICY wizards_select ON public.diagnostic_repair_wizards USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizards_insert ON public.diagnostic_repair_wizards WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizards_update ON public.diagnostic_repair_wizards USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizards_delete ON public.diagnostic_repair_wizards USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY wizard_steps_select ON public.wizard_steps USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizard_steps_insert ON public.wizard_steps WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizard_steps_update ON public.wizard_steps USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY wizard_steps_delete ON public.wizard_steps USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY trip_blackboxes_select ON public.trip_blackboxes USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY trip_blackboxes_insert ON public.trip_blackboxes WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY trip_blackboxes_update ON public.trip_blackboxes USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY trip_blackboxes_delete ON public.trip_blackboxes USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY telemetry_alerts_select ON public.telemetry_alerts USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY telemetry_alerts_insert ON public.telemetry_alerts WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY telemetry_alerts_update ON public.telemetry_alerts USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY telemetry_alerts_delete ON public.telemetry_alerts USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY vehicle_manuals_select ON public.vehicle_manuals USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicle_manuals_insert ON public.vehicle_manuals WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicle_manuals_update ON public.vehicle_manuals USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY vehicle_manuals_delete ON public.vehicle_manuals USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY manual_chunks_select ON public.manual_chunks USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY manual_chunks_insert ON public.manual_chunks WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY manual_chunks_update ON public.manual_chunks USING (private_security.is_tenant_member(tenant_id)) WITH CHECK (private_security.is_tenant_member(tenant_id));
ALTER POLICY manual_chunks_delete ON public.manual_chunks USING (private_security.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

ALTER POLICY audit_logs_select ON public.audit_logs USING (private_security.is_tenant_member(tenant_id));
ALTER POLICY audit_logs_insert ON public.audit_logs
  WITH CHECK (actor_id = (SELECT auth.uid()) AND private_security.is_tenant_member(tenant_id));

ALTER POLICY vehicle_manuals_storage_select ON storage.objects
  USING (bucket_id = 'vehicle-manuals' AND private_security.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1])));
ALTER POLICY vehicle_manuals_storage_insert ON storage.objects
  WITH CHECK (bucket_id = 'vehicle-manuals' AND private_security.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1])));
ALTER POLICY vehicle_manuals_storage_update ON storage.objects
  USING (bucket_id = 'vehicle-manuals' AND private_security.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1])))
  WITH CHECK (bucket_id = 'vehicle-manuals' AND private_security.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1])));
ALTER POLICY vehicle_manuals_storage_delete ON storage.objects
  USING (
    bucket_id = 'vehicle-manuals'
    AND private_security.has_tenant_role(
      public.try_parse_uuid((storage.foldername(name))[1]),
      ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]
    )
  );

-- 4. Drop old exposed public copies of internal helpers
DROP FUNCTION IF EXISTS public.handle_new_auth_user();
DROP FUNCTION IF EXISTS public.is_tenant_member(uuid);
DROP FUNCTION IF EXISTS public.has_tenant_role(uuid, public.tenant_role[]);
