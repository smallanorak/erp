package com.liteerp.sample;

import com.liteerp.common.context.TenantContext;
import com.liteerp.purchase.mapper.PurOrderMapper;
import com.liteerp.sales.mapper.SalOrderMapper;
import com.liteerp.system.service.TenantProvisionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 样例导入的幂等与并发。
 *
 * <p>两个线程同时点「导入样例」只能成功一套：lockTenant 用 SELECT ... FOR UPDATE
 * 锁账套行把同租户导入串行化，后到的线程等第一个提交后读到已有单据就跳过。
 * 并发用例不能加 @Transactional，否则锁永远等不到提交；每个用例 provision 独立租户，
 * 天然隔离、互不清理。</p>
 *
 * <p>本类跑在 test 内存库（H2）上，只钉住 H2 下的并发行为；生产 MySQL 在
 * REPEATABLE READ 下「快照须在拿到锁之后才建立」这一点靠 lockTenant 先取锁、
 * 再读单据的代码顺序保证，未被本测试覆盖。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class SampleImportTest {

    @Autowired
    private SampleDataService sampleDataService;
    @Autowired
    private TenantProvisionService provisionService;
    @Autowired
    private PurOrderMapper purOrderMapper;
    @Autowired
    private SalOrderMapper salOrderMapper;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Long provision() {
        // 管理员用户名不能用 "admin"：登录接口在未指定账套编码时要求用户名全局唯一，
        // 撞上租户 1 的内置 admin 会让其他登录类测试失败，所以用独立用户名。
        return provisionService.provision(
                "sc" + System.nanoTime(), "样例并发测试", "STANDARD",
                "测试", "13800000000", "scadmin", "sc123456");
    }

    @Test
    @DisplayName("空账套导入返回账套现状：3 客户 / 5 物料 / 采购与销售各 1 单")
    void importReturnsCurrentCounts() {
        Long tenant = provision();
        TenantContext.set(tenant, null, "admin");

        SampleDataService.SampleResult result = sampleDataService.importSample();

        assertThat(result.skippedExisting()).isFalse();
        assertThat(result.customers()).isEqualTo(3L);
        assertThat(result.materials()).isEqualTo(5L);
        assertThat(result.purchaseDocs()).isEqualTo(1L);
        assertThat(result.salesDocs()).isEqualTo(1L);
    }

    @Test
    @DisplayName("连续导入两次：第二次跳过建单，单据仍各 1 张")
    void importIsIdempotentOnSecondCall() {
        Long tenant = provision();
        TenantContext.set(tenant, null, "admin");

        SampleDataService.SampleResult first = sampleDataService.importSample();
        SampleDataService.SampleResult second = sampleDataService.importSample();

        assertThat(first.skippedExisting()).isFalse();
        assertThat(second.skippedExisting()).isTrue();
        assertThat(purOrderMapper.selectCount(null)).isEqualTo(1L);
        assertThat(salOrderMapper.selectCount(null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("并发导入：两个线程只会建出一套，另一个跳过")
    void concurrentImportOnlyBuildsOneSet() throws Exception {
        Long tenant = provision();

        AtomicInteger built = new AtomicInteger();
        AtomicInteger skipped = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<>();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        for (int i = 0; i < 2; i++) {
            pool.submit(() -> {
                try {
                    TenantContext.set(tenant, null, "admin");
                    start.await();
                    SampleDataService.SampleResult result = sampleDataService.importSample();
                    if (result.skippedExisting()) {
                        skipped.incrementAndGet();
                    } else {
                        built.incrementAndGet();
                    }
                } catch (Throwable e) {
                    error.compareAndSet(null, e);
                } finally {
                    TenantContext.clear();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();

        TenantContext.set(tenant, null, "admin");
        assertThat(error.get()).as("并发导入抛异常").isNull();
        assertThat(built.get()).isEqualTo(1);
        assertThat(skipped.get()).isEqualTo(1);
        assertThat(purOrderMapper.selectCount(null)).isEqualTo(1L);
        assertThat(salOrderMapper.selectCount(null)).isEqualTo(1L);
    }
}
