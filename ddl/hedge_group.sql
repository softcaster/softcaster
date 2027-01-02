-- ============================================================================
-- Gruppi di copertura: uno swap (IRS) che copre piu' mutui / depositi, e curva
-- di proiezione dei mutui variabili.
-- Solo aggiunte: le tabelle esistenti non cambiano.
-- ============================================================================
\set ON_ERROR_STOP on
begin;

create sequence hedge_group_s start with 1 increment by 1;

create table hedge_group (
    hedge_group_id integer      not null,
    code           varchar(25)  not null,
    description    varchar(255) not null,
    hedging_swap   integer      not null,
    start_date     date         not null,
    end_date       date,
    constraint pk_hedge_group primary key (hedge_group_id),
    constraint uq_hedge_group_code unique (code),
    constraint fk_hedge_group_swap foreign key (hedging_swap) references irs_master_data (id_master_data),
    constraint ck_hedge_group_dates check (end_date is null or end_date >= start_date)
);
comment on table hedge_group is 'Gruppo di copertura (informativo): uno swap e i contratti coperti. end_date vuota = attivo';

-- uno swap in un solo gruppo attivo
create unique index uq_hedge_group_active_swap on hedge_group (hedging_swap) where end_date is null;

create table hedge_group_item (
    hedge_group  integer        not null,
    master_data  integer        not null,
    hedged_share numeric(28,10) not null,
    constraint pk_hedge_group_item primary key (hedge_group, master_data),
    constraint fk_hedge_group_item_group foreign key (hedge_group) references hedge_group (hedge_group_id) on delete cascade,
    constraint fk_hedge_group_item_loan foreign key (master_data) references loan_master_data (id_master_data),
    constraint ck_hedge_group_item_share check (hedged_share > 0 and hedged_share <= 100)
);
comment on column hedge_group_item.hedged_share is 'Quota coperta del contratto, punti percentuali';
create index ix_hedge_group_item_loan on hedge_group_item (master_data);

-- mutui variabili (FRM) su un indice senza curva propria (EURIBOR 6M): stessa
-- curva di proiezione degli swap nella stessa valuta (curve_role 2 = PROJECTION)
insert into ac_dc_bcy_link (ac_dc_bcy_link_id, asset_class, currency, curve_role, yield_curve, spread_curve)
select nextval('ac_dc_bcy_link_s'), frm.id_asset_class, l.currency, l.curve_role, l.yield_curve, l.spread_curve
from ac_dc_bcy_link l
join asset_class irs on irs.id_asset_class = l.asset_class and irs.code = 'IRS'
join asset_class frm on frm.code = 'FRM'
where l.curve_role = 2
  and not exists (select 1 from ac_dc_bcy_link x
                  where x.asset_class = frm.id_asset_class and x.currency = l.currency and x.curve_role = l.curve_role);

commit;