package com.liteerp.common;

import com.liteerp.common.util.Units;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 单位折算的边界。
 *
 * <p>这些用例存在的意义是：折算逻辑一旦被改坏，库存会静默地错 1000 倍，
 * 而不是报错。所以宁可把规则写成断言。</p>
 */
class UnitsTest {

    @Test
    @DisplayName("按主单位录入：rate=1，数量单价原样")
    void mainUnit() {
        BigDecimal rate = Units.rate("公斤", "公斤", "吨", new BigDecimal("1000"));
        assertThat(rate).isEqualByComparingTo("1");
        assertThat(Units.toMainQty(new BigDecimal("2"), rate)).isEqualByComparingTo("2");
        assertThat(Units.toMainPrice(new BigDecimal("3"), rate)).isEqualByComparingTo("3");
    }

    @Test
    @DisplayName("按副单位录入：数量放大、单价缩小，金额不变")
    void auxUnit() {
        BigDecimal rate = Units.rate("吨", "公斤", "吨", new BigDecimal("1000"));
        assertThat(rate).isEqualByComparingTo("1000");
        BigDecimal mainQty = Units.toMainQty(new BigDecimal("2"), rate);
        BigDecimal mainPrice = Units.toMainPrice(new BigDecimal("3000"), rate);
        assertThat(mainQty).isEqualByComparingTo("2000");
        assertThat(mainPrice).isEqualByComparingTo("3");
        // 金额守恒：2 吨 × 3000 = 2000 公斤 × 3
        assertThat(mainQty.multiply(mainPrice)).isEqualByComparingTo("6000");
    }

    @Test
    @DisplayName("物料没配副单位时，传了单位名也按主单位处理，不拦单据")
    void unknownUnitFallsBackToMain() {
        BigDecimal rate = Units.rate("吨", "公斤", null, null);
        assertThat(rate).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("换算率为 0 或负数时按主单位处理，避免把数量算成 0")
    void invalidRateFallsBack() {
        assertThat(Units.rate("吨", "公斤", "吨", BigDecimal.ZERO)).isEqualByComparingTo("1");
        assertThat(Units.rate("吨", "公斤", "吨", new BigDecimal("-100"))).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("小数换算：0.5 吨 = 500 公斤，主单位数量→副单位可逆")
    void decimalQty() {
        BigDecimal rate = new BigDecimal("1000");
        BigDecimal mainQty = Units.toMainQty(new BigDecimal("0.5"), rate);
        assertThat(mainQty).isEqualByComparingTo("500");
        assertThat(Units.toInputQty(mainQty, rate)).isEqualByComparingTo("0.5");
    }

    @Test
    @DisplayName("非整数换算率：1 箱 = 12 个，2.5 箱 = 30 个")
    void packSize() {
        BigDecimal rate = new BigDecimal("12");
        assertThat(Units.toMainQty(new BigDecimal("2.5"), rate)).isEqualByComparingTo("30");
        assertThat(Units.toMainPrice(new BigDecimal("120"), rate)).isEqualByComparingTo("10");
    }
}