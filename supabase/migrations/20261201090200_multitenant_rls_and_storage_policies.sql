-- ============================================================================
-- Migration 03: Multi-Tenant Row-Level Security (RLS), Atomic Tenant Creation
--               & Private Storage Isolation Policies
-- Project: obdAI Enterprise Multi-Tenant Platform
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Atomic Organization Tenant Provisioning RPC (Workshops & Fleets)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.create_organization_tenant(
  p_name text,
  p_slug text,
  p_tenant_type public.tenant_type DEFAULT 'workshop'
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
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

GRANT EXECUTE ON FUNCTION public.create_organization_tenant(text, text, public.tenant_type) TO authenticated;

-- Safe UUID parser for Storage folder segments
CREATE OR REPLACE FUNCTION public.try_parse_uuid(p_text text)
RETURNS uuid
LANGUAGE plpgsql
IMMUTABLE
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  IF p_text IS NULL OR p_text !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$' THEN
    RETURN NULL;
  END IF;
  RETURN p_text::uuid;
END;
$$;

-- ----------------------------------------------------------------------------
-- 2. Enable Row Level Security Across All 19 Public Tables
-- ----------------------------------------------------------------------------
ALTER TABLE public.tenants ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tenant_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tenant_ai_credentials ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.scanner_adapters ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.powertrain_catalog ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.vehicles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.work_orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.scan_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.detected_dtcs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.dtc_clear_audits ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.diagnostic_repair_wizards ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.wizard_steps ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.trip_blackboxes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.telemetry_alerts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.vehicle_manuals ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.manual_chunks ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.automotive_search_cache ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_logs ENABLE ROW LEVEL SECURITY;

-- ----------------------------------------------------------------------------
-- 3. Granular Single-Policy-Per-Action Definitions (InitPlan Optimized)
-- ----------------------------------------------------------------------------

-- tenants
CREATE POLICY tenants_select ON public.tenants
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(id));

CREATE POLICY tenants_update ON public.tenants
  FOR UPDATE TO authenticated
  USING (public.has_tenant_role(id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (public.has_tenant_role(id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

CREATE POLICY tenants_delete ON public.tenants
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(id, ARRAY['owner'::public.tenant_role]));

-- profiles
CREATE POLICY profiles_select ON public.profiles
  FOR SELECT TO authenticated
  USING (id = (SELECT auth.uid()));

CREATE POLICY profiles_insert ON public.profiles
  FOR INSERT TO authenticated
  WITH CHECK (id = (SELECT auth.uid()));

CREATE POLICY profiles_update ON public.profiles
  FOR UPDATE TO authenticated
  USING (id = (SELECT auth.uid()))
  WITH CHECK (id = (SELECT auth.uid()));

-- tenant_members
CREATE POLICY tenant_members_select ON public.tenant_members
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY tenant_members_insert ON public.tenant_members
  FOR INSERT TO authenticated
  WITH CHECK (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

CREATE POLICY tenant_members_update ON public.tenant_members
  FOR UPDATE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

CREATE POLICY tenant_members_delete ON public.tenant_members
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

-- tenant_ai_credentials (metadata only; Vault secrets modified via SECURITY DEFINER RPCs)
CREATE POLICY tenant_ai_credentials_select ON public.tenant_ai_credentials
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY tenant_ai_credentials_update ON public.tenant_ai_credentials
  FOR UPDATE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]))
  WITH CHECK (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]));

-- scanner_adapters
CREATE POLICY scanner_adapters_select ON public.scanner_adapters
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY scanner_adapters_insert ON public.scanner_adapters
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY scanner_adapters_update ON public.scanner_adapters
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY scanner_adapters_delete ON public.scanner_adapters
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- powertrain_catalog (shared anonymized technical knowledge; writes via service_role)
CREATE POLICY powertrain_catalog_select ON public.powertrain_catalog
  FOR SELECT TO authenticated
  USING (true);

-- vehicles
CREATE POLICY vehicles_select ON public.vehicles
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY vehicles_insert ON public.vehicles
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY vehicles_update ON public.vehicles
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY vehicles_delete ON public.vehicles
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- work_orders
CREATE POLICY work_orders_select ON public.work_orders
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY work_orders_insert ON public.work_orders
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY work_orders_update ON public.work_orders
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY work_orders_delete ON public.work_orders
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- scan_sessions
CREATE POLICY scan_sessions_select ON public.scan_sessions
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY scan_sessions_insert ON public.scan_sessions
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY scan_sessions_update ON public.scan_sessions
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY scan_sessions_delete ON public.scan_sessions
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- detected_dtcs
CREATE POLICY detected_dtcs_select ON public.detected_dtcs
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY detected_dtcs_insert ON public.detected_dtcs
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY detected_dtcs_update ON public.detected_dtcs
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY detected_dtcs_delete ON public.detected_dtcs
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- dtc_clear_audits (IMMUTABLE: zero UPDATE/DELETE policies; requires technician/owner authority)
CREATE POLICY dtc_clear_audits_select ON public.dtc_clear_audits
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY dtc_clear_audits_insert ON public.dtc_clear_audits
  FOR INSERT TO authenticated
  WITH CHECK (
    authorized_by = (SELECT auth.uid())
    AND public.has_tenant_role(
      tenant_id,
      ARRAY[
        'owner'::public.tenant_role,
        'admin'::public.tenant_role,
        'master_tech'::public.tenant_role,
        'technician'::public.tenant_role
      ]
    )
  );

