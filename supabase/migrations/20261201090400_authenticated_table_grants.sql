-- ============================================================================
-- Migration 05: Explicit Role Privileges for PostgREST (Defense-in-Depth + RLS)
-- Project: obdAI Enterprise Multi-Tenant Platform
-- ============================================================================

GRANT USAGE ON SCHEMA public TO anon, authenticated, service_role;
GRANT USAGE ON SCHEMA extensions TO anon, authenticated, service_role;

-- Revoke any default anon access to public tables (Zero anonymous data exposure)
REVOKE ALL ON ALL TABLES IN SCHEMA public FROM anon;

-- Standard Multi-Tenant Operational Tables (governed by granular RLS policies)
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE
  public.tenants,
  public.profiles,
  public.tenant_members,
  public.scanner_adapters,
  public.vehicles,
  public.work_orders,
  public.scan_sessions,
  public.detected_dtcs,
  public.diagnostic_repair_wizards,
  public.wizard_steps,
  public.trip_blackboxes,
  public.telemetry_alerts,
  public.vehicle_manuals,
  public.manual_chunks
TO authenticated;

-- BYOK Metadata Table (INSERT/DELETE only through Vault SECURITY DEFINER RPCs)
GRANT SELECT, UPDATE ON TABLE public.tenant_ai_credentials TO authenticated;

-- Shared Read-Only Technical Caches (populated by server-side service_role)
GRANT SELECT ON TABLE
  public.powertrain_catalog,
  public.automotive_search_cache
TO authenticated;

-- Immutable Compliance & Safety Tables (Append-Only: ZERO UPDATE/DELETE even at GRANT level)
GRANT SELECT, INSERT ON TABLE
  public.dtc_clear_audits,
  public.audit_logs
TO authenticated;

-- Full backend administrative privileges for service_role
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO service_role;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO service_role;

-- Safe helper functions callable in queries
GRANT EXECUTE ON FUNCTION public.match_tenant_manual_chunks(uuid, uuid, extensions.vector, integer, double precision) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.try_parse_uuid(text) TO authenticated, service_role;
