/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package org.softcaster.core.data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MarketQuoteDefinitionDAO {
  
    private final MarketQuoteDefinitionRepository repository;
    private final Sort sortByCode = Sort.by(Sort.Direction.ASC, "code");
    
    public MarketQuoteDefinitionDAO(MarketQuoteDefinitionRepository repository) {
        this.repository = repository;
    }


    @Transactional
    public MarketQuoteDefinition saveOrUpdate(MarketQuoteDefinition mqd) {
        return repository.save(mqd);
    }

    /**
     * Aggiunge alla serie le quotazioni dei giorni indicati e corregge quelle
     * con un valore diverso; gli altri giorni non si toccano.
     *
     * @return quotazioni aggiunte o corrette
     */
    @Transactional
    public int saveQuotes(Integer marketQuoteDefinitionId, Map<LocalDate, BigDecimal> prices) {
        MarketQuoteDefinition definition = repository.findById(marketQuoteDefinitionId).orElseThrow(()
                -> new IllegalArgumentException("Unknown market quote definition " + marketQuoteDefinitionId));
        Map<LocalDate, MarketQuote> saved = new HashMap<>();
        for (MarketQuote quote : definition.getQuotes()) {
            saved.put(quote.getBusinessDate(), quote);
        }
        int changed = 0;
        for (Map.Entry<LocalDate, BigDecimal> price : prices.entrySet()) {
            MarketQuote quote = saved.get(price.getKey());
            if (quote == null) {
                quote = new MarketQuote();
                quote.setBusinessDate(price.getKey());
                // la chiave verso la serie la scrive la lista (market_quote_definition_id)
                definition.getQuotes().add(quote);
            } else if (quote.getPrice().compareTo(price.getValue()) == 0) {
                continue;
            }
            quote.setPrice(price.getValue());
            changed++;
        }
        return changed;
    }

    @Transactional
    public void delete(MarketQuoteDefinition mqd) {
        repository.delete(mqd);
    }

    @Transactional(readOnly = true)
    public List<MarketQuoteDefinition> findAll() {
        return repository.findAll(sortByCode);
    }
    
    @Transactional(readOnly = true)
    public MarketQuoteDefinition findByIdWithCountry(Integer id){
        return repository.findByIdWithCountry(id);
    }
    
    @Transactional(readOnly = true)
    public MarketQuoteDefinition findByCodeWithCountry(String code){
        return repository.findByCodeWithCountry(code);
    }

    @Transactional(readOnly = true)
    public MarketQuoteDefinition findByCodeWithQuotes(String code){
        return repository.findByCodeWithQuotes(code);
    }
}
