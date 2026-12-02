export interface PublicEnums {
  ignition_type: 'spark_gasoline' | 'compression_diesel' | 'hybrid' | 'electric';
  engine_operating_regime:
    | 'koeo_switch_on'
    | 'cranking'
    | 'cold_open_loop'
    | 'closed_loop_idle'
    | 'closed_loop_cruise'
    | 'wot_enrichment'
    | 'dfco_coasting';
  urgency_level: 'safe_monitor' | 'caution_service_soon' | 'high_limit_load' | 'critical_stop_now';
}

export type Enums<K extends keyof PublicEnums> = PublicEnums[K];
