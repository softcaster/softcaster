-- ============================================================================
-- Pulizia degli strumenti non piu' in vita: quotazioni e anagrafica degli
-- strumenti con maturity_date precedente alla data ufficiale
-- (system_business_calendar). Per i future maturity_date = ultimo giorno di
-- negoziazione. Chi scade alla data ufficiale resta: serve alla chiusura.
--
-- Restano, quotazioni comprese, e l'elenco ne riporta il motivo:
--   - gli strumenti con transazioni (financial_txn, in qualunque stato) o con
--     una posizione, anche chiusa;
--   - i sottostanti di strumenti che restano (opzioni, accumulator, prodotti);
--   - i sottostanti di una superficie di volatilita': prima va collegata alla
--     nuova scadenza.
-- Esclusi del tutto: le asset class in excluded_classes. I forex spot (FSP) non
-- scadono mai, la loro maturity_date non ha significato.
--
-- NON tocca: transazioni, posizioni, contabilita', testate dei future e delle
-- opzioni (future_product e simili), usate dalle altre scadenze.
--
-- Uso da Market Data Service: Batches / Expired Instruments. Il programma
-- esegue questo stesso file (copiato in mds_core dalla build: dopo una modifica
-- va ricompilato), legge tmp_expired e decide se confermare o annullare.
--
-- Uso a mano: cosi' com'e' mostra l'elenco e i conteggi (NOTICE) e annulla
-- tutto, chiudendo con un errore voluto "DRY RUN". Per cancellare davvero
-- eseguire prima, nella stessa sessione: SET purge.dry_run = 'false';
-- Le cancellazioni sono definitive: prima fare un backup.
-- Dopo: Refresh dei pannelli di Market Data Service e riavvio dei servizi.
-- ============================================================================
DO $$
DECLARE
    dry_run          constant boolean := COALESCE(NULLIF(current_setting('purge.dry_run', true), '')::boolean, true);
    excluded_classes constant text[]  := ARRAY['FSP'];
    -- tabelle collegate allo strumento, dalle piu' esterne a master_data
    -- (accumulator_fixing e loan_fee: ON DELETE CASCADE)
    linked_tables    constant text[]  := ARRAY[
        'calibration_profile_item.master_data',
        'official_instrument_quote.master_data',
        'instrument_quote.master_data',
        'instrument_valuation.master_data',
        'broker_instrument_rules.master_data',
        'deliverable_bonds.master_data',
        'cash_flow_item.master_data',
        'cash_flow_reset.master_data',
        'future_option_master_data.id_master_data',
        'spot_option_master_data.id_master_data',
        'option_master_data.id_master_data',
        'otc_fx_option_master_data.id_master_data',
        'otc_cmd_option_master_data.id_master_data',
        'otc_option_master_data.id_master_data',
        'accumulator_master_data.id_master_data',
        'flt_security_master_data.id_master_data',
        'security_master_data.id_master_data',
        'flt_loan_master_data.id_master_data',
        'loan_master_data.id_master_data',
        'irs_master_data.id_master_data',
        'cash_flow_master_data.id_master_data',
        'bond_future_master_data.id_master_data',
        'fx_future_master_data.id_master_data',
        'mm_future_master_data.id_master_data',
        'index_future_master_data.id_master_data',
        'power_future_master_data.id_master_data',
        'commodity_delivery_profile.id_master_data',
        'cmd_future_master_data.id_master_data',
        'future_master_data.id_master_data',
        'index_master_data.id_master_data',
        'currpair_master_data.id_master_data',
        'forex_master_data.id_master_data',
        'master_data.id_master_data'];
    v_official_date  date;
    v_rows           integer;
    v_linked         text;
    r                record;
