// src/hooks/usePricingView.ts
import { useState, useEffect } from 'react';
import axios from 'axios';
import type { DiscountCurveDto, PricingRequest, PricingResponse } from '../services/dto';
import { DEFAULT_BOND_PRICING_REQUEST, DEFAULT_PRICING_RESPONSE } from '../services/dto';
import { useActions } from '../../context/ActionContext';
import { calculateBondPricing } from '../services/dto';
import { fetchDiscountCurveDto } from '../services/services';

export function usePricingView<TMaster>(
    fetchMasterData: () => Promise<TMaster[]>
) {
    const [masterDataList, setMasterDataList] = useState<TMaster[]>([]);
    const [discountCurveList, setDiscountCurveList] = useState<DiscountCurveDto[]>([]);
    const [request, setRequest] = useState<PricingRequest>(DEFAULT_BOND_PRICING_REQUEST);
    const [results, setResults] = useState<PricingResponse>(DEFAULT_PRICING_RESPONSE);
    const { setAction } = useActions();
    const { showToast } = useActions(); // Recupero showToast

    const handleCalculate = async () => {
        if (!request.isin) return;
        try {
            const data = await calculateBondPricing(request);
            setResults(data);
            // Notifica di successo
            showToast({
                severity: 'success',
                summary: 'Pricing Updated',
                detail: `Calculated for ${request.isin}`,
                life: 3000
            });
        } catch (err) {
            console.error("Errore calcolo:", err);
            // es. curva scelta non disponibile: i risultati del calcolo precedente non valgono
            setResults(DEFAULT_PRICING_RESPONSE);
            showToast({
                severity: 'error',
                summary: 'Pricing failed',
                detail: (axios.isAxiosError(err) && err.response?.data?.Error) || `${request.isin} not calculated`,
                life: 6000
            });
        }
    };

    useEffect(() => {
        setAction({
            // Aggiungiamo uno nuovo 'calculate'
            calculate: handleCalculate,
            new: () => { setRequest(DEFAULT_BOND_PRICING_REQUEST); setResults(DEFAULT_PRICING_RESPONSE); }
        });
    }, [request]); // Si ri-registra quando la request cambia


    const loadAll = async () => {
        try {
            const [mats, curves] = await Promise.all([
                fetchMasterData(),
                fetchDiscountCurveDto()
            ]);
            setMasterDataList(mats);
            setDiscountCurveList(curves);
        } catch (err) { console.error(err); }
    };

    useEffect(() => { loadAll(); }, []);

    return {
        masterDataList, discountCurveList, request, setRequest, results
    };
}
