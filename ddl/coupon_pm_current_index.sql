-- ============================================================================
-- Nuovo metodo di proiezione delle cedole: CURRENT_INDEX = ultimo fixing
-- pubblicato dell'indice + spread. Aggiunge solo la voce: nessun titolo cambia
-- metodo. Si puo' rilanciare.
-- ============================================================================
INSERT INTO coupon_pm (coupon_pm_id, code, description)
VALUES (5, 'CURRENT_INDEX', 'Current Index')
ON CONFLICT DO NOTHING;
