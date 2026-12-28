-- ============================================================================
-- Contabilita' degli interest rate swap: asset class IRS -> script OPTION
-- (easy_pricer_acct/scripts/strategies/OPTION.groovy). Senza questa riga gli
-- eventi contabili degli swap non si registrano e la chiusura si ferma.
-- Si puo' rilanciare. Dopo: riavviare easy_pricer_acct.
-- ============================================================================
begin;

insert into asset_class_script_mapping (asset_class_script_mapping_id, asset_class, event_type, script_code)
select (select max(asset_class_script_mapping_id) + 1 from asset_class_script_mapping), ac.id_asset_class, null, 'OPTION'
from asset_class ac
where ac.code = 'IRS'
  and not exists (select 1 from asset_class_script_mapping m where m.asset_class = ac.id_asset_class);

commit;
