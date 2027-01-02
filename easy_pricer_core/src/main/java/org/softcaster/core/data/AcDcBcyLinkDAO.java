/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.core.data;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.softcaster.engine.enums.CurveRole;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * DAO per i collegamenti (asset class, valuta, ruolo) -> curva.
 *
 * Letture in transazione read-only; scritture in transazione propria.
 * saveOrUpdate lavora sulla chiave naturale: se il collegamento esiste gia'
 * aggiorna la curva, altrimenti lo crea.
 */
@Component
@Transactional(readOnly = true)
public class AcDcBcyLinkDAO {

    private final AcDcBcyLinkRepository repository;
    private final YieldCurveEntityDAO yieldCurveEntityDAO;
    private final SpreadCurveEntityDAO spreadCurveEntityDAO;
    private final IssuerCurveLinkRepository issuerLinkRepository;

    public AcDcBcyLinkDAO(AcDcBcyLinkRepository repository, YieldCurveEntityDAO yieldCurveEntityDAO,
            SpreadCurveEntityDAO spreadCurveEntityDAO, IssuerCurveLinkRepository issuerLinkRepository) {
        this.repository = Objects.requireNonNull(repository);
        this.yieldCurveEntityDAO = Objects.requireNonNull(yieldCurveEntityDAO);
        this.spreadCurveEntityDAO = Objects.requireNonNull(spreadCurveEntityDAO);
        this.issuerLinkRepository = Objects.requireNonNull(issuerLinkRepository);
    }

    // ------------------------------------------------------------------------
    // -- Letture
    // ------------------------------------------------------------------------
    @Transactional(readOnly = true)
    public Optional<AcDcBcyLink> find(Integer assetClass, Integer currency, CurveRole role) {
        return repository.findByAssetClassAndCurrencyAndCurveRole(assetClass, currency, role);
    }

    /**
     * Codice della curva collegata (yield curve o spread curve) per asset
     * class, valuta e ruolo; vuoto se il collegamento non e' configurato.
     */
    @Transactional(readOnly = true)
    public Optional<String> findCurveCode(Integer assetClass, Integer currency, CurveRole role) {
        return find(assetClass, currency, role).map(link -> link.isSpreadCurve()
                ? spreadCurveEntityDAO.findByIdWithBase(link.getSpreadCurve()).getCode()
                : yieldCurveEntityDAO.findByIdYieldCurve(link.getCurveId()).getCode());
    }

    /**
     * Curva di proiezione di un tasso variabile (swap e mutui): quella del
     * contratto, poi quella del suo indice (es. EURIBOR_3M), poi PROJECTION di
     * asset class e valuta. Vuoto se nessuna e' configurata.
     */
    @Transactional(readOnly = true)
    public Optional<String> findProjectionCurveCode(FloatingRateTerms terms, Integer assetClass, Integer currency) {
        Integer curveId = terms.getProjectionCurveId();
        if (curveId == null && terms.getProjectionIndex() != null) {
            curveId = terms.getProjectionIndex().getProjectionCurveId();
        }
        return curveId != null ? Optional.of(yieldCurveEntityDAO.getCodeFromId(curveId))
                : findCurveCode(assetClass, currency, CurveRole.PROJECTION);
    }

    /**
     * Curva di un'anagrafica per ruolo: per un titolo prima la curva del suo
     * emittente nella valuta del titolo (issuer_curve_link: BTP ->
     * ITA_SPREADED), poi quella di asset class e valuta (ac_dc_bcy_link: XRB/EUR
     * -> ECBYC, che vale per i Bund e gli emittenti senza collegamento).
     * Vuoto se nessuna delle due e' configurata.
     */
    @Transactional(readOnly = true)
    public Optional<String> findCurveCode(MasterData masterData, CurveRole role) {
        MasterData md = (MasterData) org.hibernate.Hibernate.unproxy(masterData);
        Integer currency = md.getCurrency().getIdCurrency();
        if (md instanceof SecurityMasterData smd && smd.getIssuer() != null) {
            Optional<String> byIssuer = issuerLinkRepository
                    .findByIssuerAndCurrencyAndCurveRole(smd.getIssuer().getIdIssuer(), currency, role)
                    .map(link -> link.isSpreadCurve()
                    ? spreadCurveEntityDAO.findByIdWithBase(link.getSpreadCurve()).getCode()
                    : yieldCurveEntityDAO.findByIdYieldCurve(link.getYieldCurve()).getCode());
            if (byIssuer.isPresent()) {
                return byIssuer;
            }
        }
        return findCurveCode(md.getAssetClass().getIdAssetClass(), currency, role);
    }

    /**
     * Come find, ma il collegamento e' obbligatorio: se manca lancia
     * un'eccezione che dice esattamente quale configurazione aggiungere.
     * @param assetClass
     * @param currency
     * @param role
     * @return 
     */
    @Transactional(readOnly = true)
    public AcDcBcyLink get(Integer assetClass, Integer currency, CurveRole role) {
        return find(assetClass, currency, role).orElseThrow(() -> new IllegalStateException(
                "Nessuna curva " + role + " configurata per asset_class=" + assetClass + ", currency=" + currency));
    }

    @Transactional(readOnly = true)
    public List<AcDcBcyLink> findByAssetClassAndCurrency(Integer assetClass, Integer currency) {
        return repository.findByAssetClassAndCurrency(assetClass, currency);
    }

    /**
     * Collegamenti che usano una curva: utile prima di cancellarla.
     * @param curveId
     * @param spreadCurve
     * @return 
     */
    @Transactional(readOnly = true)
    public List<AcDcBcyLink> findByCurve(Integer curveId, boolean spreadCurve) {
        return spreadCurve ? repository.findBySpreadCurve(curveId) : repository.findByYieldCurve(curveId);
    }

    @Transactional(readOnly = true)
    public List<AcDcBcyLink> findAll() {
        return repository.findAll();
    }

    // ------------------------------------------------------------------------
    // -- Scritture
    // ------------------------------------------------------------------------
    /**
     * Crea o aggiorna il collegamento identificato da (asset class, valuta,
     * ruolo). Della entity passata contano la chiave naturale e la curva; l'id
     * viene ignorato se il collegamento esiste gia'.
     * @param link
     * @return 
     */
    @Transactional
    public AcDcBcyLink saveOrUpdate(AcDcBcyLink link) {
        Objects.requireNonNull(link, "link");
        AcDcBcyLink target = find(link.getAssetClass(), link.getCurrency(), link.getCurveRole())
                .orElse(link);
        if (target != link) {
            if (link.isSpreadCurve()) {
                target.linkSpreadCurve(link.getSpreadCurve());
            } else {
                target.linkYieldCurve(link.getYieldCurve());
            }
        }
        return repository.save(target);
    }

    @Transactional
    public void delete(Integer assetClass, Integer currency, CurveRole role) {
        find(assetClass, currency, role).ifPresent(repository::delete);
    }
}
