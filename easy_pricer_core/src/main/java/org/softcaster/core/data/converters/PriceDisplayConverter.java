package org.softcaster.core.data.converters;

import jakarta.persistence.Converter;
import org.softcaster.engine.enums.PriceDisplay;

@Converter(autoApply = true)
public class PriceDisplayConverter extends AbstractIdentifiableEnumConverter<PriceDisplay> {

    public PriceDisplayConverter() {
        super(PriceDisplay.class);
    }
}
