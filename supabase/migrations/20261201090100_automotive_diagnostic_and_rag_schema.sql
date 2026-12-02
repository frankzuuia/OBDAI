-- ============================================================================
-- Migration 02: Multi-Tenant Automotive Diagnostics, Universal Scanners,
--               Mode 04 Clear Audit, 2-Phase Wizard, Blackbox & pgvector RAG
-- Project: obdAI Enterprise Multi-Tenant Platform
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Universal Scanner Adapters Registry (BLE Multi-UUID / SPP / Wi-Fi / USB)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.scanner_adapters (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  nickname text NOT NULL DEFAULT 'Escáner OBD-II',
  transport_kind public.scanner_transport_kind NOT NULL,
  hardware_address text NOT NULL,
  ble_service_uuid text,
  ble_rx_notify_uuid text,
  ble_tx_write_uuid text,
  chipset_family public.scanner_chipset_family NOT NULL DEFAULT 'unknown',
  firmware_id_raw text,
  supports_spaces_off boolean NOT NULL DEFAULT true,
  supports_headers boolean NOT NULL DEFAULT true,
  supports_long_frames boolean NOT NULL DEFAULT true,
  is_suspect_v21_clone boolean NOT NULL DEFAULT false,
  optimal_timeout_hex text NOT NULL DEFAULT '32',
  last_pin16_voltage numeric(4,2),
  verified_at timestamptz,
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_tenant_scanner_hw UNIQUE (tenant_id, transport_kind, hardware_address)
);

CREATE INDEX IF NOT EXISTS idx_scanner_adapters_tenant_id ON public.scanner_adapters(tenant_id);
CREATE INDEX IF NOT EXISTS idx_scanner_adapters_created_by ON public.scanner_adapters(created_by);

CREATE TRIGGER trg_scanner_adapters_updated_at
BEFORE UPDATE ON public.scanner_adapters
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

