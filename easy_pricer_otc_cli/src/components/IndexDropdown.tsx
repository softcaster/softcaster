import { useEffect, useState } from 'react';
import { Dropdown } from 'primereact/dropdown';
import { fetchRefRateIndexes } from '../api/services';
import type { Option } from '../api/types';

/**
 * Indice di un tasso variabile, scelto per codice e scadenza: lo stesso codice
 * (EURIBOR) puo' averne piu' di una. onChange('', null) = nessun indice.
 */
export const IndexDropdown = ({ code, months, disabled, onChange }: {
    code: string;
    months: number | null;
    disabled?: boolean;
    onChange: (code: string, months: number | null) => void;
}) => {
    const [indexes, setIndexes] = useState<Option[]>([]);

    useEffect(() => {
        // solo scadenze in mesi: overnight e settimanali non hanno indexMonths
        fetchRefRateIndexes()
            .then((list) => setIndexes(list.filter((i) => /^\d+M$/.test(i.tenor ?? ''))
                .map((i) => ({ label: i.description ?? `${i.code} ${i.tenor}`, value: `${i.code} ${i.tenor}` }))))
            .catch(() => setIndexes([]));
    }, []);

    // l'indice del form resta visibile anche se la lista non e' caricata
    const current = code ? `${code} ${months ?? '?'}M` : '';
    const options = !current || indexes.some((o) => o.value === current) ? indexes : [{ label: current, value: current }, ...indexes];
    const select = (key: string | null) => {
        const m = /^(.*) (\d+)M$/.exec(key ?? '');
        onChange(m ? m[1] : '', m ? Number(m[2]) : null);
    };

    return (
        <Dropdown value={current || null} options={options} disabled={disabled} showClear placeholder="No index"
            onChange={(e) => select(e.value ?? null)} />
    );
};
