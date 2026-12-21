import { InputNumber } from 'primereact/inputnumber';
import { InputText } from 'primereact/inputtext';
import { Calendar } from 'primereact/calendar';
import { Message } from 'primereact/message';
import { InstrumentField, YCurveField } from './FormFields.tsx';
import { QuoteInUseNote } from './QuoteInUse.tsx';
import { useQuoteInUse } from './useQuoteInUse.ts';
import { useEffect, useState } from 'react';
import type { PricingRequest, PricingResponse, YieldCurveDto, GenericMasterDataDto } from '../services/dto.ts';
import { fetchXRBMasterDataDto2 } from '../services/services';

// campo di sola lettura per i risultati
const OutputField = ({ label, value, digits }: { label: string; value?: number | null; digits: number }) => (
    <div className="col-12 md:col-3">
        <label className="block mb-2 font-bold text-sm">{label}</label>
        <InputNumber
            value={value ?? null}
            readOnly
            disabled
            mode="decimal" minFractionDigits={digits} maxFractionDigits={digits}
            inputStyle={{ textAlign: 'right' }}
            className="w-full" />
    </div>
);

interface BondFuturePricingFormProps {
    masterDataList: GenericMasterDataDto[];
    yieldCurveList: YieldCurveDto[];
    data: PricingRequest;
    results: PricingResponse;
    onChange: (data: PricingRequest) => void;
}

