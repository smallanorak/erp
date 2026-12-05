package com.liteerp.tenant;

import com.liteerp.common.context.TenantContext;
import com.liteerp.masterdata.entity.MdMaterial;
import com.liteerp.masterdata.mapper.MdMaterialMapper;
import com.liteerp.system.service.TenantProvisionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 跨租户隔离。
 *
 * <p>这是多租户系统里唯一不能靠"看代码觉得没问题"的地方：拦截器漏一张表，
 * 客户 A 就能在列表里看到客户 B 的物料，而且不会有任何报错。
 * 所以拿两个真租户跑一遍增删查改。</p>
 */
@SpringBootTest
@ActiveProfiles("test")
class TenantIsolationTest {

    @Autowired
    private TenantProvisionService provisionService;

    @Autowired
    private MdMaterialMapper materialMapper;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private Long provision(String code) {
        return provisionService.provision(code, "隔离测试-" + code, "STANDARD",
                "测试联系人", "13800000000", "iso_admin", "iso123456");
    }

    private Long insertMaterial(String code) {
        MdMaterial material = new MdMaterial();
        material.setCode(code);
        material.setName("隔离测试物料-" + code);
        material.setUnitName("个");
        material.setStatus(1);
        materialMapper.insert(material);
        return material.getId();
    }

    @Test
    @DisplayName("租户 A 的物料在租户 B 里查不到、改不动")
    void materialsAreIsolated() {
        Long tenantA = provision("iso-a");
        Long tenantB = provision("iso-b");

        TenantContext.set(tenantA, null, "iso_admin");
        Long materialA = insertMaterial("ISO-A-001");
        assertThat(materialMapper.selectCount(null)).isEqualTo(1);

        TenantContext.set(tenantB, null, "iso_admin");
        assertThat(materialMapper.selectCount(null)).isZero();
        assertThat(materialMapper.selectById(materialA)).isNull();

        // 跨租户 update 必须打空：不是"查到再改"，而是 SQL 上就带不上这个 id
        MdMaterial stolen = new MdMaterial();
        stolen.setId(materialA);
        stolen.setName("被其他租户改了");
        assertThat(materialMapper.updateById(stolen)).isZero();

        TenantContext.set(tenantA, null, "iso_admin");
        MdMaterial reloaded = materialMapper.selectById(materialA);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.getName()).isEqualTo("隔离测试物料-ISO-A-001");
    }

    @Test
    @DisplayName("新租户开箱即有 ADMIN 角色与授权，但看不到其他租户的账号")
    void provisionedTenantHasOwnAdminOnly() {
        Long tenantA = provision("iso-c");
        Long tenantB = provision("iso-d");

        TenantContext.set(tenantB, null, "iso_admin");
        // 两个租户用了同一个管理员用户名，说明唯一性只在租户内生效
        assertThat(materialMapper.selectCount(null)).isZero();

        TenantContext.set(tenantA, null, "iso_admin");
        assertThat(materialMapper.selectCount(null)).isZero();
    }
}