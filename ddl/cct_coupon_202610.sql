-- ============================================================================
-- CCT-eu IT0005491250: cedola in corso (15/10/2026 - 15/04/2027) al 3,655%
-- annuo (Banca d'Italia); in anagrafica c'era ancora 3,187%.
--   - tasso dell'anagrafica;
--   - cedola in corso: RECORDED, cioe' gia' fissata;
--   - cedole successive ancora stimate: stesso tasso, come fa lo step FIXING.
-- Importo semestrale = tasso / 2, la convenzione gia' usata per questo titolo
-- (il rateo del pricer conta i giorni su una base di 180).
-- ============================================================================
BEGIN;

DO $$
DECLARE
    v_id   integer;
    v_rate constant numeric := 3.655;
    v_rows integer;
BEGIN
    SELECT id_master_data INTO STRICT v_id FROM master_data WHERE code = 'IT0005491250';

    UPDATE cash_flow_master_data SET interest_rate = v_rate WHERE id_master_data = v_id;

    UPDATE cash_flow_item
    SET interest = v_rate / 2,
        cash_flow_status = CASE WHEN start_date = DATE '2026-10-15' THEN 2 ELSE cash_flow_status END
    WHERE master_data = v_id AND start_date >= DATE '2026-10-15' AND cash_flow_status = 1;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    IF v_rows <> 8 THEN
        RAISE EXCEPTION 'Attese 8 cedole da aggiornare, trovate %: nessuna modifica', v_rows;
    END IF;
END $$;

COMMIT;