-- diagnostic_repair_wizards
CREATE POLICY wizards_select ON public.diagnostic_repair_wizards
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY wizards_insert ON public.diagnostic_repair_wizards
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY wizards_update ON public.diagnostic_repair_wizards
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY wizards_delete ON public.diagnostic_repair_wizards
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- wizard_steps
CREATE POLICY wizard_steps_select ON public.wizard_steps
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY wizard_steps_insert ON public.wizard_steps
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY wizard_steps_update ON public.wizard_steps
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY wizard_steps_delete ON public.wizard_steps
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- trip_blackboxes
CREATE POLICY trip_blackboxes_select ON public.trip_blackboxes
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY trip_blackboxes_insert ON public.trip_blackboxes
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY trip_blackboxes_update ON public.trip_blackboxes
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY trip_blackboxes_delete ON public.trip_blackboxes
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- telemetry_alerts
CREATE POLICY telemetry_alerts_select ON public.telemetry_alerts
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY telemetry_alerts_insert ON public.telemetry_alerts
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY telemetry_alerts_update ON public.telemetry_alerts
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY telemetry_alerts_delete ON public.telemetry_alerts
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- vehicle_manuals
CREATE POLICY vehicle_manuals_select ON public.vehicle_manuals
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY vehicle_manuals_insert ON public.vehicle_manuals
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY vehicle_manuals_update ON public.vehicle_manuals
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY vehicle_manuals_delete ON public.vehicle_manuals
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- manual_chunks
CREATE POLICY manual_chunks_select ON public.manual_chunks
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY manual_chunks_insert ON public.manual_chunks
  FOR INSERT TO authenticated
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY manual_chunks_update ON public.manual_chunks
  FOR UPDATE TO authenticated
  USING (public.is_tenant_member(tenant_id))
  WITH CHECK (public.is_tenant_member(tenant_id));

CREATE POLICY manual_chunks_delete ON public.manual_chunks
  FOR DELETE TO authenticated
  USING (public.has_tenant_role(tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]));

-- automotive_search_cache (shared anonymized cache; writes via service_role)
CREATE POLICY automotive_search_cache_select ON public.automotive_search_cache
  FOR SELECT TO authenticated
  USING (true);

-- audit_logs (IMMUTABLE: append-only per tenant)
CREATE POLICY audit_logs_select ON public.audit_logs
  FOR SELECT TO authenticated
  USING (public.is_tenant_member(tenant_id));

CREATE POLICY audit_logs_insert ON public.audit_logs
  FOR INSERT TO authenticated
  WITH CHECK (
    actor_id = (SELECT auth.uid())
    AND public.is_tenant_member(tenant_id)
  );

-- ----------------------------------------------------------------------------
-- 4. Private Storage Bucket RLS Policies (<tenant_id>/<vehicle_id>/<file>)
-- ----------------------------------------------------------------------------
CREATE POLICY vehicle_manuals_storage_select ON storage.objects
  FOR SELECT TO authenticated
  USING (
    bucket_id = 'vehicle-manuals'
    AND public.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1]))
  );

CREATE POLICY vehicle_manuals_storage_insert ON storage.objects
  FOR INSERT TO authenticated
  WITH CHECK (
    bucket_id = 'vehicle-manuals'
    AND public.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1]))
  );

CREATE POLICY vehicle_manuals_storage_update ON storage.objects
  FOR UPDATE TO authenticated
  USING (
    bucket_id = 'vehicle-manuals'
    AND public.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1]))
  )
  WITH CHECK (
    bucket_id = 'vehicle-manuals'
    AND public.is_tenant_member(public.try_parse_uuid((storage.foldername(name))[1]))
  );

CREATE POLICY vehicle_manuals_storage_delete ON storage.objects
  FOR DELETE TO authenticated
  USING (
    bucket_id = 'vehicle-manuals'
    AND public.has_tenant_role(
      public.try_parse_uuid((storage.foldername(name))[1]),
      ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role, 'master_tech'::public.tenant_role]
    )
  );
