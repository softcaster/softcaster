import { useEffect, useState, type ReactNode } from 'react';
import { errorMessage } from '../api/client';
import type { CurrentRate } from '../api/types';
import { fmt, fmtDate } from '../components/format';

export interface ServerResult<T> {
    data?: T;
    error?: string;
}

/**
 * Risposta del server a una richiesta che cambia con il form (null = nessuna):
 * si chiede dopo una breve pausa, e mai quella di una richiesta superata.
 */
export const useServerResult = <R, T>(request: R | null, fetch: (r: R) => Promise<T>): ServerResult<T> => {
    const key = request === null ? null : JSON.stringify(request);
    const [result, setResult] = useState<(ServerResult<T> & { key: string }) | null>(null);

    useEffect(() => {
        if (!key) {
            return;
        }
        let active = true;
        const timer = setTimeout(() => {
            fetch(JSON.parse(key) as R)
                .then((data) => active && setResult({ key, data }))
                .catch((e) => active && setResult({ key, error: errorMessage(e) }));
        }, 300);
        return () => {
            active = false;
            clearTimeout(timer);
        };
    }, [key, fetch]);

    return result && result.key === key ? result : {};
};

/** Fixing da cui viene il tasso corrente, o il motivo per cui manca. */
export const currentRateNote = (rate?: CurrentRate | null, error?: string): ReactNode => {
    if (error) {
        return <span className="text-red-600">{error}</span>;
    }
    return rate && `${rate.index} ${fmt(rate.indexFixing * 100, 3)}% of ${fmtDate(rate.fixingDate)} + spread${rate.estimated ? ' (estimate)' : ''}`;
};
