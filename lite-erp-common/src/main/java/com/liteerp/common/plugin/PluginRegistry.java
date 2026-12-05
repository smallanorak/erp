package com.liteerp.common.plugin;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 插件注册表。
 *
 * <p>启动时把所有 {@link ErpPlugin} Bean 按 order 排好；发布事件时逐个回调，
 * 任何一个抛异常都只记日志，不影响主流程，也不影响后续插件。</p>
 */
@Slf4j
@Component
public class PluginRegistry {

    private final List<ErpPlugin> plugins;

    public PluginRegistry(List<ErpPlugin> plugins) {
        List<ErpPlugin> sorted = new ArrayList<>(plugins);
        sorted.sort(Comparator.comparingInt(ErpPlugin::order));
        this.plugins = List.copyOf(sorted);
        if (!this.plugins.isEmpty()) {
            for (ErpPlugin plugin : this.plugins) {
                log.info("已加载插件：{}（order={}，enabled={}）",
                        plugin.name(), plugin.order(), plugin.enabled());
            }
        }
    }

    public List<ErpPlugin> plugins() {
        return plugins;
    }

    public void publishConfirmed(DocumentEvent event) {
        for (ErpPlugin plugin : plugins) {
            if (!plugin.enabled()) {
                continue;
            }
            try {
                plugin.onDocumentConfirmed(event);
            } catch (RuntimeException e) {
                log.error("插件 {} 处理确认事件失败 docNo={}：{}", plugin.name(), event.docNo(), e.getMessage(), e);
            }
        }
    }

    public void publishReversed(DocumentEvent event) {
        for (ErpPlugin plugin : plugins) {
            if (!plugin.enabled()) {
                continue;
            }
            try {
                plugin.onDocumentReversed(event);
            } catch (RuntimeException e) {
                log.error("插件 {} 处理红冲事件失败 docNo={}：{}", plugin.name(), event.docNo(), e.getMessage(), e);
            }
        }
    }

    public void publishPolicyBreached(PolicyEvent event) {
        for (ErpPlugin plugin : plugins) {
            if (!plugin.enabled()) {
                continue;
            }
            try {
                plugin.onPolicyBreached(event);
            } catch (RuntimeException e) {
                log.error("插件 {} 处理越线放行事件失败 docNo={}：{}", plugin.name(), event.docNo(), e.getMessage(), e);
            }
        }
    }
}
