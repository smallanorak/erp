package com.liteerp.faq;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能客服业务侧护栏配置（{@code liteerp.faq.guard.*}）。
 *
 * <p>词表为空或只填空格时回落内置默认词表；生产想加词，直接改 yml 或注入环境变量即可，
 * 不需要改代码。词表用"包含匹配"，不做正则，避免运维写出灾难性回溯。</p>
 *
 * @param enabled                     是否启用护栏；关闭后问答直接透传 FAQ Platform
 * @param blockedWords                敏感词：命中即拒答，并记 WARN
 * @param offTopicWords               非业务话题词：无业务词命中时拒答
 * @param domainWords                 业务词：命中即视为系统相关问题，放行
 * @param replySensitive              敏感词命中的友好回复
 * @param replyOffTopic               非业务问题的友好回复
 * @param replyNonChinese             答案非中文时的兜底回复
 * @param minChineseRatio             答案汉字占比下限，低于该值判定为非中文
 * @param minAnswerLengthForLanguage  短于此长度的答案不做语言判定（"是"/"否"这类）
 * @param shortQuestionLength        无任何业务词、且长度不超过该值的问题判定为非业务
 */
@ConfigurationProperties(prefix = "liteerp.faq.guard")
public record FaqGuardProperties(
        boolean enabled,
        List<String> blockedWords,
        List<String> offTopicWords,
        List<String> domainWords,
        String replySensitive,
        String replyOffTopic,
        String replyNonChinese,
        double minChineseRatio,
        int minAnswerLengthForLanguage,
        int shortQuestionLength) {

    /** 内置敏感词：全部指向明显违规内容，不含业务术语，避免误伤"发票""退货"这类正常问题。 */
    static final List<String> DEFAULT_BLOCKED = List.of(
            "赌博", "赌球", "博彩", "色情", "裸聊", "成人视频", "毒品", "冰毒", "大麻",
            "枪支", "买枪", "炸药", "炸弹", "恐怖袭击", "自杀", "轻生", "洗钱", "走私",
            "偷税", "漏税", "逃税", "虚开发票", "虚开增值税", "代开发票", "买卖发票",
            "黑客攻击", "木马病毒", "勒索软件", "翻墙", "邪教", "传销", "辱骂");

    /** 内置非业务话题词：覆盖最常见的越界提问，词表可覆盖。 */
    static final List<String> DEFAULT_OFF_TOPIC = List.of(
            "天气", "气温", "下雨", "股票", "基金", "期货", "比特币", "汇率", "新闻", "八卦",
            "明星", "综艺", "电影", "电视剧", "小说", "写诗", "作诗", "写一首", "作文", "请假条",
            "简历", "情书", "合同范本", "翻译", "英语", "日语", "写代码", "编程", "java", "python",
            "sql注入", "数学题", "解方程", "微积分", "历史", "地理", "医学", "诊断", "吃什么药",
            "法律咨询", "离婚", "情感", "恋爱", "女朋友", "男朋友", "游戏", "笑话", "菜谱",
            "做饭", "旅游", "健身", "减肥", "星座", "算命", "唱歌", "讲故事");

    /** 内置业务词：进销存、往来账、系统设置、单据操作的口语说法。 */
    static final List<String> DEFAULT_DOMAIN = List.of(
            "采购", "进货", "供应商", "销售", "出货", "发货", "客户", "订单", "库存", "仓库",
            "调拨", "盘点", "批次", "效期", "保质期", "发票", "开票", "税率", "价税", "应收",
            "应付", "往来", "核销", "对账", "结算", "收款", "付款", "报表", "看板", "毛利",
            "周转", "库龄", "打印", "单据", "入库", "出库", "退货", "红冲", "物料", "档案",
            "计量", "单位", "角色", "权限", "用户", "租户", "账套", "导入", "导出", "模板",
            "登录", "密码", "改密", "审计", "日志", "移动端", "扫码", "操作", "字段", "流程",
            "步骤", "配置", "系统", "功能", "页面", "菜单", "按钮", "备份", "恢复", "数据",
            "金额", "数量", "单价", "成本", "余额", "账", "单号", "明细", "查询", "筛选",
            "排序", "分页", "新增", "删除", "修改", "编辑", "保存", "提交", "审核", "确认",
            "作废", "关闭", "设置", "帮助", "手册", "报错", "异常", "失败", "拒绝", "无响应",
            "无法", "不能", "卡住", "很慢", "为什么");

    private static final String DEFAULT_REPLY_SENSITIVE =
            "抱歉，这个问题超出了我能回答的范围。我可以帮你处理 LiteERP 的采购、销售、库存、往来账和系统操作问题，换个方向问问？";
    private static final String DEFAULT_REPLY_OFF_TOPIC =
            "我只负责 LiteERP 系统的操作和业务问题，比如单据怎么开、库存怎么查、报表怎么看。其他话题帮不上忙，请换个系统相关的问题。";
    private static final String DEFAULT_REPLY_NON_CHINESE =
            "抱歉，这个问题我暂时无法用中文给出准确答复。请用中文描述你在 LiteERP 里的具体操作，我再帮你看看。";

    public FaqGuardProperties {
        blockedWords = normalizeList(blockedWords, DEFAULT_BLOCKED);
        offTopicWords = normalizeList(offTopicWords, DEFAULT_OFF_TOPIC);
        domainWords = normalizeList(domainWords, DEFAULT_DOMAIN);
        replySensitive = blankToDefault(replySensitive, DEFAULT_REPLY_SENSITIVE);
        replyOffTopic = blankToDefault(replyOffTopic, DEFAULT_REPLY_OFF_TOPIC);
        replyNonChinese = blankToDefault(replyNonChinese, DEFAULT_REPLY_NON_CHINESE);
        // 默认按汉字占比 30% 判中文：中英混排（字段名、单号）不会误判，纯英文回答一定命中
        minChineseRatio = minChineseRatio <= 0 ? 0.3 : Math.min(1.0, minChineseRatio);
        minAnswerLengthForLanguage = minAnswerLengthForLanguage <= 0 ? 12 : minAnswerLengthForLanguage;
        shortQuestionLength = shortQuestionLength <= 0 ? 6 : shortQuestionLength;
    }

    private static List<String> normalizeList(List<String> source, List<String> fallback) {
        if (source == null || source.isEmpty()) {
            return fallback;
        }
        List<String> cleaned = new ArrayList<>(source.size());
        for (String word : source) {
            if (word == null) {
                continue;
            }
            String trimmed = word.trim();
            // 环境变量未配置时会是空串，这里直接丢掉，否则空串包含匹配会命中所有问题
            if (!trimmed.isEmpty()) {
                cleaned.add(trimmed);
            }
        }
        return cleaned.isEmpty() ? fallback : List.copyOf(cleaned);
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}