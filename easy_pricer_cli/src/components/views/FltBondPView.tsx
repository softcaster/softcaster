import { GenericPricingView } from './GenericPricingView';
import { FltBondPForm } from '../fragments/FltBondPForm';
import { BondDetails } from '../fragments/BondDetails';
import { fetchFRBMasterDataDto2 } from '../services/services';

const FltBondPView = () => (
    <GenericPricingView
        fetchMasterData={fetchFRBMasterDataDto2}
        FormComponent={FltBondPForm}
        FormDetail={BondDetails}
    />
);

export default FltBondPView;
