-- ============================================================================
-- BTP 3,7% 15/06/2030 IT0005542797: base di calcolo ACT/365 come gli altri BTP
-- (era ACT/360, quella dei CCT). Cambiano rendimento e duration; il rateo e' in
-- proporzione ai giorni effettivi e resta uguale.
-- Si puo' rilanciare: il risultato non cambia.
-- ============================================================================
BEGIN;

DO $$
DECLARE
    v_rows integer;
BEGIN
    UPDATE cash_flow_master_data
    SET accrual_daycount = (SELECT id_daycount FROM daycount WHERE code = 'ACT_365')
    WHERE id_master_data = (SELECT id_master_data FROM master_data WHERE code = 'IT0005542797');
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    IF v_rows <> 1 THEN
        RAISE EXCEPTION 'Atteso 1 titolo da aggiornare, trovati %: nessuna modifica', v_rows;
    END IF;
END $$;

COMMIT;