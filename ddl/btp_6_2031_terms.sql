-- ============================================================================
-- BTP 6% 01/05/2031 IT0001444378: dati di calcolo allineati agli altri BTP.
--   frequenza       ANNUAL       -> SEMI-ANNUAL (le cedole sono semestrali, 3,00)
--   capitalizzazione SIMPLE      -> COMPOUNDED
--   base rateo      NASD_30_360  -> ACT_365
--   ammortamento    SAS (rata costante) -> IOL (rimborso a scadenza)
--   festivita'      PREVIOUS     -> UNADJUSTED
-- Le ultime due non entrano nel prezzo dei titoli. I flussi non si toccano.
-- Si puo' rilanciare: il risultato non cambia.
-- ============================================================================
BEGIN;

DO $$
DECLARE
    v_rows integer;
BEGIN
    UPDATE cash_flow_master_data
    SET frequency             = (SELECT id_frequency FROM frequency WHERE code = 'SEMI-ANNUAL'),
        compounding           = (SELECT id_compounding FROM compounding WHERE code = 'COMPOUNDED'),
        accrual_daycount      = (SELECT id_daycount FROM daycount WHERE code = 'ACT_365'),
        amortization_schedule = (SELECT id_amortization_schedule FROM amortization_schedule WHERE code = 'IOL'),
        roll_convention       = (SELECT id_roll_convention FROM roll_convention WHERE code = 'UNADJUSTED')
    WHERE id_master_data = (SELECT id_master_data FROM master_data WHERE code = 'IT0001444378');
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    IF v_rows <> 1 THEN
        RAISE EXCEPTION 'Atteso 1 titolo da aggiornare, trovati %: nessuna modifica', v_rows;
    END IF;
END $$;

COMMIT;