-- Prezzi ufficiali di fine giornata: instrument_quote_hist (finora vuota e non usata)
-- tiene un prezzo per quotazione e giorno; instrument_quote resta l'ultimo prezzo (intraday).
-- Da lanciare una volta: psql -U sofie -d sofie -v ON_ERROR_STOP=1 -f alter_instrument_quote_hist.sql
BEGIN;

-- stesso nome e significato di instrument_quote.price_date: il giorno del prezzo
ALTER TABLE public.instrument_quote_hist RENAME COLUMN update_date TO price_date;
-- come instrument_quote.code (codici oltre i 25 caratteri, es. 8116/2026/12/ATM@EUUZ6_C1140)
ALTER TABLE public.instrument_quote_hist ALTER COLUMN code TYPE character varying(255);
ALTER TABLE public.instrument_quote_hist ADD COLUMN provider character varying(50);
ALTER TABLE public.instrument_quote_hist ADD COLUMN price_time time without time zone;
ALTER TABLE public.instrument_quote_hist ADD COLUMN saved_at timestamp without time zone NOT NULL DEFAULT now();
CREATE INDEX idx_instrument_quote_hist_price_date ON public.instrument_quote_hist USING btree (price_date);

COMMENT ON TABLE public.instrument_quote_hist IS 'Official end of day prices, one per quote and day';

COMMIT;
