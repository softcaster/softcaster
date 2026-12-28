package org.softcaster.engine.enums;

/**
 * Gamba a cui appartiene un flusso (cash_flow_item.leg_type). Gli strumenti con
 * un solo piano di flussi (titoli, mutui) usano sempre LEG_1.
 */
public enum LegType implements IdentifiableEnum {

    LEG_1(1, "LEG_1", "Leg 1"),
    LEG_2(2, "LEG_2", "Leg 2");

    private final int id;
    private final String code;
    private final String description;

    LegType(int id, String code, String description) {
        this.id = id;
        this.code = code;
        this.description = description;
    }

    @Override
    public int getId() {
        return id;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getDescription() {
        return description;
    }

    public static LegType fromId(int id) {
        return IdentifiableEnum.fromId(LegType.class, id);
    }

    public static LegType fromCode(String code) {
        return IdentifiableEnum.fromCode(LegType.class, code);
    }
}
