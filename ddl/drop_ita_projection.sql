-- ============================================================================
-- Toglie la curva ITA_PROJECTION (caricata a mano, senza data): il CCT che la
-- usava si proietta su FMIRS (swap contro Euribor 6M, scaricata ogni giorno).
-- Il blocco si annulla se la curva e' ancora usata altrove. Si puo' rilanciare.
-- ============================================================================
begin;

update flt_security_master_data
set projection_curve = (select id_yield_curve from yield_curve where code = 'FMIRS')
where projection_curve = (select id_yield_curve from yield_curve where code = 'ITA_PROJECTION');

do $$
begin
    if exists (select 1 from flt_loan_master_data
               where projection_curve = (select id_yield_curve from yield_curve where code = 'ITA_PROJECTION')) then
        raise exception 'ITA_PROJECTION is still used by floating loans';
    end if;
end $$;

delete from yield_curve_item where yield_curve = (select id_yield_curve from yield_curve where code = 'ITA_PROJECTION');
delete from yield_curve where code = 'ITA_PROJECTION';

commit;