delete from eod_step_run;
delete from eod_run;
delete from journal_entry_lines;
delete from journal_entries;
delete from accounting_event_accruals;
delete from accounting_event_mtm;
delete from accounting_events;
delete from position_txn_links;
delete from position_detail;
delete from financial_txn_components;
delete from financial_txn;
delete from instrument_valuation;
--delete from official_instrument_quote;
--delete from instrument_quote;

-- ----------------------------------------------------------------------------
-- Anagrafiche OTC: ogni contratto e' un'anagrafica creata dal deal capture,
-- senza deal non ha senso tenerla.
--   mutui (XRM, FRM): master_data -> cash_flow_master_data -> loan_master_data
--                     (-> flt_loan_master_data), spese, piano delle rate
--   accumulator (FXA, CMA): master_data -> accumulator_master_data, fixing
--   opzioni OTC (OFX, OCM): master_data -> otc_option_master_data -> foglia
--   swap (IRS): master_data -> cash_flow_master_data -> irs_master_data, flussi
-- ----------------------------------------------------------------------------
begin;
-- otc_md vive fino al commit: la transazione racchiude tutta la pulizia OTC
create temp table otc_md on commit drop as
select md.id_master_data
from master_data md
join asset_class ac on ac.id_asset_class = md.asset_class
where ac.code in ('XRM', 'FRM', 'FXA', 'CMA', 'OFX', 'OCM', 'IRS');

-- quotazioni e regole broker (di norma assenti per gli OTC)
delete from official_instrument_quote where master_data in (select id_master_data from otc_md);
delete from instrument_quote where master_data in (select id_master_data from otc_md);
delete from broker_instrument_rules where master_data in (select id_master_data from otc_md);

-- gruppi di copertura (swap e mutui): i contratti coperti seguono in cascata
delete from hedge_group;

-- mutui: spese, piano, foglie
delete from loan_fee where master_data in (select id_master_data from otc_md);
delete from cash_flow_reset where master_data in (select id_master_data from otc_md);
delete from cash_flow_item where master_data in (select id_master_data from otc_md);
delete from flt_loan_master_data where id_master_data in (select id_master_data from otc_md);
delete from loan_master_data where id_master_data in (select id_master_data from otc_md);
delete from irs_master_data where id_master_data in (select id_master_data from otc_md);
delete from cash_flow_master_data where id_master_data in (select id_master_data from otc_md);

-- accumulator: calendario dei fixing, foglia
delete from accumulator_fixing where master_data in (select id_master_data from otc_md);
delete from accumulator_master_data where id_master_data in (select id_master_data from otc_md);

-- opzioni OTC: foglie, termini comuni
delete from otc_fx_option_master_data where id_master_data in (select id_master_data from otc_md);
delete from otc_cmd_option_master_data where id_master_data in (select id_master_data from otc_md);
delete from otc_option_master_data where id_master_data in (select id_master_data from otc_md);

delete from master_data where id_master_data in (select id_master_data from otc_md);
commit;

ALTER SEQUENCE eod_step_run_s RESTART WITH 1;
ALTER SEQUENCE eod_run_s RESTART WITH 1;
ALTER SEQUENCE journal_entry_lines_s RESTART WITH 1;
ALTER SEQUENCE journal_entries_s RESTART WITH 1;
ALTER SEQUENCE accounting_events_s RESTART WITH 1;
ALTER SEQUENCE position_detail_s RESTART WITH 1;
ALTER SEQUENCE position_txn_links_s RESTART WITH 1;
ALTER SEQUENCE financial_txn_components_s RESTART WITH 1;
ALTER SEQUENCE financial_txn_s RESTART WITH 1;
-- sequence usate solo dagli OTC; master_data_s e cash_flow_item_s sono condivise con le altre anagrafiche
ALTER SEQUENCE loan_fee_s RESTART WITH 1;
ALTER SEQUENCE hedge_group_s RESTART WITH 1;
ALTER SEQUENCE accumulator_fixing_s RESTART WITH 1;
--ALTER SEQUENCE instrument_quote_s RESTART WITH 1;
--ALTER SEQUENCE instrument_quote_s RESTART WITH 1;
