/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.core.data;

import java.util.List;
import java.util.Optional;
import org.softcaster.engine.enums.CurveRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("issuerCurveLinkDAO")
public class IssuerCurveLinkDAO {

    private final IssuerCurveLinkRepository repository;

    // Iniezione tramite costruttore (Best Practice per Spring)
    public IssuerCurveLinkDAO(IssuerCurveLinkRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public IssuerCurveLink saveOrUpdate(IssuerCurveLink issuerCurveLink) {
        return repository.save(issuerCurveLink);
    }

    @Transactional
    public void delete(IssuerCurveLink issuerCurveLink) {
        repository.delete(issuerCurveLink);
    }

    @Transactional(readOnly = true)
    public List<IssuerCurveLink> findAll() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public Optional<IssuerCurveLink> findById(Integer issuerCurveLinkId) {
        return repository.findById(issuerCurveLinkId);
    }

    /**
     * Collegamento per chiave naturale (univoca in tabella): emittente, valuta
     * e ruolo.
     */
    @Transactional(readOnly = true)
    public Optional<IssuerCurveLink> find(Integer issuer, Integer currency, CurveRole role) {
        return repository.findByIssuerAndCurrencyAndCurveRole(issuer, currency, role);
    }

}
