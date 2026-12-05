package com.liteerp.common.plugin;

/**
 * 插件扩展点。
 *
 * <p>LiteERP 刻意不做"万能配置中心"，把行业差异留给实现方：对接快递面单、
 * 推送企业微信、写金蝶凭证、给特定客户加价签打印，都实现这个接口然后声明为
 * Spring Bean 即可，不需要改主流程一行代码。</p>
 *
 * <p>约束：回调必须自己吞掉异常并快速返回。主流程已经提交过账，
 * 插件失败不能把已经发生的业务回滚——所以 {@link PluginRegistry} 也会兜底 catch。</p>
 */
public interface ErpPlugin {

    /** 插件名，出现在启动日志与 /api/system/plugins 里 */
    String name();

    /** 执行顺序，小的先执行，默认 100 */
    default int order() {
        return 100;
    }

    /** 是否启用，默认启用 */
    default boolean enabled() {
        return true;
    }

    /** 单据确认（过账）之后触发 */
    default void onDocumentConfirmed(DocumentEvent event) {
    }

    /** 单据红冲之后触发 */
    default void onDocumentReversed(DocumentEvent event) {
    }

    /**
     * 业务规则越线且被放行之后触发（信用超额、低于限价）。
     *
     * <p>拦截本身不需要通知；被放行才需要——那是有人做了决定。</p>
     */
    default void onPolicyBreached(PolicyEvent event) {
    }
}
