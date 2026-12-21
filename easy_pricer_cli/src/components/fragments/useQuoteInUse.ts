import { useEffect, useRef, useState } from 'react';
import type { PricingRequest, QuoteInUseDto } from '../services/dto.ts';
import { fetchQuoteInUse } from '../services/services';

/**
 * Prezzo in uso per lo strumento scelto: quello ufficiale del giorno se e' stato
 * salvato, altrimenti l'ultimo del buffer. Con prefill il prezzo va nel campo
 * Reference price; senza, il campo resta vuoto (= quotazione, la legge il server).
 */
export const useQuoteInUse = (data: PricingRequest, onChange: (data: PricingRequest) => void,
    prefill: boolean): QuoteInUseDto | null => {

    const [loaded, setLoaded] = useState<{ isin: string; quote: QuoteInUseDto | null } | null>(null);
    // i valori correnti quando arriva la risposta: la request puo' essere cambiata
    const latest = useRef({ data, onChange });
    useEffect(() => {
        latest.current = { data, onChange };
    });

    const isin = data.isin;
    useEffect(() => {
        if (!isin) return;
        let active = true;
        fetchQuoteInUse(isin).then((quote) => {
            if (!active) return;
            setLoaded({ isin, quote });
            if (prefill) {
                // senza quotazione il campo si svuota: il prezzo dello strumento precedente non vale
                latest.current.onChange({ ...latest.current.data, referencePrice: quote?.price ?? undefined });
            }
        });
        return () => { active = false; };
    }, [isin, prefill]);

    // la quotazione dello strumento precedente non si mostra
    return loaded && loaded.isin === isin ? loaded.quote : null;
};
