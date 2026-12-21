package org.softcaster.core.data;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OfficialQuoteRepository extends JpaRepository<OfficialQuote, Integer> {

    public List<OfficialQuote> findByOfficialDateOrderByCode(LocalDate officialDate);

    public OfficialQuote findByInstrumentQuoteAndOfficialDate(Integer instrumentQuote, LocalDate officialDate);

    /**
     * Quotazioni che servono alla chiusura del giorno: degli strumenti in
     * posizione (quantita' netta diversa da zero), dei loro sottostanti, dei
     * titoli consegnabili dei bond future e dei cambi tra valuta di sistema e
     * valuta dello strumento. Titoli e opzioni in scadenza entro la data non
     * servono (rimborso a 100, valore intrinseco sul sottostante); i future si'
     * (regolamento finale). Titoli, future e cambi in posizione senza una riga
     * in instrument_quote compaiono con il codice dell'anagrafica; opzioni
     * quotate senza riga no, si valutano al prezzo teorico.
     */
    @Query(value = """
        with held as (
            select distinct md.id_master_data as id, md.currency, md.maturity_date
            from position_detail pd join master_data md on md.id_master_data = pd.master_data
            where abs(coalesce(pd.buy_qty, 0) - coalesce(pd.sell_qty, 0)) > 0.000001),
        direct as (
            select h.id from held h
            where h.maturity_date > :date
               or (not exists (select 1 from security_master_data s where s.id_master_data = h.id)
                   and not exists (select 1 from option_master_data o where o.id_master_data = h.id))
            union select o.underlying from held h join future_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join spot_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join otc_fx_option_master_data o on o.id_master_data = h.id
            union select o.underlying from held h join otc_cmd_option_master_data o on o.id_master_data = h.id
            union select a.underlying from held h join accumulator_master_data a on a.id_master_data = h.id),
        related as (
            select p.underlying as id from held h join fx_future_master_data f on f.id_master_data = h.id
                  join fx_future_product p on p.id_future_product = f.future_product
            union select b.id_master_data from held h join deliverable_bonds d on d.master_data = h.id
                  join master_data b on b.code = d.isin
            union select x.id_master_data from held h join currency c on c.id_currency = h.currency
                  join system_business_calendar s on s.sbc_id = 1
                  join currency sc on sc.id_currency = s.currency and sc.id_currency <> c.id_currency
                  join master_data x on x.code = sc.iso_code || c.iso_code)
        select q.code from instrument_quote q
        where q.master_data in (select id from direct union select id from related)
        union
        select md.code from direct d join master_data md on md.id_master_data = d.id
        where not exists (select 1 from instrument_quote q where q.master_data = md.id_master_data)
          and (exists (select 1 from security_master_data s where s.id_master_data = md.id_master_data)
            or exists (select 1 from future_master_data f where f.id_master_data = md.id_master_data)
            or exists (select 1 from forex_master_data x where x.id_master_data = md.id_master_data))
        order by 1
    """, nativeQuery = true)
    public List<String> findCodesNeeded(@Param("date") LocalDate date);
}
