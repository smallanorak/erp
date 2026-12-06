package com.liteerp.system;

import com.liteerp.system.service.TenantProvisionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租户开通的"开箱可用"契约。
 *
 * <p>开通完只管建角色和账号是不够的：没有部门树，「部门主管」节点解析不到人；
 * 没有流程定义，提交单据直接落空。这两样以前靠本地手工调接口补，
 * 结果线上只有一个一级销售流程，财务复核永远不会出现。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TenantProvisionTest {

    @Autowired
    private TenantProvisionService provisionService;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("开通租户：标准部门树 + 采购/销售两条默认流程，销售流程带财务复核")
    void provisionCreatesDeptTreeAndDefaultFlows() {
        String code = "T-WF-" + System.nanoTime();
        Long tenantId = provisionService.provision(code, "开通测试租户", "STANDARD", "张三", "13900000000",
                "admin_" + code.toLowerCase(), "Test@123456");

        List<Map<String, Object>> depts = jdbc.queryForList(
                "select code, parent_id from sys_dept where tenant_id = ? and deleted = 0", tenantId);
        assertThat(depts).extracting(d -> d.get("code"))
                .containsExactlyInAnyOrder("HQ", "SAL", "PUR", "WH", "FIN");

        Long hqId = jdbc.queryForObject(
                "select id from sys_dept where tenant_id = ? and code = 'HQ' and deleted = 0", Long.class, tenantId);
        assertThat(depts).filteredOn(d -> "SAL".equals(d.get("code")))
                .allSatisfy(d -> assertThat(((Number) d.get("parent_id")).longValue()).isEqualTo(hqId));

        List<Map<String, Object>> defs = jdbc.queryForList(
                "select id, biz_type from wf_definition where tenant_id = ? and deleted = 0", tenantId);
        assertThat(defs).extracting(d -> d.get("biz_type"))
                .containsExactlyInAnyOrder("PUR_ORDER", "SAL_ORDER");

        Long salDefId = defs.stream()
                .filter(d -> "SAL_ORDER".equals(d.get("biz_type")))
                .map(d -> ((Number) d.get("id")).longValue())
                .findFirst().orElseThrow();

        List<Map<String, Object>> nodes = jdbc.queryForList(
                "select seq_no, name, operator_type, operator_value from wf_node "
                        + "where tenant_id = ? and def_id = ? and deleted = 0 order by seq_no",
                tenantId, salDefId);
        assertThat(nodes).hasSize(2);
        assertThat(nodes.get(0).get("operator_type")).isEqualTo("DEPT_MANAGER");
        assertThat(nodes.get(1).get("name")).isEqualTo("财务复核");
        assertThat(nodes.get(1).get("operator_type")).isEqualTo("ROLE");
        assertThat(nodes.get(1).get("operator_value")).isEqualTo("FINANCE");
    }

    @Test
    @DisplayName("重复开通不重复建部门与流程")
    void provisionIsIdempotent() {
        String code = "T-WF2-" + System.nanoTime();
        Long tenantId = provisionService.provision(code, "开通幂等租户", "STANDARD", null, null,
                "admin_" + code.toLowerCase(), null);

        provisionService.ensureBase(tenantId);

        Long deptCount = jdbc.queryForObject(
                "select count(1) from sys_dept where tenant_id = ? and deleted = 0", Long.class, tenantId);
        Long defCount = jdbc.queryForObject(
                "select count(1) from wf_definition where tenant_id = ? and deleted = 0", Long.class, tenantId);
        Long nodeCount = jdbc.queryForObject(
                "select count(1) from wf_node where tenant_id = ? and deleted = 0", Long.class, tenantId);
        assertThat(deptCount).isEqualTo(5L);
        assertThat(defCount).isEqualTo(2L);
        assertThat(nodeCount).isEqualTo(3L);
    }
}