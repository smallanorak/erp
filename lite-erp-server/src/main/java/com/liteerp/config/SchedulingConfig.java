package com.liteerp.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 开启定时任务。目前只有经营日报一个任务，跑在单体进程里，
 * 不引入调度中间件——多实例部署时需自行保证只跑一份，见 docs/ARCHITECTURE.md。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}