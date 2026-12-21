-- Quotazioni e curve ufficiali, una per giorno:
--   official_instrument_quote (ex instrument_quote_hist) prezzi ufficiali
--   official_yield_curve_item tassi ufficiali delle curve
-- instrument_quote e yield_curve_item restano il buffer di lavoro.
-- Due date: official_date = giorno per cui il dato vale (data ufficiale del sistema),
-- price_date = giorno a cui il dato si riferisce davvero (dal provider), null = non nota.
-- Da lanciare una volta, con le applicazioni chiuse:
--   psql -U sofie -d sofie -v ON_ERROR_STOP=1 -f official_instrument_quote.sql
BEGIN;

-- ---------------------------------------------------------------------------
-- Prezzi
-- ---------------------------------------------------------------------------
ALTER TABLE public.instrument_quote_hist RENAME TO official_instrument_quote;
ALTER TABLE public.official_instrument_quote RENAME COLUMN id_instrument_quote_hist TO id_official_instrument_quote;
ALTER SEQUENCE public.instrument_quote_hist_s RENAME TO official_instrument_quote_s;
ALTER TABLE public.official_instrument_quote RENAME CONSTRAINT instrument_quote_hist_pkey TO official_instrument_quote_pkey;

-- finora i prezzi salvati erano solo quelli del giorno: le due date coincidono
ALTER TABLE public.official_instrument_quote ADD COLUMN official_date date;
UPDATE public.official_instrument_quote SET official_date = price_date;
ALTER TABLE public.official_instrument_quote ALTER COLUMN official_date SET NOT NULL;
ALTER TABLE public.official_instrument_quote ALTER COLUMN price_date DROP NOT NULL;

DROP INDEX public.idx_instrument_quote_hist_iqud;
DROP INDEX public.idx_instrument_quote_hist_price_date;
CREATE UNIQUE INDEX idx_official_instrument_quote_iqod ON public.official_instrument_quote USING btree (instrument_quote, official_date);
CREATE INDEX idx_official_instrument_quote_official_date ON public.official_instrument_quote USING btree (official_date);

COMMENT ON TABLE public.official_instrument_quote IS 'Official prices, one per quote and official date; used intraday when available and by the end of day';
COMMENT ON COLUMN public.official_instrument_quote.official_date IS 'Day the price is official for (system official date when saved)';
COMMENT ON COLUMN public.official_instrument_quote.price_date IS 'Day the price actually refers to (provider); different from official_date only if confirmed by the user, null = unknown';

-- ---------------------------------------------------------------------------
-- Curve
-- ---------------------------------------------------------------------------
ALTER TABLE public.yield_curve_item ADD COLUMN price_date date;
COMMENT ON COLUMN public.yield_curve_item.price_date IS 'Day the rate refers to; null = unknown (rates loaded by hand or before this column)';

CREATE TABLE public.official_yield_curve_item (
    id_official_yield_curve_item integer NOT NULL,
    yield_curve integer NOT NULL,
    official_date date NOT NULL,
    price_date date,
    ric character varying(25) NOT NULL,
    offset_type smallint NOT NULL,
    offset_value smallint NOT NULL,
    bid numeric(28,10) NOT NULL,
    ask numeric(28,10) NOT NULL,
    compounding integer NOT NULL,
    daycount integer NOT NULL,
    node_type integer NOT NULL,
    saved_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT official_yield_curve_item_pkey PRIMARY KEY (id_official_yield_curve_item),
    CONSTRAINT fk_oyci_yield_curve FOREIGN KEY (yield_curve) REFERENCES public.yield_curve(id_yield_curve),
    CONSTRAINT fk_oyci_daycount FOREIGN KEY (daycount) REFERENCES public.daycount(id_daycount),
    CONSTRAINT fk_oyci_node_type FOREIGN KEY (node_type) REFERENCES public.node_type(node_type_id)
);
CREATE UNIQUE INDEX idx_official_yield_curve_item_ric ON public.official_yield_curve_item USING btree (yield_curve, official_date, ric);

CREATE SEQUENCE public.official_yield_curve_item_s
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;

COMMENT ON TABLE public.official_yield_curve_item IS 'Official curve rates, a whole curve per official date; used intraday when available and by the end of day';

COMMIT;