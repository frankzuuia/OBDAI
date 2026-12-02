export type Json =
  | string
  | number
  | boolean
  | null
  | { [key: string]: Json | undefined }
  | Json[]

export type Database = {
  // Allows to automatically instantiate createClient with right options
  // instead of createClient<Database, { PostgrestVersion: 'XX' }>(URL, KEY)
  __InternalSupabase: {
    PostgrestVersion: "17.1"
  }
  public: {
    Tables: {
      audit_logs: {
        Row: {
          action: string
          actor_id: string | null
          created_at: string
          entity_id: string | null
          entity_type: string
          id: string
          metadata: NonNullable<Json>
          tenant_id: string
        }
        ComputedFields: never
        Insert: {
          action: string
          actor_id?: string | null
          created_at?: string
          entity_id?: string | null
          entity_type: string
          id?: string
          metadata?: NonNullable<Json>
          tenant_id: string
        }
        Update: {
          action?: string
          actor_id?: string | null
          created_at?: string
          entity_id?: string | null
          entity_type?: string
          id?: string
          metadata?: NonNullable<Json>
          tenant_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "audit_logs_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      automotive_search_cache: {
        Row: {
          cache_key_hash: string
          canonical_powertrain_sig: string | null
          created_at: string
          dtc_code: string | null
          expires_at: string
          hit_count: number
          id: string
          normalized_query: string
          provider: Database["public"]["Enums"]["ai_provider_kind"]
          results_payload: NonNullable<Json>
          search_engine: string
        }
        ComputedFields: never
        Insert: {
          cache_key_hash: string
          canonical_powertrain_sig?: string | null
          created_at?: string
          dtc_code?: string | null
          expires_at: string
          hit_count?: number
          id?: string
          normalized_query: string
          provider: Database["public"]["Enums"]["ai_provider_kind"]
          results_payload?: NonNullable<Json>
          search_engine?: string
        }
        Update: {
          cache_key_hash?: string
          canonical_powertrain_sig?: string | null
          created_at?: string
          dtc_code?: string | null
          expires_at?: string
          hit_count?: number
          id?: string
          normalized_query?: string
          provider?: Database["public"]["Enums"]["ai_provider_kind"]
          results_payload?: NonNullable<Json>
          search_engine?: string
        }
        Relationships: []
      }
      detected_dtcs: {
        Row: {
          category: Database["public"]["Enums"]["dtc_category"]
          code: string
          created_at: string
          ecu_address: string
          ecu_module_name: string
          id: string
          mode_02_freeze_frame: NonNullable<Json>
          mode_06_test_result: Json | null
          natural_explanation_modal: NonNullable<Json>
          raw_hex: string | null
          scan_session_id: string
          system_domain: string
          tenant_id: string
          urgency: Database["public"]["Enums"]["urgency_level"]
          vehicle_id: string
        }
        ComputedFields: never
        Insert: {
          category: Database["public"]["Enums"]["dtc_category"]
          code: string
          created_at?: string
          ecu_address?: string
          ecu_module_name?: string
          id?: string
          mode_02_freeze_frame?: NonNullable<Json>
          mode_06_test_result?: Json | null
          natural_explanation_modal?: NonNullable<Json>
          raw_hex?: string | null
          scan_session_id: string
          system_domain?: string
          tenant_id: string
          urgency?: Database["public"]["Enums"]["urgency_level"]
          vehicle_id: string
        }
        Update: {
          category?: Database["public"]["Enums"]["dtc_category"]
          code?: string
          created_at?: string
          ecu_address?: string
          ecu_module_name?: string
          id?: string
          mode_02_freeze_frame?: NonNullable<Json>
          mode_06_test_result?: Json | null
          natural_explanation_modal?: NonNullable<Json>
          raw_hex?: string | null
          scan_session_id?: string
          system_domain?: string
          tenant_id?: string
          urgency?: Database["public"]["Enums"]["urgency_level"]
          vehicle_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "detected_dtcs_scan_session_id_fkey"
            columns: ["scan_session_id"]
            isOneToOne: false
            referencedRelation: "scan_sessions"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "detected_dtcs_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "detected_dtcs_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      diagnostic_repair_wizards: {
        Row: {
          ai_model_used: string | null
          ai_provider_used:
            | Database["public"]["Enums"]["ai_provider_kind"]
            | null
          confirmed_root_cause: string | null
          created_at: string
          created_by: string | null
          current_phase: Database["public"]["Enums"]["wizard_phase"]
          current_step_order: number
          detected_dtc_id: string | null
          dtc_code: string
          id: string
          optional_reference_videos: NonNullable<Json>
          required_tools: string[]
          safety_precautions: string[]
          tenant_id: string
          updated_at: string
          vehicle_id: string
          work_order_id: string | null
        }
        ComputedFields: never
        Insert: {
          ai_model_used?: string | null
          ai_provider_used?:
            | Database["public"]["Enums"]["ai_provider_kind"]
            | null
          confirmed_root_cause?: string | null
          created_at?: string
          created_by?: string | null
          current_phase?: Database["public"]["Enums"]["wizard_phase"]
          current_step_order?: number
          detected_dtc_id?: string | null
          dtc_code: string
          id?: string
          optional_reference_videos?: NonNullable<Json>
          required_tools?: string[]
          safety_precautions?: string[]
          tenant_id: string
          updated_at?: string
          vehicle_id: string
          work_order_id?: string | null
        }
        Update: {
          ai_model_used?: string | null
          ai_provider_used?:
            | Database["public"]["Enums"]["ai_provider_kind"]
            | null
          confirmed_root_cause?: string | null
          created_at?: string
          created_by?: string | null
          current_phase?: Database["public"]["Enums"]["wizard_phase"]
          current_step_order?: number
          detected_dtc_id?: string | null
          dtc_code?: string
          id?: string
          optional_reference_videos?: NonNullable<Json>
          required_tools?: string[]
          safety_precautions?: string[]
          tenant_id?: string
          updated_at?: string
          vehicle_id?: string
          work_order_id?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "diagnostic_repair_wizards_detected_dtc_id_fkey"
            columns: ["detected_dtc_id"]
            isOneToOne: false
            referencedRelation: "detected_dtcs"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "diagnostic_repair_wizards_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "diagnostic_repair_wizards_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "diagnostic_repair_wizards_work_order_id_fkey"
            columns: ["work_order_id"]
            isOneToOne: false
            referencedRelation: "work_orders"
            referencedColumns: ["id"]
          },
        ]
      }
      dtc_clear_audits: {
        Row: {
          authorized_by: string
          clear_protocol_command: string
          cleared_at: string
          ecu_positive_response_raw: string | null
          engine_rpm_at_clear: number
          id: string
          ignition_koeo_verified: boolean
          permanent_dtcs_remaining: string[]
          post_clear_scan_session_id: string | null
          pre_clear_scan_session_id: string | null
          pre_clear_snapshot: NonNullable<Json>
          relatched_dtcs_immediately: string[]
          tenant_id: string
          user_acknowledged_readiness_reset: boolean
          vehicle_id: string
        }
        ComputedFields: never
        Insert: {
          authorized_by: string
          clear_protocol_command: string
          cleared_at?: string
          ecu_positive_response_raw?: string | null
          engine_rpm_at_clear: number
          id?: string
          ignition_koeo_verified: boolean
          permanent_dtcs_remaining?: string[]
          post_clear_scan_session_id?: string | null
          pre_clear_scan_session_id?: string | null
          pre_clear_snapshot: NonNullable<Json>
          relatched_dtcs_immediately?: string[]
          tenant_id: string
          user_acknowledged_readiness_reset: boolean
          vehicle_id: string
        }
        Update: {
          authorized_by?: string
          clear_protocol_command?: string
          cleared_at?: string
          ecu_positive_response_raw?: string | null
          engine_rpm_at_clear?: number
          id?: string
          ignition_koeo_verified?: boolean
          permanent_dtcs_remaining?: string[]
          post_clear_scan_session_id?: string | null
          pre_clear_scan_session_id?: string | null
          pre_clear_snapshot?: NonNullable<Json>
          relatched_dtcs_immediately?: string[]
          tenant_id?: string
          user_acknowledged_readiness_reset?: boolean
          vehicle_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "dtc_clear_audits_post_clear_scan_session_id_fkey"
            columns: ["post_clear_scan_session_id"]
            isOneToOne: false
            referencedRelation: "scan_sessions"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "dtc_clear_audits_pre_clear_scan_session_id_fkey"
            columns: ["pre_clear_scan_session_id"]
            isOneToOne: false
            referencedRelation: "scan_sessions"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "dtc_clear_audits_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "dtc_clear_audits_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      manual_chunks: {
        Row: {
          chunk_index: number
          content: string
          created_at: string
          embedding: string | null
          id: string
          manual_id: string
          page_number: number | null
          section_heading: string | null
          tenant_id: string
          vehicle_id: string | null
        }
        ComputedFields: never
        Insert: {
          chunk_index: number
          content: string
          created_at?: string
          embedding?: string | null
          id?: string
          manual_id: string
          page_number?: number | null
          section_heading?: string | null
          tenant_id: string
          vehicle_id?: string | null
        }
        Update: {
          chunk_index?: number
          content?: string
          created_at?: string
          embedding?: string | null
          id?: string
          manual_id?: string
          page_number?: number | null
          section_heading?: string | null
          tenant_id?: string
          vehicle_id?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "manual_chunks_manual_id_fkey"
            columns: ["manual_id"]
            isOneToOne: false
            referencedRelation: "vehicle_manuals"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "manual_chunks_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "manual_chunks_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      powertrain_catalog: {
        Row: {
          aspiration: string
          canonical_signature: string
          created_at: string
          critical_ect_c: number
          cylinders: number | null
          displacement_liters: number | null
          engine_code: string | null
          has_mapped_thermostat: boolean
          has_smart_alternator_bms: boolean
          id: string
          ignition_type: Database["public"]["Enums"]["ignition_type"]
          make: string
          model: string
          model_year: number
          normal_ect_max_c: number
          normal_ect_min_c: number
          o2_upstream_sensor_type: string
          oem_specs: NonNullable<Json>
          source_urls: string[]
          updated_at: string
          wmi_vds_descriptor: string | null
        }
        ComputedFields: never
        Insert: {
          aspiration?: string
          canonical_signature: string
          created_at?: string
          critical_ect_c?: number
          cylinders?: number | null
          displacement_liters?: number | null
          engine_code?: string | null
          has_mapped_thermostat?: boolean
          has_smart_alternator_bms?: boolean
          id?: string
          ignition_type?: Database["public"]["Enums"]["ignition_type"]
          make: string
          model: string
          model_year: number
          normal_ect_max_c?: number
          normal_ect_min_c?: number
          o2_upstream_sensor_type?: string
          oem_specs?: NonNullable<Json>
          source_urls?: string[]
          updated_at?: string
          wmi_vds_descriptor?: string | null
        }
        Update: {
          aspiration?: string
          canonical_signature?: string
          created_at?: string
          critical_ect_c?: number
          cylinders?: number | null
          displacement_liters?: number | null
          engine_code?: string | null
          has_mapped_thermostat?: boolean
          has_smart_alternator_bms?: boolean
          id?: string
          ignition_type?: Database["public"]["Enums"]["ignition_type"]
          make?: string
          model?: string
          model_year?: number
          normal_ect_max_c?: number
          normal_ect_min_c?: number
          o2_upstream_sensor_type?: string
          oem_specs?: NonNullable<Json>
          source_urls?: string[]
          updated_at?: string
          wmi_vds_descriptor?: string | null
        }
        Relationships: []
      }
      profiles: {
        Row: {
          created_at: string
          default_tenant_id: string | null
          full_name: string
          id: string
          preferred_locale: string
          updated_at: string
          voice_wake_mode: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          default_tenant_id?: string | null
          full_name?: string
          id: string
          preferred_locale?: string
          updated_at?: string
          voice_wake_mode?: string
        }
        Update: {
          created_at?: string
          default_tenant_id?: string | null
          full_name?: string
          id?: string
          preferred_locale?: string
          updated_at?: string
          voice_wake_mode?: string
        }
        Relationships: [
          {
            foreignKeyName: "profiles_default_tenant_id_fkey"
            columns: ["default_tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      scan_sessions: {
        Row: {
          ai_executive_summary: string | null
          derived_physics: NonNullable<Json>
          dtc_count_ecu_reported: number
          ecu_module_voltage_pid42: number | null
          id: string
          live_snapshot: NonNullable<Json>
          mil_check_engine_on: boolean
          operating_regime: Database["public"]["Enums"]["engine_operating_regime"]
          performed_by: string | null
          pid_31_km_since_clear: number | null
          pid_4d_minutes_mil_on: number | null
          pid_4e_minutes_since_clear: number | null
          pin16_battery_voltage: number | null
          raw_ecu_headers_seen: string[]
          readiness_monitors: NonNullable<Json>
          scanned_at: string
          scanner_adapter_id: string | null
          tenant_id: string
          vehicle_id: string
          work_order_id: string | null
        }
        ComputedFields: never
        Insert: {
          ai_executive_summary?: string | null
          derived_physics?: NonNullable<Json>
          dtc_count_ecu_reported?: number
          ecu_module_voltage_pid42?: number | null
          id?: string
          live_snapshot?: NonNullable<Json>
          mil_check_engine_on?: boolean
          operating_regime?: Database["public"]["Enums"]["engine_operating_regime"]
          performed_by?: string | null
          pid_31_km_since_clear?: number | null
          pid_4d_minutes_mil_on?: number | null
          pid_4e_minutes_since_clear?: number | null
          pin16_battery_voltage?: number | null
          raw_ecu_headers_seen?: string[]
          readiness_monitors?: NonNullable<Json>
          scanned_at?: string
          scanner_adapter_id?: string | null
          tenant_id: string
          vehicle_id: string
          work_order_id?: string | null
        }
        Update: {
          ai_executive_summary?: string | null
          derived_physics?: NonNullable<Json>
          dtc_count_ecu_reported?: number
          ecu_module_voltage_pid42?: number | null
          id?: string
          live_snapshot?: NonNullable<Json>
          mil_check_engine_on?: boolean
          operating_regime?: Database["public"]["Enums"]["engine_operating_regime"]
          performed_by?: string | null
          pid_31_km_since_clear?: number | null
          pid_4d_minutes_mil_on?: number | null
          pid_4e_minutes_since_clear?: number | null
          pin16_battery_voltage?: number | null
          raw_ecu_headers_seen?: string[]
          readiness_monitors?: NonNullable<Json>
          scanned_at?: string
          scanner_adapter_id?: string | null
          tenant_id?: string
          vehicle_id?: string
          work_order_id?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "scan_sessions_scanner_adapter_id_fkey"
            columns: ["scanner_adapter_id"]
            isOneToOne: false
            referencedRelation: "scanner_adapters"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "scan_sessions_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "scan_sessions_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "scan_sessions_work_order_id_fkey"
            columns: ["work_order_id"]
            isOneToOne: false
            referencedRelation: "work_orders"
            referencedColumns: ["id"]
          },
        ]
      }
      scanner_adapters: {
        Row: {
          ble_rx_notify_uuid: string | null
          ble_service_uuid: string | null
          ble_tx_write_uuid: string | null
          chipset_family: Database["public"]["Enums"]["scanner_chipset_family"]
          created_at: string
          created_by: string | null
          firmware_id_raw: string | null
          hardware_address: string
          id: string
          is_suspect_v21_clone: boolean
          last_pin16_voltage: number | null
          nickname: string
          optimal_timeout_hex: string
          supports_headers: boolean
          supports_long_frames: boolean
          supports_spaces_off: boolean
          tenant_id: string
          transport_kind: Database["public"]["Enums"]["scanner_transport_kind"]
          updated_at: string
          verified_at: string | null
        }
        ComputedFields: never
        Insert: {
          ble_rx_notify_uuid?: string | null
          ble_service_uuid?: string | null
          ble_tx_write_uuid?: string | null
          chipset_family?: Database["public"]["Enums"]["scanner_chipset_family"]
          created_at?: string
          created_by?: string | null
          firmware_id_raw?: string | null
          hardware_address: string
          id?: string
          is_suspect_v21_clone?: boolean
          last_pin16_voltage?: number | null
          nickname?: string
          optimal_timeout_hex?: string
          supports_headers?: boolean
          supports_long_frames?: boolean
          supports_spaces_off?: boolean
          tenant_id: string
          transport_kind: Database["public"]["Enums"]["scanner_transport_kind"]
          updated_at?: string
          verified_at?: string | null
        }
        Update: {
          ble_rx_notify_uuid?: string | null
          ble_service_uuid?: string | null
          ble_tx_write_uuid?: string | null
          chipset_family?: Database["public"]["Enums"]["scanner_chipset_family"]
          created_at?: string
          created_by?: string | null
          firmware_id_raw?: string | null
          hardware_address?: string
          id?: string
          is_suspect_v21_clone?: boolean
          last_pin16_voltage?: number | null
          nickname?: string
          optimal_timeout_hex?: string
          supports_headers?: boolean
          supports_long_frames?: boolean
          supports_spaces_off?: boolean
          tenant_id?: string
          transport_kind?: Database["public"]["Enums"]["scanner_transport_kind"]
          updated_at?: string
          verified_at?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "scanner_adapters_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      telemetry_alerts: {
        Row: {
          acknowledged_at: string | null
          alert_code: string
          created_at: string
          id: string
          operating_regime_at_trigger: Database["public"]["Enums"]["engine_operating_regime"]
          persistence_seconds: number
          physics_evidence: NonNullable<Json>
          spoken_message: string
          tenant_id: string
          trip_id: string | null
          urgency: Database["public"]["Enums"]["urgency_level"]
          vehicle_id: string
        }
        ComputedFields: never
        Insert: {
          acknowledged_at?: string | null
          alert_code: string
          created_at?: string
          id?: string
          operating_regime_at_trigger: Database["public"]["Enums"]["engine_operating_regime"]
          persistence_seconds: number
          physics_evidence: NonNullable<Json>
          spoken_message: string
          tenant_id: string
          trip_id?: string | null
          urgency: Database["public"]["Enums"]["urgency_level"]
          vehicle_id: string
        }
        Update: {
          acknowledged_at?: string | null
          alert_code?: string
          created_at?: string
          id?: string
          operating_regime_at_trigger?: Database["public"]["Enums"]["engine_operating_regime"]
          persistence_seconds?: number
          physics_evidence?: NonNullable<Json>
          spoken_message?: string
          tenant_id?: string
          trip_id?: string | null
          urgency?: Database["public"]["Enums"]["urgency_level"]
          vehicle_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "telemetry_alerts_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "telemetry_alerts_trip_id_fkey"
            columns: ["trip_id"]
            isOneToOne: false
            referencedRelation: "trip_blackboxes"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "telemetry_alerts_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      tenant_ai_credentials: {
        Row: {
          capabilities: NonNullable<Json>
          created_at: string
          default_model: string | null
          id: string
          is_enabled: boolean
          key_hint_last4: string
          label: string
          provider: Database["public"]["Enums"]["ai_provider_kind"]
          tenant_id: string
          updated_at: string
          updated_by: string | null
          vault_secret_id: string
        }
        ComputedFields: never
        Insert: {
          capabilities?: NonNullable<Json>
          created_at?: string
          default_model?: string | null
          id?: string
          is_enabled?: boolean
          key_hint_last4: string
          label?: string
          provider: Database["public"]["Enums"]["ai_provider_kind"]
          tenant_id: string
          updated_at?: string
          updated_by?: string | null
          vault_secret_id: string
        }
        Update: {
          capabilities?: NonNullable<Json>
          created_at?: string
          default_model?: string | null
          id?: string
          is_enabled?: boolean
          key_hint_last4?: string
          label?: string
          provider?: Database["public"]["Enums"]["ai_provider_kind"]
          tenant_id?: string
          updated_at?: string
          updated_by?: string | null
          vault_secret_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "tenant_ai_credentials_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      tenant_members: {
        Row: {
          created_at: string
          id: string
          invited_by: string | null
          is_active: boolean
          role: Database["public"]["Enums"]["tenant_role"]
          tenant_id: string
          updated_at: string
          user_id: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          invited_by?: string | null
          is_active?: boolean
          role?: Database["public"]["Enums"]["tenant_role"]
          tenant_id: string
          updated_at?: string
          user_id: string
        }
        Update: {
          created_at?: string
          id?: string
          invited_by?: string | null
          is_active?: boolean
          role?: Database["public"]["Enums"]["tenant_role"]
          tenant_id?: string
          updated_at?: string
          user_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "tenant_members_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      tenants: {
        Row: {
          created_at: string
          created_by: string | null
          id: string
          name: string
          settings: NonNullable<Json>
          slug: string
          tenant_type: Database["public"]["Enums"]["tenant_type"]
          updated_at: string
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          created_by?: string | null
          id?: string
          name: string
          settings?: NonNullable<Json>
          slug: string
          tenant_type?: Database["public"]["Enums"]["tenant_type"]
          updated_at?: string
        }
        Update: {
          created_at?: string
          created_by?: string | null
          id?: string
          name?: string
          settings?: NonNullable<Json>
          slug?: string
          tenant_type?: Database["public"]["Enums"]["tenant_type"]
          updated_at?: string
        }
        Relationships: []
      }
      trip_blackboxes: {
        Row: {
          ai_trip_narrative: string | null
          created_at: string
          distance_km: number | null
          driver_id: string | null
          duration_seconds: number | null
          ended_at: string | null
          id: string
          offline_synced: boolean
          started_at: string
          stats_summary: NonNullable<Json>
          tenant_id: string
          vehicle_id: string
        }
        ComputedFields: never
        Insert: {
          ai_trip_narrative?: string | null
          created_at?: string
          distance_km?: number | null
          driver_id?: string | null
          duration_seconds?: number | null
          ended_at?: string | null
          id?: string
          offline_synced?: boolean
          started_at: string
          stats_summary?: NonNullable<Json>
          tenant_id: string
          vehicle_id: string
        }
        Update: {
          ai_trip_narrative?: string | null
          created_at?: string
          distance_km?: number | null
          driver_id?: string | null
          duration_seconds?: number | null
          ended_at?: string | null
          id?: string
          offline_synced?: boolean
          started_at?: string
          stats_summary?: NonNullable<Json>
          tenant_id?: string
          vehicle_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "trip_blackboxes_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "trip_blackboxes_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      vehicle_manuals: {
        Row: {
          created_at: string
          id: string
          indexing_status: string
          manual_kind: string
          page_count: number | null
          powertrain_id: string | null
          storage_object_path: string
          tenant_id: string
          title: string
          updated_at: string
          uploaded_by: string | null
          vehicle_id: string | null
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          id?: string
          indexing_status?: string
          manual_kind?: string
          page_count?: number | null
          powertrain_id?: string | null
          storage_object_path: string
          tenant_id: string
          title: string
          updated_at?: string
          uploaded_by?: string | null
          vehicle_id?: string | null
        }
        Update: {
          created_at?: string
          id?: string
          indexing_status?: string
          manual_kind?: string
          page_count?: number | null
          powertrain_id?: string | null
          storage_object_path?: string
          tenant_id?: string
          title?: string
          updated_at?: string
          uploaded_by?: string | null
          vehicle_id?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "vehicle_manuals_powertrain_id_fkey"
            columns: ["powertrain_id"]
            isOneToOne: false
            referencedRelation: "powertrain_catalog"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "vehicle_manuals_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "vehicle_manuals_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
      vehicles: {
        Row: {
          created_at: string
          created_by: string | null
          customer_name: string | null
          customer_phone: string | null
          detected_obd_protocol: string | null
          displacement_liters: number | null
          engine_code: string | null
          id: string
          ignition_type: Database["public"]["Enums"]["ignition_type"]
          license_plate: string | null
          make: string
          model: string
          model_year: number
          odometer_km: number | null
          powertrain_id: string | null
          supported_pids_bitmap: NonNullable<Json>
          tenant_id: string
          unit_alias: string
          updated_at: string
          vin: string | null
        }
        ComputedFields: never
        Insert: {
          created_at?: string
          created_by?: string | null
          customer_name?: string | null
          customer_phone?: string | null
          detected_obd_protocol?: string | null
          displacement_liters?: number | null
          engine_code?: string | null
          id?: string
          ignition_type?: Database["public"]["Enums"]["ignition_type"]
          license_plate?: string | null
          make: string
          model: string
          model_year: number
          odometer_km?: number | null
          powertrain_id?: string | null
          supported_pids_bitmap?: NonNullable<Json>
          tenant_id: string
          unit_alias?: string
          updated_at?: string
          vin?: string | null
        }
        Update: {
          created_at?: string
          created_by?: string | null
          customer_name?: string | null
          customer_phone?: string | null
          detected_obd_protocol?: string | null
          displacement_liters?: number | null
          engine_code?: string | null
          id?: string
          ignition_type?: Database["public"]["Enums"]["ignition_type"]
          license_plate?: string | null
          make?: string
          model?: string
          model_year?: number
          odometer_km?: number | null
          powertrain_id?: string | null
          supported_pids_bitmap?: NonNullable<Json>
          tenant_id?: string
          unit_alias?: string
          updated_at?: string
          vin?: string | null
        }
        Relationships: [
          {
            foreignKeyName: "vehicles_powertrain_id_fkey"
            columns: ["powertrain_id"]
            isOneToOne: false
            referencedRelation: "powertrain_catalog"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "vehicles_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
        ]
      }
      wizard_steps: {
        Row: {
          completed_at: string | null
          completed_via: string | null
          created_at: string
          expected_sensor_check: Json | null
          id: string
          instruction_natural: string
          is_completed: boolean
          observed_telemetry_result: Json | null
          phase: Database["public"]["Enums"]["wizard_phase"]
          safety_warning: string | null
          step_order: number
          tenant_id: string
          title: string
          user_observation_notes: string | null
          voice_tts_script: string
          wizard_id: string
        }
        ComputedFields: never
        Insert: {
          completed_at?: string | null
          completed_via?: string | null
          created_at?: string
          expected_sensor_check?: Json | null
          id?: string
          instruction_natural: string
          is_completed?: boolean
          observed_telemetry_result?: Json | null
          phase: Database["public"]["Enums"]["wizard_phase"]
          safety_warning?: string | null
          step_order: number
          tenant_id: string
          title: string
          user_observation_notes?: string | null
          voice_tts_script: string
          wizard_id: string
        }
        Update: {
          completed_at?: string | null
          completed_via?: string | null
          created_at?: string
          expected_sensor_check?: Json | null
          id?: string
          instruction_natural?: string
          is_completed?: boolean
          observed_telemetry_result?: Json | null
          phase?: Database["public"]["Enums"]["wizard_phase"]
          safety_warning?: string | null
          step_order?: number
          tenant_id?: string
          title?: string
          user_observation_notes?: string | null
          voice_tts_script?: string
          wizard_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "wizard_steps_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "wizard_steps_wizard_id_fkey"
            columns: ["wizard_id"]
            isOneToOne: false
            referencedRelation: "diagnostic_repair_wizards"
            referencedColumns: ["id"]
          },
        ]
      }
      work_orders: {
        Row: {
          assigned_tech_id: string | null
          created_at: string
          created_by: string | null
          final_resolution: string | null
          id: string
          order_code: string
          reported_symptom: string
          status: string
          tenant_id: string
          updated_at: string
          vehicle_id: string
        }
        ComputedFields: never
        Insert: {
          assigned_tech_id?: string | null
          created_at?: string
          created_by?: string | null
          final_resolution?: string | null
          id?: string
          order_code: string
          reported_symptom?: string
          status?: string
          tenant_id: string
          updated_at?: string
          vehicle_id: string
        }
        Update: {
          assigned_tech_id?: string | null
          created_at?: string
          created_by?: string | null
          final_resolution?: string | null
          id?: string
          order_code?: string
          reported_symptom?: string
          status?: string
          tenant_id?: string
          updated_at?: string
          vehicle_id?: string
        }
        Relationships: [
          {
            foreignKeyName: "work_orders_tenant_id_fkey"
            columns: ["tenant_id"]
            isOneToOne: false
            referencedRelation: "tenants"
            referencedColumns: ["id"]
          },
          {
            foreignKeyName: "work_orders_vehicle_id_fkey"
            columns: ["vehicle_id"]
            isOneToOne: false
            referencedRelation: "vehicles"
            referencedColumns: ["id"]
          },
        ]
      }
    }
    Views: {
      [_ in never]: never
    }
    Functions: {
      create_organization_tenant: {
        Args: {
          p_name: string
          p_slug: string
          p_tenant_type?: Database["public"]["Enums"]["tenant_type"]
        }
        Returns: string
      }
      delete_tenant_ai_credential: {
        Args: {
          p_provider: Database["public"]["Enums"]["ai_provider_kind"]
          p_tenant_id: string
        }
        Returns: boolean
      }
      get_tenant_ai_secret_for_orchestrator: {
        Args: {
          p_provider: Database["public"]["Enums"]["ai_provider_kind"]
          p_tenant_id: string
        }
        Returns: {
          capabilities: Json
          decrypted_api_key: string
          default_model: string
          provider: Database["public"]["Enums"]["ai_provider_kind"]
        }[]
      }
      match_tenant_manual_chunks: {
        Args: {
          p_match_count?: number
          p_min_similarity?: number
          p_query_embedding: string
          p_tenant_id: string
          p_vehicle_id: string
        }
        Returns: {
          chunk_id: string
          content: string
          manual_id: string
          manual_title: string
          page_number: number
          section_heading: string
          similarity: number
        }[]
      }
      try_parse_uuid: { Args: { p_text: string }; Returns: string }
      upsert_tenant_ai_credential: {
        Args: {
          p_capabilities?: Json
          p_default_model?: string
          p_label?: string
          p_provider: Database["public"]["Enums"]["ai_provider_kind"]
          p_raw_api_key: string
          p_tenant_id: string
        }
        Returns: string
      }
    }
    Enums: {
      ai_provider_kind:
        | "gemini"
        | "claude"
        | "openai"
        | "deepseek"
        | "qwen"
        | "minimax"
        | "openrouter"
        | "serpapi"
        | "serper"
        | "tavily"
      dtc_category:
        | "mode_03_active"
        | "mode_07_pending"
        | "mode_0a_permanent"
        | "mode_06_monitor"
        | "uds_0x19_extended"
      engine_operating_regime:
        | "koeo_switch_on"
        | "cranking"
        | "cold_open_loop"
        | "closed_loop_idle"
        | "closed_loop_cruise"
        | "wot_enrichment"
        | "dfco_coasting"
      ignition_type:
        | "spark_gasoline"
        | "compression_diesel"
        | "hybrid"
        | "electric"
      scanner_chipset_family:
        | "elm327_genuine"
        | "elm327_v15_compat"
        | "elm327_v21_clone"
        | "stn1110_stn2120"
        | "mic3322_vlinker"
        | "unknown"
      scanner_transport_kind:
        | "bluetooth_classic_spp"
        | "ble_gatt"
        | "wifi_tcp"
        | "usb_otg"
      tenant_role: "owner" | "admin" | "master_tech" | "technician" | "driver"
      tenant_type: "personal" | "workshop" | "fleet"
      urgency_level:
        | "safe_monitor"
        | "caution_service_soon"
        | "high_limit_load"
        | "critical_stop_now"
      wizard_phase:
        | "phase_1_diagnosis"
        | "phase_2_repair"
        | "completed_verified"
        | "escalated_workshop"
    }
    CompositeTypes: {
      [_ in never]: never
    }
  }
}

type DatabaseWithoutInternals = Omit<Database, "__InternalSupabase">

type DefaultSchema = DatabaseWithoutInternals[Extract<keyof Database, "public">]

export type Tables<
  DefaultSchemaTableNameOrOptions extends
    | keyof (DefaultSchema["Tables"] & DefaultSchema["Views"])
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof (DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"] &
        DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Views"])
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? (DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"] &
      DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Views"])[TableName] extends {
      Row: infer R
    }
    ? R
    : never
  : DefaultSchemaTableNameOrOptions extends keyof (DefaultSchema["Tables"] &
        DefaultSchema["Views"])
    ? (DefaultSchema["Tables"] &
        DefaultSchema["Views"])[DefaultSchemaTableNameOrOptions] extends {
        Row: infer R
      }
      ? R
      : never
    : never

export type TablesInsert<
  DefaultSchemaTableNameOrOptions extends
    | keyof DefaultSchema["Tables"]
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"]
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"][TableName] extends {
      Insert: infer I
    }
    ? I
    : never
  : DefaultSchemaTableNameOrOptions extends keyof DefaultSchema["Tables"]
    ? DefaultSchema["Tables"][DefaultSchemaTableNameOrOptions] extends {
        Insert: infer I
      }
      ? I
      : never
    : never

export type TablesUpdate<
  DefaultSchemaTableNameOrOptions extends
    | keyof DefaultSchema["Tables"]
    | { schema: keyof DatabaseWithoutInternals },
  TableName extends (DefaultSchemaTableNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"]
    : never) = never,
> = DefaultSchemaTableNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaTableNameOrOptions["schema"]]["Tables"][TableName] extends {
      Update: infer U
    }
    ? U
    : never
  : DefaultSchemaTableNameOrOptions extends keyof DefaultSchema["Tables"]
    ? DefaultSchema["Tables"][DefaultSchemaTableNameOrOptions] extends {
        Update: infer U
      }
      ? U
      : never
    : never

export type Enums<
  DefaultSchemaEnumNameOrOptions extends
    | keyof DefaultSchema["Enums"]
    | { schema: keyof DatabaseWithoutInternals },
  EnumName extends (DefaultSchemaEnumNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[DefaultSchemaEnumNameOrOptions["schema"]]["Enums"]
    : never) = never,
> = DefaultSchemaEnumNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[DefaultSchemaEnumNameOrOptions["schema"]]["Enums"][EnumName]
  : DefaultSchemaEnumNameOrOptions extends keyof DefaultSchema["Enums"]
    ? DefaultSchema["Enums"][DefaultSchemaEnumNameOrOptions]
    : never

export type CompositeTypes<
  PublicCompositeTypeNameOrOptions extends
    | keyof DefaultSchema["CompositeTypes"]
    | { schema: keyof DatabaseWithoutInternals },
  CompositeTypeName extends (PublicCompositeTypeNameOrOptions extends {
    schema: keyof DatabaseWithoutInternals
  }
    ? keyof DatabaseWithoutInternals[PublicCompositeTypeNameOrOptions["schema"]]["CompositeTypes"]
    : never) = never,
> = PublicCompositeTypeNameOrOptions extends {
  schema: keyof DatabaseWithoutInternals
}
  ? DatabaseWithoutInternals[PublicCompositeTypeNameOrOptions["schema"]]["CompositeTypes"][CompositeTypeName]
  : PublicCompositeTypeNameOrOptions extends keyof DefaultSchema["CompositeTypes"]
    ? DefaultSchema["CompositeTypes"][PublicCompositeTypeNameOrOptions]
    : never

export const Constants = {
  public: {
    Enums: {
      ai_provider_kind: [
        "gemini",
        "claude",
        "openai",
        "deepseek",
        "qwen",
        "minimax",
        "openrouter",
        "serpapi",
        "serper",
        "tavily",
      ],
      dtc_category: [
        "mode_03_active",
        "mode_07_pending",
        "mode_0a_permanent",
        "mode_06_monitor",
        "uds_0x19_extended",
      ],
      engine_operating_regime: [
        "koeo_switch_on",
        "cranking",
        "cold_open_loop",
        "closed_loop_idle",
        "closed_loop_cruise",
        "wot_enrichment",
        "dfco_coasting",
      ],
      ignition_type: [
        "spark_gasoline",
        "compression_diesel",
        "hybrid",
        "electric",
      ],
      scanner_chipset_family: [
        "elm327_genuine",
        "elm327_v15_compat",
        "elm327_v21_clone",
        "stn1110_stn2120",
        "mic3322_vlinker",
        "unknown",
      ],
      scanner_transport_kind: [
        "bluetooth_classic_spp",
        "ble_gatt",
        "wifi_tcp",
        "usb_otg",
      ],
      tenant_role: ["owner", "admin", "master_tech", "technician", "driver"],
      tenant_type: ["personal", "workshop", "fleet"],
      urgency_level: [
        "safe_monitor",
        "caution_service_soon",
        "high_limit_load",
        "critical_stop_now",
      ],
      wizard_phase: [
        "phase_1_diagnosis",
        "phase_2_repair",
        "completed_verified",
        "escalated_workshop",
      ],
    },
  },
} as const
