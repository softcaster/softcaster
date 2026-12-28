package org.softcaster.core.data;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketQuoteRepository extends JpaRepository<MarketQuote, Integer> {

    public MarketQuote findByMarketQuoteIdAndBusinessDate(Integer marketQuoteId, LocalDate businessDate);

    public MarketQuote findByMarketQuoteDefinitionAndBusinessDate(Integer marketQuoteDefinition, LocalDate businessDate);

    public List<MarketQuote> findByMarketQuoteDefinition(Integer marketQuoteDefinition);
}
