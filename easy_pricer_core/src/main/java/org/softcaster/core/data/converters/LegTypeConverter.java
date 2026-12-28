package org.softcaster.core.data.converters;

import jakarta.persistence.Converter;
import org.softcaster.engine.enums.LegType;

@Converter(autoApply = true)
public class LegTypeConverter extends AbstractIdentifiableEnumConverter<LegType> {

    public LegTypeConverter() {
        super(LegType.class);
    }
}
