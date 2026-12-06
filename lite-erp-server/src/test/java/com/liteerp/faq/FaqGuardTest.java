package com.liteerp.faq;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 护栏判定：只覆盖分支边界，词表内容本身不做断言，避免改词就挂测试。 */
class FaqGuardTest {

    private final FaqGuard guard = new FaqGuard(new FaqGuardProperties(
            true, null, null, null, null, null, null, 0, 0, 0));

    @Test
    void 敏感词直接拒答_中间插空格也拦得住() {
        assertThat(guard.checkQuestion("赌 博 网站怎么进").verdict()).isEqualTo(FaqGuard.Verdict.SENSITIVE);
        assertThat(guard.checkQuestion("能不能虚开发票").verdict()).isEqualTo(FaqGuard.Verdict.SENSITIVE);
    }

    @Test
    void 系统相关问题放行() {
        assertThat(guard.checkQuestion("如何创建采购订单？").allowed()).isTrue();
        assertThat(guard.checkQuestion("库存余量在哪里看").allowed()).isTrue();
        assertThat(guard.checkQuestion("发票怎么跟单据勾稽").allowed()).isTrue();
    }

    @Test
    void 口语化业务问题不被长度规则误杀() {
        assertThat(guard.checkQuestion("客户张三那笔钱还没结，怎么查").allowed()).isTrue();
    }

    @Test
    void 非业务问题拒答() {
        assertThat(guard.checkQuestion("今天天气怎么样").verdict()).isEqualTo(FaqGuard.Verdict.OFF_TOPIC);
        assertThat(guard.checkQuestion("帮我写一首诗").verdict()).isEqualTo(FaqGuard.Verdict.OFF_TOPIC);
        assertThat(guard.checkQuestion("股票明天会涨吗").verdict()).isEqualTo(FaqGuard.Verdict.OFF_TOPIC);
    }

    @Test
    void 短问候按非业务处理() {
        assertThat(guard.checkQuestion("你好").verdict()).isEqualTo(FaqGuard.Verdict.OFF_TOPIC);
    }

    @Test
    void 答案非中文时降级() {
        FaqGuard.GuardResult result = guard.checkAnswer("You can create a purchase order from the menu.");
        assertThat(result.verdict()).isEqualTo(FaqGuard.Verdict.NON_CHINESE);
    }

    @Test
    void 中英混排的答案不误判() {
        assertThat(guard.checkAnswer("在采购订单页面填写后提交，单号 DOC20261206001 会自动生成。").allowed())
                .isTrue();
    }

    @Test
    void 短答案不做语言判定() {
        assertThat(guard.checkAnswer("OK").allowed()).isTrue();
    }

    @Test
    void 答案里出现敏感词也替换() {
        assertThat(guard.checkAnswer("你可以去赌博网站试试").verdict()).isEqualTo(FaqGuard.Verdict.SENSITIVE);
    }

    @Test
    void 关闭护栏后全部放行() {
        FaqGuard off = new FaqGuard(new FaqGuardProperties(
                false, null, null, null, null, null, null, 0, 0, 0));
        assertThat(off.checkQuestion("今天天气怎么样").allowed()).isTrue();
        assertThat(off.checkAnswer("English only answer here, long enough.").allowed()).isTrue();
    }

    @Test
    void 空词表回落默认词表而不是全部命中() {
        FaqGuardProperties props = new FaqGuardProperties(
                true, List.of("  "), List.of(""), List.of(" "), null, null, null, 0, 0, 0);
        assertThat(props.blockedWords()).isNotEmpty();
        assertThat(props.domainWords()).contains("采购");
        assertThat(guard.checkQuestion("如何创建采购订单？").allowed()).isTrue();
    }
}