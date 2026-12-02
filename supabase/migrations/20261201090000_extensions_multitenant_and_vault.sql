-- ============================================================================
-- Migration 01: Extensions, Domain Types, Multi-Tenant Core & Supabase Vault
-- Project: obdAI Enterprise Multi-Tenant Platform
-- ============================================================================

CREATE SCHEMA IF NOT EXISTS extensions;

CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA extensions;
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA extensions;
CREATE EXTENSION IF NOT EXISTS moddatetime WITH SCHEMA extensions;

-- ----------------------------------------------------------------------------
-- 1. Domain Enumerations
-- ----------------------------------------------------------------------------
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'tenant_type') THEN
    CREATE TYPE public.tenant_type AS ENUM ('personal', 'workshop', 'fleet');
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'tenant_role') THEN
    CREATE TYPE public.tenant_role AS ENUM ('owner', 'admin', 'master_tech', 'technician', 'driver');
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'ai_provider_kind') THEN
    CREATE TYPE public.ai_provider_kind AS ENUM (
      'gemini',
      'claude',
      'openai',
      'deepseek',
      'qwen',
      'minimax',
      'openrouter',
      'serpapi',
      'serper',
      'tavily'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'scanner_transport_kind') THEN
    CREATE TYPE public.scanner_transport_kind AS ENUM (
      'bluetooth_classic_spp',
      'ble_gatt',
      'wifi_tcp',
      'usb_otg'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'scanner_chipset_family') THEN
    CREATE TYPE public.scanner_chipset_family AS ENUM (
      'elm327_genuine',
      'elm327_v15_compat',
      'elm327_v21_clone',
      'stn1110_stn2120',
      'mic3322_vlinker',
      'unknown'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'ignition_type') THEN
    CREATE TYPE public.ignition_type AS ENUM (
      'spark_gasoline',
      'compression_diesel',
      'hybrid',
      'electric'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'engine_operating_regime') THEN
    CREATE TYPE public.engine_operating_regime AS ENUM (
      'koeo_switch_on',
      'cranking',
      'cold_open_loop',
      'closed_loop_idle',
      'closed_loop_cruise',
      'wot_enrichment',
      'dfco_coasting'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'dtc_category') THEN
    CREATE TYPE public.dtc_category AS ENUM (
      'mode_03_active',
      'mode_07_pending',
      'mode_0a_permanent',
      'mode_06_monitor',
      'uds_0x19_extended'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'urgency_level') THEN
    CREATE TYPE public.urgency_level AS ENUM (
      'safe_monitor',
      'caution_service_soon',
      'high_limit_load',
      'critical_stop_now'
    );
  END IF;

  IF NOT EXISTS (SELECT 1 FROM pg_type WHERE typname = 'wizard_phase') THEN
    CREATE TYPE public.wizard_phase AS ENUM (
      'phase_1_diagnosis',
      'phase_2_repair',
      'completed_verified',
      'escalated_workshop'
    );
  END IF;
END
$$;

-- ----------------------------------------------------------------------------
-- 2. Timestamp Trigger Helper (search_path hardened)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.touch_updated_at()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  NEW.updated_at = timezone('utc', now());
  RETURN NEW;
END;
$$;

-- ----------------------------------------------------------------------------
-- 3. Multi-Tenant Core Tables: tenants, profiles, tenant_members
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.tenants (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  name text NOT NULL CHECK (char_length(btrim(name)) BETWEEN 2 AND 120),
  slug text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9][a-z0-9\-]{1,62}[a-z0-9]$'),
  tenant_type public.tenant_type NOT NULL DEFAULT 'personal',
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  settings jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_tenants_created_by ON public.tenants(created_by);

CREATE TRIGGER trg_tenants_updated_at
BEFORE UPDATE ON public.tenants
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

