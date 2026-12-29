-- ============================================================================
-- CCT-eu IT0005491250: cedole sui giorni effettivi e indice Euribor 6M.
--   - cedole dal 15/10/2026: tasso x giorni effettivi / 360 invece di tasso / 2;
--   - indice EURIBOR 6M: dalla cedola di aprile 2027 il tasso lo fissa la
--     chiusura di giornata (step FIXING).
-- Le cedole gia' pagate non si toccano.
-- Va applicato INSIEME alla versione dei programmi con il rateo in proporzione
-- ai giorni effettivi (CashFlowHelper.calculateAccruedInterest).
-- Si puo' rilanciare: il risultato non cambia.
-- ============================================================================
BEGIN;

DO $$
DECLARE
    v_id    integer;
    v_index integer;
    v_rows  integer;
BEGIN
    SELECT id_master_data INTO STRICT v_id FROM master_data WHERE code = 'IT0005491250';

    -- la serie dei fixing identifica l'Euribor 6M
    SELECT r.ref_rate_index_id INTO STRICT v_index
    FROM ref_rate_index r JOIN market_quote_definition d USING (market_quote_definition_id)
    WHERE r.code = 'EURIBOR' AND d.code = 'EURIBOR-6M';

    UPDATE flt_security_master_data SET projection_index = v_index WHERE id_master_data = v_id;

    UPDATE cash_flow_item i
    SET interest = round(c.interest_rate * (i.end_date - i.start_date) / 360, 10)
    FROM cash_flow_master_data c
    WHERE c.id_master_data = v_id AND i.master_data = v_id AND i.start_date >= DATE '2026-10-15';
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    IF v_rows <> 8 THEN
        RAISE EXCEPTION 'Attese 8 cedole da aggiornare, trovate %: nessuna modifica', v_rows;
    END IF;
END $$;

COMMIT;