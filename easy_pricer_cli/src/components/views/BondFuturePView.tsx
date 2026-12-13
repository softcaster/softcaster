import { GenericPricingView2 } from './GenericPricingView2';
import { BondFuturePForm } from '../fragments/BondFuturePForm';
import { BondFutureDetails } from '../fragments/BondFutureDetails';
import { fetchBondFutureMasterDataDto, fetchYieldCurveDto} from '../services/services';
import {
    DEFAULT_FWD_PRICING_REQUEST, DEFAULT_PRICING_RESPONSE, calculateFwdBondPricing
} from '../services/dto';

const BondFuturePView = () => (
    <GenericPricingView2
        fetchMasterData={fetchBondFutureMasterDataDto}
        fetchYieldCurveDto={fetchYieldCurveDto}
        calculatePricing={calculateFwdBondPricing}
        // prezzo del future vuoto = quotazione in anagrafica (il server ne controlla la data)
        defaultRequest={{ ...DEFAULT_FWD_PRICING_REQUEST, referencePrice: undefined }}
        defaultResponse={DEFAULT_PRICING_RESPONSE}
        FormComponent={BondFuturePForm}
        FormDetail={BondFutureDetails}
    />
);

export default BondFuturePView;
