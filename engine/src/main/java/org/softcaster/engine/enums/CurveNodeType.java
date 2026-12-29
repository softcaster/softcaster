/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Enum.java to edit this template
 */
package org.softcaster.engine.enums;

/**
 *
 * @author ep
 */
public enum CurveNodeType implements IdentifiableEnum {

    MONEY_MARKET(1, "MONEY_MARKET", "Money Market"),
    SWAP(2, "SWAP", "Swap"),
    ZERO_RATES(3, "ZERO_RATES", "Zero Rate"),
    PAR_YIELD(4, "PAR_YIELD", "Par Yield"),
    OIS(5, "OIS", "Ois"),
    // future su un tasso a tre mesi (es. FEU3, Euribor 3M): vedi CurveBootstrapper
    FUTURE(6, "FUTURE", "Future");

    private final int id;
    private final String code;
    private final String description;

    CurveNodeType(int id, String code, String description) {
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

    public static CurveNodeType fromId(int id) {
        return IdentifiableEnum.fromId(CurveNodeType.class, id);
    }

    public static CurveNodeType fromCode(String code) {
        return IdentifiableEnum.fromCode(CurveNodeType.class, code);
    }
}

