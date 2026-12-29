package org.softcaster.core.data;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfficialYieldCurveItemRepository extends JpaRepository<OfficialYieldCurveItem, Integer> {

    public List<OfficialYieldCurveItem> findByOfficialDate(LocalDate officialDate);

    public List<OfficialYieldCurveItem> findByYieldCurveAndOfficialDateOrderByIdOfficialYieldCurveItem(Integer yieldCurve, LocalDate officialDate);

    // subito sul DB: i nuovi nodi hanno la stessa chiave (curva, data, ric)
    @Modifying(flushAutomatically = true)
    @Query("delete from OfficialYieldCurveItem i where i.yieldCurve = :curve and i.officialDate = :date")
    public void deleteCurve(@Param("curve") Integer yieldCurve, @Param("date") LocalDate officialDate);

    /**
     * Curve che servono alla chiusura del giorno: per gli strumenti in
     * posizione e i loro sottostanti, quelle collegate all'emittente o ad asset
     * class e valuta per lo sconto (CurveRole.DISCOUNT = 1; le basi per le curve
     * a spread), quelle dei cambi, degli indici e di proiezione dei tassi
     * variabili (per una gamba di uno swap senza curva propria, quella del suo
     * indice o quella collegata con CurveRole.PROJECTION = 2), e le curve di supporto (fill_curve) di tutte
     * queste.
     */
    @Query(value = """
        with recursive held as (
            select distinct pd.master_data as id
            from position_detail pd
            where abs(coalesce(pd.buy_qty, 0) - coalesce(pd.sell_qty, 0)) > 0.000001),
        instruments as (
            select id from held
            union select o.underlying from held h join future_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join spot_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join otc_fx_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join otc_cmd_option_master_data o on o.id_master_data = h.id
            union select a.underlying from held h join accumulator_master_data a on a.id_master_data = h.id),
        pairs as (
            select id from instruments
            union select p.underlying from instruments i join fx_future_master_data f on f.id_master_data = i.id
                  join fx_future_product p on p.id_future_product = f.future_product),
        linked as (
            select l.yield_curve, l.spread_curve
            from instruments i join master_data md on md.id_master_data = i.id
            join ac_dc_bcy_link l on l.asset_class = md.asset_class and l.currency = md.currency and l.curve_role = 1
            union
            select l.yield_curve, l.spread_curve
            from instruments i join master_data md on md.id_master_data = i.id
            join security_master_data s on s.id_master_data = i.id
            join issuer_curve_link l on l.issuer = s.issuer and l.currency = md.currency and l.curve_role = 1),
        used as (
            select l.yield_curve as id from linked l where l.yield_curve is not null
            union select s.base_curve from linked l join spread_curve s on s.id_spread_curve = l.spread_curve
            union select y.id_yield_curve from pairs p join forex_master_data f on f.id_master_data = p.id
                  join yield_curve y on y.code in (f.ccy_irc, f.bcy_irc)
            union select y.id_yield_curve from instruments i join index_master_data x on x.id_master_data = i.id
                  join yield_curve y on y.code = x.irc
            union select f.projection_curve from instruments i join flt_security_master_data f on f.id_master_data = i.id
                  where f.projection_curve is not null
            union select f.projection_curve from instruments i join flt_loan_master_data f on f.id_master_data = i.id
                  where f.projection_curve is not null
            union select coalesce(s.projection_curve, x.projection_curve, l.yield_curve) from instruments i
                  join irs_master_data s on s.id_master_data = i.id
                  join cash_flow_master_data c on c.id_master_data = i.id and c.type_of_interest = 2
                  join master_data md on md.id_master_data = i.id
                  left join ref_rate_index x on x.ref_rate_index_id = s.projection_index
                  left join ac_dc_bcy_link l on l.asset_class = md.asset_class and l.currency = md.currency and l.curve_role = 2
                  where coalesce(s.projection_curve, x.projection_curve, l.yield_curve) is not null
            union select coalesce(s.projection_curve_leg2, x.projection_curve, l.yield_curve) from instruments i
                  join irs_master_data s on s.id_master_data = i.id and s.type_of_interest_leg2 = 2
                  join master_data md on md.id_master_data = i.id
                  left join ref_rate_index x on x.ref_rate_index_id = s.projection_index_leg2
                  left join ac_dc_bcy_link l on l.asset_class = md.asset_class and l.currency = md.currency and l.curve_role = 2
                  where coalesce(s.projection_curve_leg2, x.projection_curve, l.yield_curve) is not null),
        needed as (
            select id from used
            union select y.fill_curve from needed n join yield_curve y on y.id_yield_curve = n.id where y.fill_curve is not null)
        select y.code from yield_curve y where y.id_yield_curve in (select id from needed) order by y.code
    """, nativeQuery = true)
    public List<String> findCodesNeeded();
}