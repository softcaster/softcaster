import { InputNumber } from 'primereact/inputnumber';
import { InputText } from 'primereact/inputtext';
import { Calendar } from 'primereact/calendar';
import { InstrumentField, YCurveField } from './FormFields';
import { QuoteInUseNote } from './QuoteInUse.tsx';
import { useQuoteInUse } from './useQuoteInUse.ts';
import { useState } from 'react';
import type { DiscountCurveDto, MasterDataDto, PricingRequest, PricingResponse } from '../services/dto.ts';

interface FltBondPricingFormProps {
    masterDataList: MasterDataDto[];
    discountCurveList: DiscountCurveDto[];
    data: PricingRequest;
    results: PricingResponse;
    onChange: (data: PricingRequest) => void;
}

interface ResultFieldProps {
    label: string;
    value?: number | null;
    note?: string;      // sotto la label, es. curva usata
    digits?: number;
}

const ResultField = ({ label, value, note, digits = 5 }: ResultFieldProps) => (
    <div className="col-12 md:col-3">
        <label className="block mb-2 font-bold text-sm">{label}</label>
        {note && <small className="block mb-2 text-500">{note}</small>}
        <InputNumber
            value={value ?? null}
            readOnly
            disabled
            mode="decimal" minFractionDigits={digits} maxFractionDigits={digits} placeholder={(0).toFixed(digits)}
            inputStyle={{ textAlign: 'right' }}
            className="w-full" />
    </div>
);

/** Titoli a tasso variabile (CCT): come BondPForm, con la curva delle cedole future. */
export const FltBondPForm = ({ masterDataList, discountCurveList, data, results, onChange }: FltBondPricingFormProps) => {

    const [masterData, setMasterData] = useState<MasterDataDto>();
    const quoteInUse = useQuoteInUse(data, onChange, true);

    const updateRequest = (field: keyof PricingRequest, value: unknown) => {
        onChange({ ...data, [field]: value });
    };

    const updateIsin = (value: MasterDataDto) => {
        setMasterData(value);
        // le curve scelte valgono per il titolo precedente: si torna a quelle collegate
        onChange({ ...data, isin: value.code, projectionCurve: '', yieldCurve: '' });
    };

    // solo le curve nella valuta del titolo (o senza valuta)
    const discountCurves = discountCurveList.filter(c => !masterData?.currency || !c.currency || c.currency === masterData.currency);
    // le cedole non contengono il rischio emittente: niente curve con spread
    const projectionCurves = discountCurves.filter(c => c.kind === 'YIELD');

    const describe = (code?: string) => {
        const source = discountCurveList.find(c => c.code === code)?.source;
        return code && (source ? `${code} - ${source}` : code);
    };
    // come sono state stimate le cedole future
    const projection = () => {
        switch (results.projectionMethod) {
            case 'LAST_COUPON':
                return 'Last coupon repeated';
            case 'CURRENT_INDEX':
                return results.indexFixingDate
                    ? `Index fixing of ${results.indexFixingDate.split('-').reverse().join('/')} + spread`
                    : 'Index rate typed + spread';
            default:
                return describe(results.projectionCurve);
        }
    };
    const percent = (value?: number) => value != null ? value * 100 : null;

    return (
        <div className="surface-ground p-3 border-bottom-1 surface-border">
            <div className="grid p-fluid align-items-end">

                <InstrumentField
                    label="Bond Contract"
                    value={masterData}
                    options={masterDataList}
                    onChange={updateIsin}
                />
                <div className="col-12 md:col-6">
                    <label className="block mb-2 font-bold text-sm">Description</label>
                    <InputText value={masterData?.description || ''} readOnly className="surface-100" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Reference date</label>
                    <Calendar
                        value={data.referenceDate}
                        onChange={(e) => updateRequest('referenceDate', e.value)}
                        showIcon dateFormat="dd/mm/yy" />
                </div>

                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Reference price</label>
                    <QuoteInUseNote quote={quoteInUse} />
                    <InputNumber
                        value={data.referencePrice}
                        onValueChange={(e) => updateRequest('referencePrice', e.value)}
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                {/* vuota = metodo in anagrafica: curva del titolo, ultima cedola o indice corrente */}
                <YCurveField
                    label="Projection Curve"
                    value={projectionCurves.find(c => c.code === data.projectionCurve) || null}
                    options={projectionCurves}
                    onChange={(val) => updateRequest('projectionCurve', val?.code ?? '')}
                    placeholder="Method of the bond"
                    showClear
                />
                {/* vuota = curva collegata al titolo (issuer_curve_link, poi ac_dc_bcy_link) */}
                <YCurveField
                    label="Discount Curve"
                    value={discountCurves.find(c => c.code === data.yieldCurve) || null}
                    options={discountCurves}
                    onChange={(val) => updateRequest('yieldCurve', val?.code ?? '')}
                    placeholder="Linked to the bond"
                    showClear
                />
                <div className="col-12 md:col-3">
                    {/* livello corrente dell'indice: discount margin e, con CURRENT_INDEX, cedole future */}
                    <label className="block mb-2 font-bold text-sm">Index rate %</label>
                    <InputNumber
                        value={percent(data.referenceRate)}
                        onValueChange={(e) => updateRequest('referenceRate', e.value != null ? e.value / 100 : undefined)}
                        mode="decimal" minFractionDigits={3} maxFractionDigits={5} placeholder="From projection"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>

                <ResultField label="Theoretical price" value={results.theoreticalPrice} note={describe(results.discountCurve)} />
                {/* > 0: il prezzo indicato e' piu' caro del teorico */}
                <ResultField label="Reference - theoretical price" value={results.priceDifference} />
                <ResultField label="Gross accrued interest" value={results.accruedInterest} />
                {/* sulle cedole proiettate */}
                <ResultField label="Gross yield to maturity" value={percent(results.yieldToMaturity)} note={projection()} />

                <ResultField label="Discount margin (bp)" digits={2}
                    value={results.discountMargin != null ? results.discountMargin * 10000 : null}
                    note={results.referenceRate != null ? `Index rate ${(results.referenceRate * 100).toFixed(3)}%` : undefined} />
                {/* allo spread, cedole ferme: circa la vita residua */}
                <ResultField label="Spread duration" value={results.marginDuration} />
                {/* ai tassi, cedole e sconto insieme: circa il tempo al prossimo fixing */}
                <ResultField label="Rate duration" value={results.realMarginDuration} />
                {/* 1 bp di rendimento a cedole proiettate ferme */}
                <ResultField label="DV01 (yield)" value={results.dv01} />
            </div>
        </div>
    );
};