BEGIN
    SELECT official_date INTO v_official_date FROM system_business_calendar LIMIT 1;
    IF v_official_date IS NULL THEN
        RAISE EXCEPTION 'Official date not found in system_business_calendar';
    END IF;
    RAISE NOTICE 'Official date: %', v_official_date;

    -- -- strumenti scaduti e motivo per cui restano ---------------------------
    CREATE TEMP TABLE tmp_expired ON COMMIT DROP AS
    SELECT md.id_master_data, md.code, ac.code AS asset_class, md.description, md.maturity_date,
           (SELECT count(*) FROM instrument_quote q WHERE q.master_data = md.id_master_data) AS quotes,
           CASE
               WHEN EXISTS (SELECT 1 FROM financial_txn t WHERE t.master_data = md.id_master_data)
                   THEN 'has transactions'
               WHEN EXISTS (SELECT 1 FROM position_detail p WHERE p.master_data = md.id_master_data)
                   THEN 'has a position'
               WHEN EXISTS (SELECT 1 FROM volatility_surface v WHERE v.underlying = md.id_master_data)
                   THEN 'underlying of volatility surface ' || (SELECT string_agg(v.code, ', ') FROM volatility_surface v
                                                            WHERE v.underlying = md.id_master_data)
               WHEN EXISTS (SELECT 1 FROM fx_future_product p WHERE p.underlying = md.id_master_data)
                 OR EXISTS (SELECT 1 FROM mm_future_product p WHERE p.underlying = md.id_master_data)
                 OR EXISTS (SELECT 1 FROM index_future_product p WHERE p.underlying = md.id_master_data)
                 OR EXISTS (SELECT 1 FROM spot_option_product p WHERE p.underlying = md.id_master_data)
                   THEN 'underlying of a listed product'
           END AS keep_reason
    FROM master_data md
    JOIN asset_class ac ON ac.id_asset_class = md.asset_class
    WHERE md.maturity_date < v_official_date
      AND ac.code <> ALL (excluded_classes);

    CREATE TEMP TABLE tmp_underlying ON COMMIT DROP AS
    SELECT id_master_data, underlying FROM future_option_master_data
    UNION SELECT id_master_data, underlying FROM spot_option_master_data
    UNION SELECT id_master_data, underlying FROM otc_fx_option_master_data
    UNION SELECT id_master_data, underlying FROM otc_cmd_option_master_data
    UNION SELECT id_master_data, underlying FROM accumulator_master_data;

    -- un sottostante resta se resta almeno un suo derivato (in vita o con
    -- transazioni); si ripete perche' puo' essere a sua volta un derivato
    LOOP
        UPDATE tmp_expired e
        SET keep_reason = 'underlying of ' || k.codes
        FROM (SELECT u.underlying, string_agg(m.code, ', ' ORDER BY m.code) AS codes
              FROM tmp_underlying u
              JOIN master_data m ON m.id_master_data = u.id_master_data
              WHERE NOT EXISTS (SELECT 1 FROM tmp_expired x
                                WHERE x.id_master_data = u.id_master_data AND x.keep_reason IS NULL)
              GROUP BY u.underlying) k
        WHERE k.underlying = e.id_master_data AND e.keep_reason IS NULL;
        GET DIAGNOSTICS v_rows = ROW_COUNT;
        EXIT WHEN v_rows = 0;
    END LOOP;

    FOR r IN SELECT * FROM tmp_expired ORDER BY keep_reason IS NOT NULL, asset_class, maturity_date, code LOOP
        RAISE NOTICE '% % % (maturity %)%', CASE WHEN r.keep_reason IS NULL THEN 'DELETE' ELSE 'KEEP  ' END,
            r.asset_class, r.code, r.maturity_date, COALESCE(' -> ' || r.keep_reason, '');
    END LOOP;

    CREATE TEMP TABLE tmp_md ON COMMIT DROP AS
    SELECT id_master_data FROM tmp_expired WHERE keep_reason IS NULL;

    SELECT count(*) INTO v_rows FROM tmp_md;
    RAISE NOTICE 'Instruments to delete: %', v_rows;

    -- -- cancellazione --------------------------------------------------------
    -- voci di calibrazione che citano solo la quotazione
    DELETE FROM calibration_profile_item
    WHERE instrument_quote IN (SELECT q.id_instrument_quote FROM instrument_quote q
                               WHERE q.master_data IN (SELECT id_master_data FROM tmp_md));

    FOREACH v_linked IN ARRAY linked_tables LOOP
        EXECUTE format('DELETE FROM %I WHERE %I IN (SELECT id_master_data FROM tmp_md)',
                       split_part(v_linked, '.', 1), split_part(v_linked, '.', 2));
        GET DIAGNOSTICS v_rows = ROW_COUNT;
        IF v_rows > 0 THEN
            RAISE NOTICE '  %: %', split_part(v_linked, '.', 1), v_rows;
        END IF;
    END LOOP;

    -- -- controllo: molte sottotabelle non hanno la FK verso master_data, una
    -- tabella nuova non elencata sopra lascerebbe righe orfane ----------------
    FOR r IN SELECT c.table_name, c.column_name
             FROM information_schema.columns c
             JOIN information_schema.tables t USING (table_schema, table_name)
             WHERE c.table_schema = 'public' AND t.table_type = 'BASE TABLE'
               AND c.column_name IN ('id_master_data', 'master_data', 'underlying') LOOP
        EXECUTE format('SELECT count(*) FROM %I WHERE %I IN (SELECT id_master_data FROM tmp_md)',
                       r.table_name, r.column_name) INTO v_rows;
        IF v_rows > 0 THEN
            RAISE EXCEPTION '% rows left in %.% for deleted instruments: add the table to linked_tables',
                v_rows, r.table_name, r.column_name;
        END IF;
    END LOOP;

    IF dry_run THEN
        RAISE EXCEPTION 'DRY RUN: nothing saved (SET purge.dry_run = ''false'' to delete)';
    END IF;
    RAISE NOTICE 'Deletion completed';
END $$;
