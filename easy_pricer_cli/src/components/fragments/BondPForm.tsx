import { InputNumber } from 'primereact/inputnumber';
import { InputText } from 'primereact/inputtext';
import { Calendar } from 'primereact/calendar';
import { InstrumentField, YCurveField } from './FormFields';
import { QuoteInUseNote } from './QuoteInUse.tsx';
import { useQuoteInUse } from './useQuoteInUse.ts';
import { Dropdown } from 'primereact/dropdown';
import { useState } from 'react';
import type { DiscountCurveDto, MasterDataDto, PricingRequest, PricingResponse } from '../services/dto.ts';

// ANNUAL: rendimento effettivo, come Borsa Italiana / MOT;
// COUPON_FREQUENCY: capitalizzazione alla frequenza cedolare (semestrale per i BTP), come dealer e bond future
const YIELD_CONVENTIONS = [
    { label: 'Annual (effective, Borsa Italiana)', value: 'ANNUAL' },
    { label: 'Coupon frequency (street, futures)', value: 'COUPON_FREQUENCY' }
];

interface BondPricingFormProps {
    masterDataList: MasterDataDto[];
    discountCurveList: DiscountCurveDto[];
    data: PricingRequest;
    results: PricingResponse;
    onChange: (data: PricingRequest) => void;
}

//Il modulo riceve l'oggetto trade come prop
export const BondPForm = ({ masterDataList, discountCurveList, data, results, onChange }: BondPricingFormProps) => {

    // Funzione helper per aggiornare Isin e Issue description
    const updateIsin = (field: string, value: any) => {
        console.log(field + " " + value.code);
        setMasterData(value);
        // la curva scelta vale per il titolo precedente: si torna a quella collegata
        onChange({ ...data, ['isin']: value.code, yieldCurve: '' });
    };
    
    // Funzione helper per aggiornare solo un campo della request
    const updateRequest = (field: string, value: any) => {
        onChange({ ...data, [field]: value });
    };
    const [masterData, setMasterData] = useState<MasterDataDto>();
    // solo le curve nella valuta del titolo (o senza valuta)
    const curves = discountCurveList.filter(c => !masterData?.currency || !c.currency || c.currency === masterData.currency);
    const curveUsed = discountCurveList.find(c => c.code === results.discountCurve);
    const quoteInUse = useQuoteInUse(data, onChange, true);

    return (
        <div className="surface-ground p-3 border-bottom-1 surface-border">
            {/* align-items-end è la chiave per la linea dritta */}
            <div className="grid p-fluid align-items-end">

                <InstrumentField
                    label="Bond Contract"
                    value={masterData}
                    options={masterDataList}
                    onChange={(val) => updateIsin('masterData', val)}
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
                    <label className="block mb-2 font-bold text-sm">Reference date</label>
                    <Calendar
                        value={data.referenceDate}
                        onChange={(e) => updateRequest('referenceDate', e.value as Date)}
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
                <div className="col-12 md:col-3">
                    {/* convenzione di yield, duration e DV01: il prezzo non cambia */}
                    <label className="block mb-2 font-bold text-sm">Yield convention</label>
                    <Dropdown
                        value={data.yieldConvention ?? 'ANNUAL'}
                        options={YIELD_CONVENTIONS}
                        optionLabel="label"
                        optionValue="value"
                        onChange={(e) => updateRequest('yieldConvention', e.value)}
                        className="w-full" />
                </div>
                {/* vuota = curva collegata al titolo (issuer_curve_link, poi ac_dc_bcy_link) */}
                <YCurveField
                    label="Discount Curve"
                    value={curves.find(c => c.code === data.yieldCurve) || null}
                    options={curves}
                    onChange={(val) => updateRequest('yieldCurve', val?.code ?? '')}
                    placeholder="Linked to the bond"
                    showClear
                />
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Theoretical price</label>
                    {results.discountCurve && (
                        <small className="block mb-2 text-500">
                            {results.discountCurve}{curveUsed?.source ? ` - ${curveUsed.source}` : ''}
                        </small>
                    )}
                    <InputNumber
                        value={results.theoreticalPrice}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    {/* > 0: il prezzo indicato e' piu' caro del teorico */}
                    <label className="block mb-2 font-bold text-sm">Reference - theoretical price</label>
                    <InputNumber
                        value={results.priceDifference}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Gross accrued interest</label>
                    <InputNumber
                        value={results.accruedInterest}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Gross yield to maturity</label>
                    <InputNumber
                        value={results.yieldToMaturity != null ? results.yieldToMaturity * 100. : null}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">Modified Duration</label>
                    <InputNumber 
                        value={results.modifiedDuration}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
                <div className="col-12 md:col-3">
                    <label className="block mb-2 font-bold text-sm">DV01</label>
                    <InputNumber 
                        value={results.dv01}
                        readOnly
                        disabled
                        mode="decimal" minFractionDigits={5} placeholder="0.00000"
                        inputStyle={{ textAlign: 'right' }}
                        className="w-full" />
                </div>
            </div>
        </div >
    );

};
