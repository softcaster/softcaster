# Piano: 5-Year T-Note Future (CME, ZF) nel sistema

Obiettivo: valutare ZF (prezzo teorico, CTD, net basis, implied repo), copertura DV01 e basis trade
con gli strumenti gia' esistenti (BondForwardCalculator, BondFuturePForm, BasisTradeView).

Le specifiche CME sono da verificare sulla pagina ufficiale (il sito non rispondeva il 11/12/2026):
nominale 100.000 $, paniere = note con durata originaria <= 5a3m e vita residua >= 4a2m al primo giorno
del mese di consegna, tick 1/4 di 1/32 (7,8125 $), ultimo giorno di negoziazione = ultimo lavorativo del
mese, ultima consegna = 3o lavorativo successivo, consegna fisica, CF al 6% con vita residua arrotondata
al mese.

## Cosa c'e' gia'

| Elemento | Stato |
|---|---|
| Calendario USD | ok: festivita' fisse + 2026/2027 (Good Friday incluso) |
| Base repo USD | ok: currency.daycount = ACT/360 |
| Curve repo | ok: `SOFR_OIS`, `TERMSOFR` |
| Consegna a scelta del venditore | ok: `future_master_data.delivery_date` (come CGBH27) |
| Import paniere | ok: `DeliverableBondsImportMgr` (deliverable_bonds.csv, CF da file) |
| Quotazioni future CME | ok: provider `CmeGroup`, codice `<productId>@<contratto>` (es. `58@6EH7`) |
| Quotazioni Treasury | `BondBlox` per ISIN (usato per US912810RB61) |
| Copertura / basis trade | ok: contract_value 100.000, yield semestrale (convenzione dei Treasury) |
| Prodotto ZF, scadenze, note a 5 anni, CF, prezzi | **mancano** |

## Passi

### 1. Codice (nessun impatto sul DB)
1. `market_data/.../cme/CmeGroup.parseQuote`: oggi legge `108'16+` ma non il formato a quarti dei ZF/ZT
   (`108'167` = 108 + 16,75/32; terza cifra 0/2/5/7 = 0/0,25/0,5/0,75 di 32esimo). Correggere e testare
   con un unit test su `108'16`, `108'16+`, `108'162`, `108'165`, `108'167`.
2. (facoltativo) Fattore di conversione CME calcolato nell'engine (formula al 6%, arrotondamento al mese
   per 2/3/5 anni, al trimestre per 10 anni e bond), solo come controllo del CF importato dal file CME.
3. (facoltativo) Visualizzazione/inserimento dei prezzi in 32esimi nei form future e basis trade.

### 2. Anagrafiche (prima su una copia del DB, poi su `sofie` dopo l'ok)
1. **Testata `future_product` ZF**: descrizione "5-Year T-Note Futures", contract_value 100000,
   tick_size 0.0078125, multiplier 0.01, settlement_type 1 (fisica, come FBTP/CGB), valuta USD,
   business_days 1, asset class BFU.
