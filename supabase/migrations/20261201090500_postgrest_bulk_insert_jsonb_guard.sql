-- ============================================================================
-- Migration 06: PostgREST Bulk-Array Default Normalization Guards
-- Prevents PostgREST batch-insert key normalization from injecting NULL into
-- NOT NULL DEFAULT columns when heterogeneous array items omit optional keys.
-- ============================================================================

CREATE OR REPLACE FUNCTION public.normalize_detected_dtc_defaults()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  NEW.mode_02_freeze_frame := COALESCE(NEW.mode_02_freeze_frame, '{}'::jsonb);
  NEW.natural_explanation_modal := COALESCE(NEW.natural_explanation_modal, '{}'::jsonb);
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_normalize_detected_dtc_defaults ON public.detected_dtcs;
CREATE TRIGGER trg_normalize_detected_dtc_defaults
BEFORE INSERT OR UPDATE ON public.detected_dtcs
FOR EACH ROW EXECUTE FUNCTION public.normalize_detected_dtc_defaults();

CREATE OR REPLACE FUNCTION public.normalize_wizard_step_defaults()
RETURNS trigger
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path = ''
AS $$
BEGIN
  NEW.is_completed := COALESCE(NEW.is_completed, false);
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_normalize_wizard_step_defaults ON public.wizard_steps;
CREATE TRIGGER trg_normalize_wizard_step_defaults
BEFORE INSERT OR UPDATE ON public.wizard_steps
FOR EACH ROW EXECUTE FUNCTION public.normalize_wizard_step_defaults();
