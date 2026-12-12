package org.softcaster.engine.enums;

/**
 * Formato di visualizzazione del prezzo di uno strumento (master_data.price_display).
 * I Treasury USA e i future CME su T-Note/T-Bond quotano in 32esimi
 * (104'232 = 104 + 23.25/32); tutto il resto in decimali.
 */
public enum PriceDisplay implements IdentifiableEnum {
    DECIMAL(1, "DECIMAL", "Decimal"),
    THIRTY_SECONDS(2, "32NDS", "32nds");

    private final int id;
    private final String code;
    private final String description;

    PriceDisplay(int id, String code, String description) {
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

    public static PriceDisplay fromId(int id) {
        return IdentifiableEnum.fromId(PriceDisplay.class, id);
    }

    public static PriceDisplay fromCode(String code) {
        return IdentifiableEnum.fromCode(PriceDisplay.class, code);
    }
}
