-- ============================================================================
-- Titoli registrati con ammortamento SAS (rata costante) che rimborsano tutto
-- a scadenza: diventano IOL (bullet). Il dato non entra nel prezzo dei titoli.
-- Solo titoli (security_master_data) con un unico rimborso, alla data di
-- scadenza: mutui e titoli ammortizzati non si toccano.
-- Si puo' rilanciare: la seconda volta non trova nulla da aggiornare.
-- ============================================================================
BEGIN;

UPDATE cash_flow_master_data c
SET amortization_schedule = (SELECT id_amortization_schedule FROM amortization_schedule WHERE code = 'IOL')
FROM security_master_data s, master_data m
WHERE s.id_master_data = c.id_master_data
  AND m.id_master_data = c.id_master_data
  AND c.amortization_schedule = (SELECT id_amortization_schedule FROM amortization_schedule WHERE code = 'SAS')
  AND (SELECT count(*) = 1 AND max(i.end_date) = m.maturity_date
       FROM cash_flow_item i
       WHERE i.master_data = c.id_master_data AND i.amount <> 0)
RETURNING m.code;

COMMIT;