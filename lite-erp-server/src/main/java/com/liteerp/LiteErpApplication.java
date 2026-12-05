package com.liteerp;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/**
 * LiteERP 启动类。
 *
 * <p>一个进程装配全部业务域，模块之间靠 Maven 依赖约束方向，
 * 不做微服务拆分 —— 中小企业不需要为 5 个用户维护 8 个服务。</p>
 */
@SpringBootApplication(scanBasePackages = "com.liteerp",
        exclude = UserDetailsServiceAutoConfiguration.class)
@MapperScan("com.liteerp.**.mapper")
public class LiteErpApplication {

    public static void main(String[] args) {
        SpringApplication.run(LiteErpApplication.class, args);
    }
}