2. **Scadenze** (i future CME non hanno ISIN: come per CGBH27 si usa il codice anche come ISIN):
   - ZFH7: ultimo giorno di negoziazione 31/03/2027, `delivery_date` 05/04/2027 (3o lavorativo dopo);
   - ZFM7: 30/06/2027, `delivery_date` 06/07/2027 (il 05/07 e' festivo).
   Con carry positivo il venditore consegna l'ultimo giorno: per questo `delivery_date` = ultima consegna.
3. **Treasury note del paniere** (8-10 titoli per scadenza, elenco dalla tabella CF di CME):
   ISIN US91282C..., cedola semestrale, ACT/ACT ICMA, COMPOUNDED, business_days 1 (T+1), valuta USD.
   Attenzione alle cedole di fine mese (30/4-31/10, 31/5-30/11, ...): verificare che il generatore dei
   flussi (`generateCashFlows`) rispetti la regola di fine mese, altrimenti rateo e yield sono sbagliati.
   Strumento: lo stesso usato per i titoli canadesi del CGB (da confermare).
4. **Paniere**: righe in `deliverable_bonds.csv`
   `ZF;ZFH7;20270331;US91282C....;<cedola>;<scadenza yyyyMMdd>;<CF>` e import "Deliverables".
5. **Quotazioni**: ZF con provider `CmeGroup`, codice `<productId>@ZFH7` (product id CME del ZF da
   verificare, probabilmente 329); note con `BondBlox` per ISIN o prezzo inserito a mano.

### 3. Verifiche
- CF importati = tabella CME (e = formula, se si fa il punto 1.2).
- Prezzo teorico vs mercato su ZFH7; implied repo del CTD vs SOFR a termine: per i future USA ci si
  aspetta implied repo **sotto** il repo (net basis positivo = valore delle opzioni di consegna, che
  `XRBForwardPricer` non modella).
- DV01 del future dell'ordine di 40-50 $ per contratto.
- Copertura di una note con ZF e basis trade fino al 31/03/2027 nella pagina Basis Trade.

## Paniere ZFH7 (tabella Deliverables CME, 11/12/2026)

Prima data di consegna 01/03/2027. CF ricalcolati con la formula CME (6%, mesi interi): coincidono
tutti con la tabella. ISIN = "US" + CUSIP + cifra di controllo (Luhn), da confermare con una fonte.

| ISIN | Cedola | Scadenza | Data di godimento | Emissione (CME) | CF |
|---|---|---|---|---|---|
| US91282CQU89 | 4,125 | 31/05/2031 | 31/05/2026 | 01/06/2026 | 0,9317 |
| US91282CQX29 | 4,125 | 30/06/2031 | 30/06/2026 | 30/06/2026 | 0,9305 |
| US91282CRA17 | 4,375 | 31/07/2031 | 31/07/2026 | 31/07/2026 | 0,9387 |
| US91282CRK98 | 4,375 | 31/08/2031 | 31/08/2026 | 31/08/2026 | 0,9377 |
| US91282CRN38 | 5,000 | 30/09/2031 | 30/09/2026 | 30/09/2026 | 0,9611 |
| US91282CRT08 | 4,750 | 31/10/2031 | 31/10/2026 | 02/11/2026 | 0,9505 |
| US91282CRZ67 | 4,625 | 30/11/2031 | 30/11/2026 | 30/11/2026 | 0,9447 |

In anagrafica come data di emissione va la **data di godimento** (fine mese), non la data di
regolamento dell'asta: con 01/06 e 02/11 il generatore creerebbe una prima cedola corta.
Tutte le scadenze sono a fine mese: Generate CF con "End-of-month rule" spuntata.
CTD secondo CME (implied repo massimo, 4,28%): US91282CQU89, 4,125% 31/05/2031.

Righe per `deliverable_bonds.csv`:

```
ZF;ZFH7;20270331;US91282CQU89;4.125;20310531;0.9317
ZF;ZFH7;20270331;US91282CQX29;4.125;20310630;0.9305
ZF;ZFH7;20270331;US91282CRA17;4.375;20310731;0.9387
ZF;ZFH7;20270331;US91282CRK98;4.375;20310831;0.9377
ZF;ZFH7;20270331;US91282CRN38;5.0;20310930;0.9611
ZF;ZFH7;20270331;US91282CRT08;4.75;20311031;0.9505
ZF;ZFH7;20270331;US91282CRZ67;4.625;20311130;0.9447
```

## Domande aperte
- Con quale strumento sono stati creati i titoli canadesi del CGB (dialog MDS, SQL, import)? Lo stesso
  vale per le Treasury note.
- La tabella dei CF e l'elenco dei consegnabili vanno scaricati a mano dal sito CME (non risponde agli
  accessi automatici): ok?
- Scadenze da caricare: H7 e M7?
