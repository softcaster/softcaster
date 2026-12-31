-- ============================================================================
-- Toglie la durata dell'indice (index_months) da titoli variabili, mutui e
-- swap: e' gia' la scadenza dell'indice (ref_rate_index.tenor). L'indice
-- diventa obbligatorio.
-- Si ferma senza modificare nulla se un contratto non ha l'indice, o ha una
-- durata diversa da quella del suo indice.
-- Da applicare insieme ai programmi aggiornati: quelli vecchi leggono la
-- colonna. Si puo' rilanciare: la seconda volta non fa nulla.
-- ============================================================================
BEGIN;

DO $$
DECLARE
    bad text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                   WHERE table_schema = 'public' AND table_name = 'flt_security_master_data' AND column_name = 'index_months') THEN
        RAISE NOTICE 'index_months already removed';
        RETURN;
    END IF;

    -- tenor: 4 = 1M, 5 = 3M, 6 = 6M, 7 = 9M, 8 = 12M (enum Tenor)
    WITH terms AS (
        SELECT id_master_data, projection_index, index_months FROM flt_security_master_data
        UNION ALL
        SELECT id_master_data, projection_index, index_months FROM flt_loan_master_data
        UNION ALL
        SELECT i.id_master_data, i.projection_index, i.index_months
        FROM irs_master_data i JOIN cash_flow_master_data c ON c.id_master_data = i.id_master_data
        WHERE c.type_of_interest = 2
        UNION ALL
        SELECT id_master_data, projection_index_leg2, index_months_leg2 FROM irs_master_data WHERE type_of_interest_leg2 = 2
    )
    SELECT string_agg(DISTINCT m.code, ', ') INTO bad
    FROM terms t
    JOIN master_data m ON m.id_master_data = t.id_master_data
    LEFT JOIN ref_rate_index r ON r.ref_rate_index_id = t.projection_index
    WHERE t.index_months IS DISTINCT FROM
          (CASE r.tenor WHEN 4 THEN 1 WHEN 5 THEN 3 WHEN 6 THEN 6 WHEN 7 THEN 9 WHEN 8 THEN 12 END)
       OR r.ref_rate_index_id IS NULL;
    IF bad IS NOT NULL THEN
        RAISE EXCEPTION 'Index missing or with a different tenor on: %', bad;
    END IF;

    ALTER TABLE flt_security_master_data DROP COLUMN index_months;
    ALTER TABLE flt_security_master_data ALTER COLUMN projection_index SET NOT NULL;

    ALTER TABLE flt_loan_master_data DROP COLUMN index_months;
    ALTER TABLE flt_loan_master_data ALTER COLUMN projection_index SET NOT NULL;

    -- gamba 1: il tipo di tasso sta in cash_flow_master_data, la controlla il programma
    ALTER TABLE irs_master_data DROP CONSTRAINT ck_irs_floating_leg2;
    ALTER TABLE irs_master_data DROP COLUMN index_months, DROP COLUMN index_months_leg2;
    ALTER TABLE irs_master_data ADD CONSTRAINT ck_irs_floating_leg2
        CHECK (type_of_interest_leg2 <> 2 OR num_nulls(spread_leg2, projection_index_leg2, fixing_lag_days_leg2) = 0);
END $$;

COMMIT;