//Il modulo riceve l'oggetto trade come prop
export const BondFuturePForm = ({ masterDataList, yieldCurveList, data, results, onChange }: BondFuturePricingFormProps) => {

    // con la curva repo selezionata il server ignora il tasso repo
    const hasRepoCurve = !!data.domesticRCurve;
    // formato del prezzo dall'anagrafica del contratto (Treasury futures CME: 32esimi)
    const thirtySeconds = results.priceDisplay === '32NDS';

    // Funzione helper per aggiornare Isin e Issue description
    const updateIsin = (value: any) => {
        setMasterData(value);
        onChange({ ...data, ['isin']: value.code });
    };

    // Funzione helper per aggiornare solo un campo della request
    const updateRequest = (field: string, value: any) => {
        onChange({ ...data, [field]: value });
    };
    const [masterData, setMasterData] = useState<GenericMasterDataDto>();
    const quoteInUse = useQuoteInUse(data, onChange, false);

    // titoli a tasso fisso per la copertura
    const [bondList, setBondList] = useState<GenericMasterDataDto[]>([]);
    const [hedgeBond, setHedgeBond] = useState<GenericMasterDataDto | null>(null);
    useEffect(() => {
        fetchXRBMasterDataDto2().then(setBondList);
    }, []);

    return (
        <div className="surface-ground p-3 border-bottom-1 surface-border">
            {/* prezzi del paniere (o del titolo coperto) di un giorno diverso dalla data di riferimento */}
            {(results.quoteWarnings ?? []).length > 0 && (
                <Message severity="warn" className="w-full justify-content-start mb-3"
                    text={'Prices not of the reference date: ' + results.quoteWarnings!.join('; ')} />
            )}
            {/* align-items-end è la chiave per la linea dritta */}
            <div className="grid p-fluid align-items-end">

                <InstrumentField
                    label="Bond Future Contract"
                    value={masterData}
                    options={masterDataList}
                    onChange={(val) => updateIsin(val)}
                />

                <div className="col-12 md:col-6">
                    {/* Usiamo una classe per le label per controllarne l'altezza nel CSS */}
                    <label className="block mb-2 font-bold text-sm">Description</label>
                    <InputText
                        value={masterData?.description || ''}
                        readOnly
                        className="surface-100"
                    />
                </div>

                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Reference price date</label>
                    <Calendar
                        value={data.referenceDate}
                        onChange={(e) => updateRequest('referenceDate', e.value as Date)}
                        showIcon dateFormat="dd/mm/yy" />
                </div>

                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Reference price</label>
                    <QuoteInUseNote quote={quoteInUse} />
                    {/* vuoto = quotazione in anagrafica, con il controllo della data del prezzo */}
                    <InputNumber
                        value={data.referencePrice ?? null}
                        onValueChange={(e) => updateRequest('referencePrice', e.value ?? undefined)}
                        mode="decimal" minFractionDigits={5}
                        placeholder={results.quotedFuturePrice != null
                            ? `quote ${results.quotedFuturePrice.toFixed(5)}` : 'empty = quote'}
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>

                <YCurveField
                    label={'Repo Curve'}
                    value={yieldCurveList.find(c => c.code === data.domesticRCurve) || null}
                    options={yieldCurveList}
                    onChange={(val) => updateRequest('domesticRCurve', val ? val.code : '')}
                    showClear
                />

                <div className="col-12 md:col-3">
                    {/* con la curva: repo a termine fino alla consegna calcolato dal server (base della valuta);
                        senza curva: tasso repo inserito a mano */}
                    <label className="block mb-2 font-bold text-sm">{hasRepoCurve ? 'Term repo % (curve)' : 'Repo rate %'}</label>
                    <InputNumber
                        value={hasRepoCurve
                            ? (results.termRepoRate != null ? results.termRepoRate * 100. : null)
                            : (data.domesticRate != null ? data.domesticRate * 100. : null)}
                        onValueChange={(e) => {
                            if (!hasRepoCurve) {
                                updateRequest('domesticRate', e.value != null ? e.value / 100. : undefined);
                            }
                        }}
                        disabled={hasRepoCurve}
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Theoretical Price</label>
                    <InputNumber
                        value={results.theoreticalPrice}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">CTD</label>
                    <InputText
                        value={results.ctd || ''}
                        readOnly
                        disabled
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">CTD yield %</label>
                    <InputNumber
                        value={results.ctdYield != null ? results.ctdYield * 100. : null}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">CTD modified duration</label>
                    <InputNumber
                        value={results.ctdModifiedDuration}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">CTD DV01</label>
                    <InputNumber
                        value={results.ctdDv01}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    {/* prezzo a termine del CTD - prezzo del future x CF: vicino a zero se il future e' al fair value */}
                    <label className="block mb-2 font-bold text-sm">CTD net basis</label>
                    <InputNumber
                        value={results.ctdNetBasis}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    {/* rendimento del cash-and-carry sul CTD: da confrontare con il repo a termine */}
                    <label className="block mb-2 font-bold text-sm">CTD implied repo %</label>
                    <InputNumber
                        value={results.ctdImpliedRepo != null ? results.ctdImpliedRepo * 100. : null}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Future DV01</label>
                    <InputNumber
                        value={results.futureDv01}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
            </div>

            {/* Opzione di qualita' del venditore (consegna fisica): rendimenti del paniere spostati in
                parallelo fino alla consegna con volatilita' normale; vuoto = dalla superficie del
                contratto (es. FV-VOL da QuikVol), se c'e', altrimenti non calcolata */}
            <h4 className="mt-4 mb-2">Delivery option (quality)</h4>
            <div className="grid p-fluid align-items-end">
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Yield volatility (bp/year)</label>
                    <InputNumber
                        value={data.yieldVolatilityBp ?? null}
                        onValueChange={(e) => updateRequest('yieldVolatilityBp', e.value ?? undefined)}
                        mode="decimal" maxFractionDigits={1} placeholder="e.g. 90 (empty = vol surface, if any)"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <OutputField label="Yield volatility used (bp/year)" value={results.yieldVolatilityBp} digits={1} />
                <div className="col-12 md:col-6">
                    <label className="block mb-2 font-bold text-sm">Volatility source</label>
                    <InputText
                        value={results.volatilitySource ?? ''}
                        readOnly
                        disabled
                        className="w-full" />
                </div>
                <OutputField label="Option value" value={results.deliveryOptionValue} digits={5} />
                {/* 32esimi solo per i contratti quotati cosi' in anagrafica (price_display) */}
                {thirtySeconds && <OutputField label="Option value (32nds)"
                    value={results.deliveryOptionValue != null ? results.deliveryOptionValue * 32. : undefined} digits={2} />}
                <OutputField label="Option-adjusted price" value={results.optionAdjustedPrice} digits={5} />
                <OutputField label="Quoted - adjusted (+ rich, - cheap)" value={results.optionAdjustedBasis} digits={5} />
                {thirtySeconds && <OutputField label="Quoted - adjusted (32nds)"
                    value={results.optionAdjustedBasis != null ? results.optionAdjustedBasis * 32. : undefined} digits={2} />}
                <OutputField label="Future DV01 (option-adjusted)" value={results.futureDv01OptionAdjusted} digits={5} />
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">CTD probability at delivery</label>
                    <InputText
                        value={(results.ctdProbabilities ?? [])
                            .filter(p => p.probability >= 0.0005)
                            .sort((a, b) => b.probability - a.probability)
                            .map(p => `${p.isin} ${(p.probability * 100).toFixed(1)}%`)
                            .join(', ')}
                        readOnly
                        disabled
                        className="w-full" />
                </div>
            </div>

            {/* Copertura DV01 di una posizione in BTP: HR = DV01 titolo / DV01 CTD x CF.
                Il server valuta il titolo con yield semestrale, la stessa convenzione del CTD. */}
            <h4 className="mt-4 mb-2">DV01 hedge</h4>
            <div className="grid p-fluid align-items-end">
                <InstrumentField
                    label="Hedged bond"
                    value={hedgeBond}
                    options={bondList}
                    onChange={(val) => {
                        setHedgeBond(val);
                        updateRequest('hedgeIsin', val ? val.code : '');
                    }}
                />
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Nominal (long +, short -)</label>
                    <InputNumber
                        value={data.hedgeNominal ?? null}
                        onValueChange={(e) => updateRequest('hedgeNominal', e.value ?? undefined)}
                        mode="decimal" maxFractionDigits={0} placeholder="e.g. 10,000,000 (empty = no hedge)"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Bond clean price (empty = quote)</label>
                    <InputNumber
                        value={data.hedgePrice ?? null}
                        onValueChange={(e) => updateRequest('hedgePrice', e.value ?? undefined)}
                        mode="decimal" minFractionDigits={2} maxFractionDigits={5}
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <OutputField label="Bond price used" value={results.hedgePrice} digits={5} />
                <OutputField label="Bond yield % (semi-annual)"
                    value={results.hedgeYield != null ? results.hedgeYield * 100. : undefined} digits={5} />
                <OutputField label="Bond modified duration" value={results.hedgeModifiedDuration} digits={5} />
                <OutputField label="Bond DV01 (per 100)" value={results.hedgeDv01} digits={5} />
                <OutputField label="Hedge ratio" value={results.hedgeRatio} digits={5} />
                <OutputField label="Position DV01" value={results.hedgePositionDv01} digits={2} />
                <OutputField label={`DV01 per contract${results.contractValue ? ` (${results.contractValue.toLocaleString()})` : ''}`}
                    value={results.contractDv01} digits={2} />
                <OutputField label="Contracts (exact)" value={results.hedgeContractsExact} digits={2} />
                <OutputField label="Contracts to sell (- = buy)" value={results.hedgeContracts} digits={0} />
                <OutputField label="Residual DV01" value={results.hedgeResidualDv01} digits={2} />
            </div>
        </div >
    );
};
