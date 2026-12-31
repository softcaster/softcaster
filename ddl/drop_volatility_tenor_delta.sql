-- ============================================================================
-- Toglie tenor e delta dai punti di volatilita' (corrente e storico): li
-- valorizzava solo il vecchio import CME per delta. Le fonti attuali
-- (QuikStrike Settlements, Eurex) quotano per scadenza e strike.
-- Punti, scadenze, strike e volatilita' restano; per le rilevazioni EURUSD-VOL
-- del vecchio import si perde l'indicazione di tenor e delta.
-- Da applicare insieme ai programmi aggiornati: quelli vecchi leggono le
-- colonne. Si puo' rilanciare: la seconda volta non fa nulla.
-- ============================================================================
BEGIN;

DROP INDEX IF EXISTS uq_volatility_point_tenor;
ALTER TABLE volatility_point DROP CONSTRAINT IF EXISTS ck_volatility_point_tenor;
ALTER TABLE volatility_point DROP COLUMN IF EXISTS tenor, DROP COLUMN IF EXISTS delta;

ALTER TABLE volatility_point_hist DROP CONSTRAINT IF EXISTS ck_volatility_point_hist_tenor;
ALTER TABLE volatility_point_hist DROP COLUMN IF EXISTS tenor, DROP COLUMN IF EXISTS delta;

COMMIT;
