package com.liteerp.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 多单位换算。
 *
 * <p>约定：库存永远只用「主单位」计量（{@code inv_stock.qty} 是主单位数量），
 * 单据行可以按副单位录入，落库前在这里折算成主单位。</p>
 *
 * <p>为什么不把换算率乘遍全系统：那样每条库存流水都可能带着不同单位，
 * 期末一对账就会有人问"这 3 到底是 3 吨还是 3 公斤"。只在一个入口折算，
 * 后面所有逻辑（成本、批次、报表）都不用知道单位的存在。</p>
 */
public final class Units {

    /** 折算精度：数量与单价都保留 4 位，够覆盖"元/克"级别的单价 */
    private static final int SCALE = 4;

    private Units() {
    }

    /**
     * 1 个「录入单位」等于多少个主单位。
     *
     * <p>录的是主单位、或者物料没有配副单位、或者换算率不合法，一律按 1 处理——
     * 宁可当成主单位，也不要因为主数据没配全就把单据拦下来。
     */
    public static BigDecimal rate(String inputUnit, String mainUnit,
                                  String auxUnit, BigDecimal auxRate) {
        if (inputUnit == null || inputUnit.isBlank()) {
            return BigDecimal.ONE;
        }
        if (mainUnit != null && inputUnit.equals(mainUnit)) {
            return BigDecimal.ONE;
        }
        if (auxUnit != null && inputUnit.equals(auxUnit)
                && auxRate != null && auxRate.signum() > 0) {
            return auxRate;
        }
        return BigDecimal.ONE;
    }

    /** 录入数量 → 主单位数量 */
    public static BigDecimal toMainQty(BigDecimal inputQty, BigDecimal rate) {
        if (inputQty == null) {
            return BigDecimal.ZERO;
        }
        return inputQty.multiply(rate).setScale(SCALE, RoundingMode.HALF_UP);
    }

    /** 录入单价（按副单位）→ 主单位单价；按主单位录入时原样返回，避免无意义的除法舍入 */
    public static BigDecimal toMainPrice(BigDecimal inputPrice, BigDecimal rate) {
        if (inputPrice == null) {
            return BigDecimal.ZERO;
        }
        if (rate == null || rate.compareTo(BigDecimal.ONE) == 0) {
            return inputPrice;
        }
        return inputPrice.divide(rate, SCALE, RoundingMode.HALF_UP);
    }

    /** 主单位数量 → 副单位数量，用于打印时显示"折合 2 吨" */
    public static BigDecimal toInputQty(BigDecimal mainQty, BigDecimal rate) {
        if (mainQty == null) {
            return BigDecimal.ZERO;
        }
        if (rate == null || rate.signum() == 0 || rate.compareTo(BigDecimal.ONE) == 0) {
            return mainQty;
        }
        return mainQty.divide(rate, SCALE, RoundingMode.HALF_UP);
    }
}