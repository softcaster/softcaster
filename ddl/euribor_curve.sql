-- ============================================================================
-- Curva EURIBOR (depositi 1W, 1M, 3M, 6M, provider Euribor di market_data) e
-- aggancio come curva di supporto di FMIRS (yield_curve.fill_curve): FMIRS
-- parte da 1Y, i nodi sotto l'anno arrivano da EURIBOR.
--
-- I nodi iniziali sono i fixing del 23/12/2026, lo stesso giorno di FMIRS nel
-- buffer; i successivi si scaricano da MDS.
--
-- Prima: installare market_data con il provider Euribor. Si puo' rilanciare.
-- Dopo: riavviare i servizi. Da qui la chiusura richiede anche i tassi
-- ufficiali di EURIBOR.
-- ============================================================================
begin;

insert into yield_curve (id_yield_curve, code, description, currency, calendar, provider)
select nextval('yield_curve_s'), 'EURIBOR', 'Euribor Rates', y.currency, y.calendar, 'Euribor'
from yield_curve y
where y.code = 'FMIRS'
  and not exists (select 1 from yield_curve e where e.code = 'EURIBOR');

-- ric = simbolo del nodo del provider; offset_type 1 = giorni, 2 = mesi;
-- compounding 1 = semplice, daycount 2 = ACT/360, node_type 1 = deposito
insert into yield_curve_item (id_yield_curve_item, yield_curve, ric, offset_type, offset_value, bid, ask,
                              compounding, daycount, node_type, price_date)
select nextval('yield_curve_item_s'), y.id_yield_curve, n.ric, n.offset_type, n.offset_value, n.rate, n.rate, 1, 2, 1, date '2026-12-23'
from yield_curve y
cross join (values ('1 Week', 1, 7, 0.02600), ('1 Month', 2, 1, 0.02751),
                   ('3 Months', 2, 3, 0.02948), ('6 Months', 2, 6, 0.03156)) as n(ric, offset_type, offset_value, rate)
where y.code = 'EURIBOR'
  and not exists (select 1 from yield_curve_item i where i.yield_curve = y.id_yield_curve);

update yield_curve
set fill_curve = (select e.id_yield_curve from yield_curve e where e.code = 'EURIBOR')
where code = 'FMIRS';

commit;