-- ----------------------------------------------------------------------------
-- 2. Shared Anonymized Powertrain Engineering Catalog (Zero PII / Serial Leak)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.powertrain_catalog (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  canonical_signature text NOT NULL UNIQUE,
  wmi_vds_descriptor text,
  make text NOT NULL,
  model text NOT NULL,
  model_year integer NOT NULL CHECK (model_year BETWEEN 1980 AND 2100),
  engine_code text,
  displacement_liters numeric(4,2) CHECK (displacement_liters > 0 AND displacement_liters <= 20),
  cylinders smallint CHECK (cylinders BETWEEN 1 AND 16),
  aspiration text NOT NULL DEFAULT 'naturally_aspirated'
    CHECK (aspiration IN ('naturally_aspirated', 'turbocharged', 'supercharged', 'twincharged', 'hybrid', 'electric')),
  ignition_type public.ignition_type NOT NULL DEFAULT 'spark_gasoline',
  has_smart_alternator_bms boolean NOT NULL DEFAULT false,
  has_mapped_thermostat boolean NOT NULL DEFAULT false,
  normal_ect_min_c numeric(5,1) NOT NULL DEFAULT 82.0,
  normal_ect_max_c numeric(5,1) NOT NULL DEFAULT 102.0,
  critical_ect_c numeric(5,1) NOT NULL DEFAULT 110.0,
  o2_upstream_sensor_type text NOT NULL DEFAULT 'narrowband_zirconia'
    CHECK (o2_upstream_sensor_type IN ('narrowband_zirconia', 'wideband_lambda', 'none')),
  oem_specs jsonb NOT NULL DEFAULT '{}'::jsonb,
  source_urls text[] NOT NULL DEFAULT '{}'::text[],
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_powertrain_catalog_wmi_vds ON public.powertrain_catalog(wmi_vds_descriptor);
CREATE INDEX IF NOT EXISTS idx_powertrain_catalog_make_model_year ON public.powertrain_catalog(make, model, model_year);

CREATE TRIGGER trg_powertrain_catalog_updated_at
BEFORE UPDATE ON public.powertrain_catalog
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

-- ----------------------------------------------------------------------------
-- 3. Multi-Tenant Vehicles (Private VIN 17-char per Workshop / Fleet / Driver)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.vehicles (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  powertrain_id uuid REFERENCES public.powertrain_catalog(id) ON DELETE SET NULL,
  vin text CHECK (vin IS NULL OR (char_length(vin) = 17 AND vin ~ '^[A-HJ-NPR-Z0-9]{17}$')),
  license_plate text,
  unit_alias text NOT NULL DEFAULT '',
  customer_name text,
  customer_phone text,
  make text NOT NULL,
  model text NOT NULL,
  model_year integer NOT NULL CHECK (model_year BETWEEN 1980 AND 2100),
  engine_code text,
  displacement_liters numeric(4,2) CHECK (displacement_liters IS NULL OR (displacement_liters > 0 AND displacement_liters <= 20)),
  ignition_type public.ignition_type NOT NULL DEFAULT 'spark_gasoline',
  detected_obd_protocol text,
  supported_pids_bitmap jsonb NOT NULL DEFAULT '{}'::jsonb,
  odometer_km numeric(10,1) CHECK (odometer_km IS NULL OR odometer_km >= 0),
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_tenant_vehicle_vin UNIQUE NULLS NOT DISTINCT (tenant_id, vin)
);

CREATE INDEX IF NOT EXISTS idx_vehicles_tenant_id ON public.vehicles(tenant_id);
CREATE INDEX IF NOT EXISTS idx_vehicles_powertrain_id ON public.vehicles(powertrain_id);
CREATE INDEX IF NOT EXISTS idx_vehicles_created_by ON public.vehicles(created_by);

CREATE TRIGGER trg_vehicles_updated_at
BEFORE UPDATE ON public.vehicles
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

-- ----------------------------------------------------------------------------
-- 4. Workshop / Fleet Work Orders
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.work_orders (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  assigned_tech_id uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  order_code text NOT NULL,
  status text NOT NULL DEFAULT 'open'
    CHECK (status IN ('open', 'diagnosing', 'in_repair', 'verifying', 'closed', 'cancelled')),
  reported_symptom text NOT NULL DEFAULT '',
  final_resolution text,
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_tenant_order_code UNIQUE (tenant_id, order_code)
);

CREATE INDEX IF NOT EXISTS idx_work_orders_tenant_id ON public.work_orders(tenant_id);
CREATE INDEX IF NOT EXISTS idx_work_orders_vehicle_id ON public.work_orders(vehicle_id);
CREATE INDEX IF NOT EXISTS idx_work_orders_assigned_tech_id ON public.work_orders(assigned_tech_id);
CREATE INDEX IF NOT EXISTS idx_work_orders_created_by ON public.work_orders(created_by);

CREATE TRIGGER trg_work_orders_updated_at
BEFORE UPDATE ON public.work_orders
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

-- ----------------------------------------------------------------------------
-- 5. OBD-II Scan Sessions (Modes 01-0A + Used Car Fraud Audit PID 31/Monitors)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.scan_sessions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  work_order_id uuid REFERENCES public.work_orders(id) ON DELETE SET NULL,
  scanner_adapter_id uuid REFERENCES public.scanner_adapters(id) ON DELETE SET NULL,
  performed_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  operating_regime public.engine_operating_regime NOT NULL DEFAULT 'koeo_switch_on',
  mil_check_engine_on boolean NOT NULL DEFAULT false,
  dtc_count_ecu_reported integer NOT NULL DEFAULT 0 CHECK (dtc_count_ecu_reported >= 0),
  pid_31_km_since_clear integer CHECK (pid_31_km_since_clear IS NULL OR pid_31_km_since_clear >= 0),
  pid_4d_minutes_mil_on integer CHECK (pid_4d_minutes_mil_on IS NULL OR pid_4d_minutes_mil_on >= 0),
  pid_4e_minutes_since_clear integer CHECK (pid_4e_minutes_since_clear IS NULL OR pid_4e_minutes_since_clear >= 0),
  pin16_battery_voltage numeric(4,2),
  ecu_module_voltage_pid42 numeric(4,2),
  readiness_monitors jsonb NOT NULL DEFAULT '{}'::jsonb,
  live_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb,
  derived_physics jsonb NOT NULL DEFAULT '{}'::jsonb,
  raw_ecu_headers_seen text[] NOT NULL DEFAULT '{}'::text[],
  ai_executive_summary text,
  scanned_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_scan_sessions_tenant_id ON public.scan_sessions(tenant_id);
CREATE INDEX IF NOT EXISTS idx_scan_sessions_vehicle_id ON public.scan_sessions(vehicle_id, scanned_at DESC);
CREATE INDEX IF NOT EXISTS idx_scan_sessions_work_order_id ON public.scan_sessions(work_order_id);
CREATE INDEX IF NOT EXISTS idx_scan_sessions_scanner_adapter_id ON public.scan_sessions(scanner_adapter_id);
CREATE INDEX IF NOT EXISTS idx_scan_sessions_performed_by ON public.scan_sessions(performed_by);

-- ----------------------------------------------------------------------------
-- 6. Divided Fault Codes (Activos 03 / Pendientes 07 / Permanentes 0A / Modo 06)
--    + Natural Language Modal Explanation Cache
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.detected_dtcs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  scan_session_id uuid NOT NULL REFERENCES public.scan_sessions(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  ecu_address text NOT NULL DEFAULT '7E8',
  ecu_module_name text NOT NULL DEFAULT 'ECM Motor',
  code text NOT NULL CHECK (char_length(btrim(code)) BETWEEN 3 AND 16),
  raw_hex text,
  category public.dtc_category NOT NULL,
  system_domain text NOT NULL DEFAULT 'powertrain'
    CHECK (system_domain IN ('powertrain', 'chassis', 'body', 'network', 'manufacturer_custom')),
  urgency public.urgency_level NOT NULL DEFAULT 'caution_service_soon',
  mode_02_freeze_frame jsonb NOT NULL DEFAULT '{}'::jsonb,
  mode_06_test_result jsonb,
  natural_explanation_modal jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_detected_dtcs_tenant_id ON public.detected_dtcs(tenant_id);
CREATE INDEX IF NOT EXISTS idx_detected_dtcs_scan_session_id ON public.detected_dtcs(scan_session_id);
CREATE INDEX IF NOT EXISTS idx_detected_dtcs_vehicle_category ON public.detected_dtcs(vehicle_id, category);

-- ----------------------------------------------------------------------------
-- 7. Auditable Fault Clearing Registry (Mode 04 / UDS 0x14 Safety Gate)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.dtc_clear_audits (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  pre_clear_scan_session_id uuid REFERENCES public.scan_sessions(id) ON DELETE SET NULL,
  post_clear_scan_session_id uuid REFERENCES public.scan_sessions(id) ON DELETE SET NULL,
  authorized_by uuid NOT NULL REFERENCES auth.users(id) ON DELETE RESTRICT,
  clear_protocol_command text NOT NULL CHECK (clear_protocol_command IN ('04', '14FFFFFF')),
  engine_rpm_at_clear numeric(7,1) NOT NULL CHECK (engine_rpm_at_clear = 0),
  ignition_koeo_verified boolean NOT NULL CHECK (ignition_koeo_verified = true),
  user_acknowledged_readiness_reset boolean NOT NULL CHECK (user_acknowledged_readiness_reset = true),
  pre_clear_snapshot jsonb NOT NULL,
  ecu_positive_response_raw text,
  permanent_dtcs_remaining text[] NOT NULL DEFAULT '{}'::text[],
  relatched_dtcs_immediately text[] NOT NULL DEFAULT '{}'::text[],
  cleared_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_dtc_clear_audits_tenant_id ON public.dtc_clear_audits(tenant_id);
CREATE INDEX IF NOT EXISTS idx_dtc_clear_audits_vehicle_id ON public.dtc_clear_audits(vehicle_id, cleared_at DESC);
CREATE INDEX IF NOT EXISTS idx_dtc_clear_audits_pre_scan ON public.dtc_clear_audits(pre_clear_scan_session_id);
CREATE INDEX IF NOT EXISTS idx_dtc_clear_audits_post_scan ON public.dtc_clear_audits(post_clear_scan_session_id);
CREATE INDEX IF NOT EXISTS idx_dtc_clear_audits_authorized_by ON public.dtc_clear_audits(authorized_by);

-- ----------------------------------------------------------------------------
-- 8. Interactive 2-Phase Diagnostic & Repair Wizard (Touch + Hands-Free Voice)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.diagnostic_repair_wizards (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  detected_dtc_id uuid REFERENCES public.detected_dtcs(id) ON DELETE SET NULL,
  work_order_id uuid REFERENCES public.work_orders(id) ON DELETE SET NULL,
  created_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  dtc_code text NOT NULL,
  current_phase public.wizard_phase NOT NULL DEFAULT 'phase_1_diagnosis',
  current_step_order integer NOT NULL DEFAULT 1 CHECK (current_step_order >= 1),
  confirmed_root_cause text,
  safety_precautions text[] NOT NULL DEFAULT '{}'::text[],
  required_tools text[] NOT NULL DEFAULT '{}'::text[],
  optional_reference_videos jsonb NOT NULL DEFAULT '[]'::jsonb,
  ai_provider_used public.ai_provider_kind,
  ai_model_used text,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_wizards_tenant_id ON public.diagnostic_repair_wizards(tenant_id);
CREATE INDEX IF NOT EXISTS idx_wizards_vehicle_id ON public.diagnostic_repair_wizards(vehicle_id);
CREATE INDEX IF NOT EXISTS idx_wizards_detected_dtc_id ON public.diagnostic_repair_wizards(detected_dtc_id);
CREATE INDEX IF NOT EXISTS idx_wizards_work_order_id ON public.diagnostic_repair_wizards(work_order_id);
CREATE INDEX IF NOT EXISTS idx_wizards_created_by ON public.diagnostic_repair_wizards(created_by);

CREATE TRIGGER trg_wizards_updated_at
BEFORE UPDATE ON public.diagnostic_repair_wizards
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

CREATE TABLE IF NOT EXISTS public.wizard_steps (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  wizard_id uuid NOT NULL REFERENCES public.diagnostic_repair_wizards(id) ON DELETE CASCADE,
  phase public.wizard_phase NOT NULL CHECK (phase IN ('phase_1_diagnosis', 'phase_2_repair')),
  step_order integer NOT NULL CHECK (step_order >= 1),
  title text NOT NULL,
  instruction_natural text NOT NULL,
  voice_tts_script text NOT NULL,
  safety_warning text,
  expected_sensor_check jsonb,
  observed_telemetry_result jsonb,
  user_observation_notes text,
  completed_via text CHECK (completed_via IS NULL OR completed_via IN ('touch', 'voice', 'auto_telemetry')),
  is_completed boolean NOT NULL DEFAULT false,
  completed_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_wizard_phase_step UNIQUE (wizard_id, phase, step_order)
);

CREATE INDEX IF NOT EXISTS idx_wizard_steps_tenant_id ON public.wizard_steps(tenant_id);
CREATE INDEX IF NOT EXISTS idx_wizard_steps_wizard_id ON public.wizard_steps(wizard_id, phase, step_order);

-- ----------------------------------------------------------------------------
-- 9. Continuous Trip Blackboxes & Physics-Validated Telemetry Alerts
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.trip_blackboxes (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  driver_id uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  started_at timestamptz NOT NULL,
  ended_at timestamptz,
  duration_seconds integer CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
  distance_km numeric(8,2) CHECK (distance_km IS NULL OR distance_km >= 0),
  stats_summary jsonb NOT NULL DEFAULT '{}'::jsonb,
  offline_synced boolean NOT NULL DEFAULT true,
  ai_trip_narrative text,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_trip_blackboxes_tenant_id ON public.trip_blackboxes(tenant_id);
CREATE INDEX IF NOT EXISTS idx_trip_blackboxes_vehicle_id ON public.trip_blackboxes(vehicle_id, started_at DESC);
CREATE INDEX IF NOT EXISTS idx_trip_blackboxes_driver_id ON public.trip_blackboxes(driver_id);

CREATE TABLE IF NOT EXISTS public.telemetry_alerts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid NOT NULL REFERENCES public.vehicles(id) ON DELETE CASCADE,
  trip_id uuid REFERENCES public.trip_blackboxes(id) ON DELETE SET NULL,
  urgency public.urgency_level NOT NULL,
  alert_code text NOT NULL,
  operating_regime_at_trigger public.engine_operating_regime NOT NULL,
  persistence_seconds integer NOT NULL CHECK (persistence_seconds >= 0),
  physics_evidence jsonb NOT NULL,
  spoken_message text NOT NULL,
  acknowledged_at timestamptz,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_telemetry_alerts_tenant_id ON public.telemetry_alerts(tenant_id);
CREATE INDEX IF NOT EXISTS idx_telemetry_alerts_vehicle_id ON public.telemetry_alerts(vehicle_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_telemetry_alerts_trip_id ON public.telemetry_alerts(trip_id);

-- ----------------------------------------------------------------------------
-- 10. Vehicle PDF Manuals & pgvector RAG Chunks + Hybrid Semantic/Lexical RPC
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.vehicle_manuals (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  vehicle_id uuid REFERENCES public.vehicles(id) ON DELETE CASCADE,
  powertrain_id uuid REFERENCES public.powertrain_catalog(id) ON DELETE SET NULL,
  manual_kind text NOT NULL DEFAULT 'service_workshop_manual'
    CHECK (manual_kind IN ('owner_manual', 'service_workshop_manual', 'wiring_diagram', 'tsb_bulletin')),
  title text NOT NULL,
  storage_object_path text NOT NULL UNIQUE,
  page_count integer CHECK (page_count IS NULL OR page_count >= 1),
  indexing_status text NOT NULL DEFAULT 'pending'
    CHECK (indexing_status IN ('pending', 'indexing', 'ready', 'failed')),
  uploaded_by uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  updated_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_vehicle_manuals_tenant_id ON public.vehicle_manuals(tenant_id);
CREATE INDEX IF NOT EXISTS idx_vehicle_manuals_vehicle_id ON public.vehicle_manuals(vehicle_id);
CREATE INDEX IF NOT EXISTS idx_vehicle_manuals_powertrain_id ON public.vehicle_manuals(powertrain_id);
CREATE INDEX IF NOT EXISTS idx_vehicle_manuals_uploaded_by ON public.vehicle_manuals(uploaded_by);

CREATE TRIGGER trg_vehicle_manuals_updated_at
BEFORE UPDATE ON public.vehicle_manuals
FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

CREATE TABLE IF NOT EXISTS public.manual_chunks (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  manual_id uuid NOT NULL REFERENCES public.vehicle_manuals(id) ON DELETE CASCADE,
  vehicle_id uuid REFERENCES public.vehicles(id) ON DELETE CASCADE,
  chunk_index integer NOT NULL CHECK (chunk_index >= 0),
  page_number integer CHECK (page_number IS NULL OR page_number >= 1),
  section_heading text,
  content text NOT NULL,
  embedding extensions.vector(1536),
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now()),
  CONSTRAINT uq_manual_chunk_index UNIQUE (manual_id, chunk_index)
);

CREATE INDEX IF NOT EXISTS idx_manual_chunks_tenant_id ON public.manual_chunks(tenant_id);
CREATE INDEX IF NOT EXISTS idx_manual_chunks_manual_id ON public.manual_chunks(manual_id);
CREATE INDEX IF NOT EXISTS idx_manual_chunks_vehicle_id ON public.manual_chunks(vehicle_id);
CREATE INDEX IF NOT EXISTS idx_manual_chunks_embedding_hnsw
  ON public.manual_chunks USING hnsw (embedding extensions.vector_cosine_ops);
CREATE INDEX IF NOT EXISTS idx_manual_chunks_content_trgm
  ON public.manual_chunks USING gin (content extensions.gin_trgm_ops);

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
  IF NOT public.is_tenant_member(p_tenant_id) THEN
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

-- ----------------------------------------------------------------------------
-- 11. Shared Automotive Web Search Cache (SerpApi 250/mo -> Serper.dev Ready)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.automotive_search_cache (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  cache_key_hash text NOT NULL UNIQUE,
  provider public.ai_provider_kind NOT NULL CHECK (provider IN ('serpapi', 'serper', 'tavily')),
  search_engine text NOT NULL DEFAULT 'google' CHECK (search_engine IN ('google', 'google_pdf', 'youtube')),
  canonical_powertrain_sig text,
  dtc_code text,
  normalized_query text NOT NULL,
  results_payload jsonb NOT NULL DEFAULT '[]'::jsonb,
  hit_count integer NOT NULL DEFAULT 0 CHECK (hit_count >= 0),
  expires_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_search_cache_powertrain_dtc
  ON public.automotive_search_cache(canonical_powertrain_sig, dtc_code);
CREATE INDEX IF NOT EXISTS idx_search_cache_expires_at
  ON public.automotive_search_cache(expires_at);

-- ----------------------------------------------------------------------------
-- 12. Enterprise Multi-Tenant Audit Logs & Private Storage Bucket
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.audit_logs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id uuid NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  actor_id uuid REFERENCES auth.users(id) ON DELETE SET NULL,
  action text NOT NULL,
  entity_type text NOT NULL,
  entity_id uuid,
  metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT timezone('utc', now())
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_tenant_id ON public.audit_logs(tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_logs_actor_id ON public.audit_logs(actor_id);

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
  'vehicle-manuals',
  'vehicle-manuals',
  false,
  52428800,
  ARRAY['application/pdf', 'image/jpeg', 'image/png', 'image/webp']
)
ON CONFLICT (id) DO UPDATE
SET public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;
