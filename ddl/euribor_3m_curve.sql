-- ============================================================================
-- Curva EURIBOR_3M per la proiezione dell'Euribor 3M:
--   - fino a 3 mesi il fixing 3M di EURIBOR
--   - poi i primi 12 future trimestrali FEU3 (provider Eurex)
--   - oltre, FMIRS meno la differenza 6M - 3M dell'ultimo anno coperto
-- FMIRS e' la sua curva di supporto (fill_curve) e porta anche il fixing 3M.
--
-- Colonna nuova ref_rate_index.projection_curve: curva di proiezione di un
-- indice, usata dagli swap; vuota = quella di ac_dc_bcy_link.
--
-- I nodi iniziali sono i settlement del 28/12/2026; i successivi si scaricano
-- da MDS. Servono euribor_curve.sql e l'indice EURIBOR 3M. Si puo' rilanciare.
--
-- Prima di avviare i programmi installati con questa modifica: senza la
-- colonna non partono le letture degli indici. Dopo: riavviare i servizi.
-- ============================================================================
begin;

insert into node_type (node_type_id, code, description)
select 6, 'FUTURE', 'Future'
where not exists (select 1 from node_type where node_type_id = 6);

alter table ref_rate_index add column if not exists projection_curve integer;

do $$
begin
    if not exists (select 1 from pg_constraint where conname = 'fk_ref_rate_index_projection_curve') then
        alter table ref_rate_index add constraint fk_ref_rate_index_projection_curve
            foreign key (projection_curve) references yield_curve (id_yield_curve);
    end if;
end $$;

comment on column ref_rate_index.projection_curve is
    'Curva di proiezione dell''indice per gli swap; null = ac_dc_bcy_link (PROJECTION)';

insert into yield_curve (id_yield_curve, code, description, currency, calendar, provider, provider_code, fill_curve)
select nextval('yield_curve_s'), 'EURIBOR_3M', 'Euribor 3M Projection (Futures)', y.currency, y.calendar, 'Eurex', 'FEU3', y.id_yield_curve
from yield_curve y
where y.code = 'FMIRS'
  and not exists (select 1 from yield_curve e where e.code = 'EURIBOR_3M');

-- offset = giorni dalla data dei prezzi all'inizio del periodo (offset_type 1);
-- compounding 1 = semplice, daycount 2 = ACT/360, node_type 6 = future
insert into yield_curve_item (id_yield_curve_item, yield_curve, ric, offset_type, offset_value, bid, ask,
                              compounding, daycount, node_type, price_date)
select nextval('yield_curve_item_s'), y.id_yield_curve, 'FEU3 ' || to_char(n.start_date, 'YYYY-MM'), 1,
       n.start_date - date '2026-12-28', (100 - n.price) / 100, (100 - n.price) / 100, 1, 2, 6, date '2026-12-28'
from yield_curve y
cross join (values (date '2027-03-17', 96.930), (date '2027-06-16', 96.815), (date '2027-09-15', 96.785),
                   (date '2027-12-15', 96.810), (date '2028-03-15', 96.840), (date '2028-06-21', 96.870),
                   (date '2028-09-20', 96.885), (date '2028-12-20', 96.885), (date '2029-03-21', 96.880),
                   (date '2029-06-20', 96.875), (date '2029-09-19', 96.865), (date '2029-12-19', 96.865)) as n(start_date, price)
where y.code = 'EURIBOR_3M'
  and not exists (select 1 from yield_curve_item i where i.yield_curve = y.id_yield_curve);

-- tenor 5 = 3 mesi
update ref_rate_index
set projection_curve = (select e.id_yield_curve from yield_curve e where e.code = 'EURIBOR_3M')
where code = 'EURIBOR' and tenor = 5 and projection_curve is null;

commit;
