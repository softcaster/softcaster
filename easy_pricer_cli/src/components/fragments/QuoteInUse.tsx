import type { QuoteInUseDto } from '../services/dto.ts';

/** Prezzo in uso e origine (ufficiale del giorno o buffer), sotto la label del prezzo. */
export const QuoteInUseNote = ({ quote }: { quote: QuoteInUseDto | null }) => (
    quote && (
        <small className={`block mb-2 ${quote.official ? 'text-green-600' : 'text-orange-600'}`}>
            {quote.price != null ? `${quote.code} ${quote.price.toFixed(5)} - ${quote.source}` : quote.source}
        </small>
    )
);
