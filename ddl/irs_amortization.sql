-- ============================================================================
-- IRS con nozionale che si ammortizza: tipo di piano del mutuo
-- (cash_flow_master_data.amortization_schedule, gia' presente), gamba da cui
-- dipende, preammortamento e nozionale di ogni periodo.
-- Solo aggiunte: gli swap esistenti restano a nozionale costante.
-- ============================================================================
\set ON_ERROR_STOP on
begin;

alter table irs_master_data add column amortization_leg integer;
alter table irs_master_data add column pre_amortization_periods integer not null default 0;
alter table irs_master_data add constraint fk_irs_amortization_leg foreign key (amortization_leg) references leg_type (leg_type_id);
alter table irs_master_data add constraint ck_irs_pre_amortization check (pre_amortization_periods >= 0);
comment on column irs_master_data.amortization_leg is 'Gamba (frequenza e tasso) su cui si calcola il piano del nozionale; vuota = nozionale costante';

alter table cash_flow_item add column notional numeric(28,10);
comment on column cash_flow_item.notional is 'Swap con nozionale che si ammortizza: nozionale del periodo; vuoto = quello del contratto';

commit;