CREATE TABLE IF NOT EXISTS public.profiles (
  id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  full_name text NOT NULL DEFAULT '',
  preferred_locale text NOT NULL DEFAULT 'es-MX',
  voice_wake_mode text NOT NULL DEFAULT 'wake_word' CHECK (voice_wake_mode IN ('wake_word', 'open_call', 'push_to_talk')),
  default_tenant_id uuid REFERENCES public.tenants(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_profiles_default_tenant_id ON public.profiles(default_tenant_id);

CREATE TRIGGER trg_profiles_updated_at
BEFORE UPDATE ON public.profiles
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

CREATE TABLE IF NOT EXISTS public.tenant_members (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  role public.tenant_role NOT NULL DEFAULT 'driver',
  is_active boolean NOT NULL DEFAULT true,
  invited_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_tenant_member UNIQUE (tenant_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_tenant_members_tenant_id ON public.tenant_members(tenant_id);
CREATE INDEX IF NOT EXISTS idx_tenant_members_user_id ON public.tenant_members(user_id);
CREATE INDEX IF NOT EXISTS idx_tenant_members_invited_by ON public.tenant_members(invited_by);

CREATE TRIGGER trg_tenant_members_updated_at
BEFORE UPDATE ON public.tenant_members
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

-- ----------------------------------------------------------------------------
-- 4. Multi-Tenant RBAC Helper Functions (Indexed & Search-Path Hardened)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.is_tenant_member(p_tenant_id uuid)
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

CREATE OR REPLACE FUNCTION public.has_tenant_role(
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

-- ----------------------------------------------------------------------------
-- 5. Zero-Manual-Process Auto-Provisioning on Signup (auth.users -> tenant)
-- ----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.handle_new_auth_user()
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

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.handle_new_auth_user();

-- ----------------------------------------------------------------------------
-- 6. Encrypted BYOK Credentials Metadata + Supabase Vault RPCs (Zero Plaintext)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.tenant_ai_credentials (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  provider public.ai_provider_kind NOT NULL,
  label text NOT NULL DEFAULT '',
  default_model text,
  key_hint_last4 text NOT NULL CHECK (char_length(key_hint_last4) = 4),
  vault_secret_id uuid NOT NULL UNIQUE,
  capabilities jsonb NOT NULL DEFAULT '{"tool_calling": true, "vision": false, "realtime_voice": false}'::jsonb,
  is_enabled boolean NOT NULL DEFAULT true,
  updated_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_tenant_provider UNIQUE (tenant_id, provider)
);

CREATE INDEX IF NOT EXISTS idx_tenant_ai_credentials_tenant_id ON public.tenant_ai_credentials(tenant_id);
CREATE INDEX IF NOT EXISTS idx_tenant_ai_credentials_updated_by ON public.tenant_ai_credentials(updated_by);

CREATE TRIGGER trg_tenant_ai_credentials_updated_at
BEFORE UPDATE ON public.tenant_ai_credentials
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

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
  IF NOT public.has_tenant_role(p_tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]) THEN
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
  IF NOT public.has_tenant_role(p_tenant_id, ARRAY['owner'::public.tenant_role, 'admin'::public.tenant_role]) THEN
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

CREATE OR REPLACE FUNCTION public.get_tenant_ai_secret_for_orchestrator(
  p_tenant_id uuid,
  p_provider public.ai_provider_kind
)
RETURNS TABLE (
  provider public.ai_provider_kind,
  default_model text,
  decrypted_api_key text,
  capabilities jsonb
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  RETURN QUERY
  SELECT
    c.provider,
    c.default_model,
    ds.decrypted_secret,
    c.capabilities
  FROM public.tenant_ai_credentials c
  JOIN vault.decrypted_secrets ds ON ds.id = c.vault_secret_id
  WHERE c.tenant_id = p_tenant_id
    AND c.provider = p_provider
    AND c.is_enabled = true;
END;
$$;

REVOKE ALL ON FUNCTION public.get_tenant_ai_secret_for_orchestrator(uuid, public.ai_provider_kind) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.get_tenant_ai_secret_for_orchestrator(uuid, public.ai_provider_kind) TO service_role;
GRANT EXECUTE ON FUNCTION public.upsert_tenant_ai_credential(uuid, public.ai_provider_kind, text, text, text, jsonb) TO authenticated;
GRANT EXECUTE ON FUNCTION public.delete_tenant_ai_credential(uuid, public.ai_provider_kind) TO authenticated;
