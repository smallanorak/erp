import { createRouter, createWebHashHistory } from 'vue-router'
import { ElMessage } from 'element-plus'

/**
 * meta.perm 是访问该页面所需的权限码。守卫只做"能不能进"，
 * 页面内的按钮再由 can('xxx') 控制"能不能点"——
 * 两层的含义不同：能进采购入库页不等于能红冲。
 */
const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/Login.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('../layout/AppLayout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', name: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '经营看板', perm: 'menu:dashboard' } },

      // 审批中心：申请人看自己发起的，审批人看待办/已办，三种视图同一页三个页签
      { path: 'wf/approvals', name: 'approvals', component: () => import('../views/workflow/Approvals.vue'), meta: { title: '审批中心', perm: 'menu:workflow' } },
      { path: 'wf/definitions', name: 'wfDefinitions', component: () => import('../views/workflow/Definitions.vue'), meta: { title: '审批流程', perm: 'wf:config' } },

      // 组织架构：部门树 + 员工档案，主管只能维护本部门（后端按数据范围收敛）
      { path: 'system/org', name: 'org', component: () => import('../views/system/Org.vue'), meta: { title: '组织架构', perm: 'menu:staff' } },

      { path: 'md/materials', name: 'materials', component: () => import('../views/masterdata/Materials.vue'), meta: { title: '物料档案', perm: 'menu:masterdata' } },
      { path: 'md/customers', name: 'customers', component: () => import('../views/masterdata/Customers.vue'), meta: { title: '客户档案', perm: 'menu:masterdata' } },
      { path: 'md/suppliers', name: 'suppliers', component: () => import('../views/masterdata/Suppliers.vue'), meta: { title: '供应商档案', perm: 'menu:masterdata' } },
      { path: 'md/warehouses', name: 'warehouses', component: () => import('../views/masterdata/Warehouses.vue'), meta: { title: '仓库档案', perm: 'menu:masterdata' } },

      { path: 'pur/orders', name: 'purOrders', component: () => import('../views/purchase/PurchaseOrders.vue'), meta: { title: '采购订单', perm: 'menu:purchase' } },
      { path: 'pur/receipts', name: 'purReceipts', component: () => import('../views/purchase/PurchaseReceipts.vue'), meta: { title: '采购入库', perm: 'menu:purchase' } },
      { path: 'pur/returns', name: 'purReturns', component: () => import('../views/purchase/PurchaseReturns.vue'), meta: { title: '采购退货', perm: 'menu:purchase' } },

      { path: 'sal/orders', name: 'salOrders', component: () => import('../views/sales/SalesOrders.vue'), meta: { title: '销售订单', perm: 'menu:sales' } },
      { path: 'sal/shipments', name: 'salShipments', component: () => import('../views/sales/SalesShipments.vue'), meta: { title: '销售出库', perm: 'menu:sales' } },
      { path: 'sal/returns', name: 'salReturns', component: () => import('../views/sales/SalesReturns.vue'), meta: { title: '销售退货', perm: 'menu:sales' } },

      { path: 'inv/stocks', name: 'stocks', component: () => import('../views/inventory/Stocks.vue'), meta: { title: '库存余额', perm: 'menu:inventory' } },
      { path: 'inv/batches', name: 'batches', component: () => import('../views/inventory/Batches.vue'), meta: { title: '批次余量', perm: 'menu:inventory' } },
      { path: 'inv/txns', name: 'txns', component: () => import('../views/inventory/Txns.vue'), meta: { title: '出入库流水', perm: 'menu:inventory' } },
      { path: 'inv/adjustments', name: 'adjustments', component: () => import('../views/inventory/Adjustments.vue'), meta: { title: '库存调整', perm: 'menu:inventory' } },
      { path: 'inv/transfers', name: 'transfers', component: () => import('../views/inventory/Transfers.vue'), meta: { title: '仓库调拨', perm: 'menu:inventory' } },

      { path: 'fin/arap', name: 'arap', component: () => import('../views/finance/ArAp.vue'), meta: { title: '应收应付', perm: 'menu:finance' } },
      { path: 'fin/settlements', name: 'settlements', component: () => import('../views/finance/Settlements.vue'), meta: { title: '收付款单', perm: 'menu:finance' } },
      { path: 'fin/invoices', name: 'invoices', component: () => import('../views/finance/Invoices.vue'), meta: { title: '发票台账', perm: 'menu:finance' } },
      { path: 'fin/reports', name: 'reports', component: () => import('../views/finance/Reports.vue'), meta: { title: '经营报表', perm: 'rpt:view' } },

      { path: 'system/users', name: 'users', component: () => import('../views/system/Users.vue'), meta: { title: '用户管理', perm: 'sys:user' } },
      { path: 'system/roles', name: 'roles', component: () => import('../views/system/Roles.vue'), meta: { title: '角色权限', perm: 'sys:role' } },
      { path: 'system/audit', name: 'audit', component: () => import('../views/system/Audit.vue'), meta: { title: '审计日志', perm: 'sys:audit' } },
      { path: 'system/settings', name: 'settings', component: () => import('../views/system/Settings.vue'), meta: { title: '系统设置', perm: 'menu:system' } },
      { path: 'system/tenants', name: 'tenants', component: () => import('../views/system/Tenants.vue'), meta: { title: '租户管理', perm: 'sys:tenant' } }
    ]
  },
  {
    // 打印页单独成路由、不进 AppLayout：打印时不带侧边栏比事后用 CSS 藏要干净
    path: '/print/:type/:id',
    name: 'printDoc',
    component: () => import('../views/print/PrintDoc.vue'),
    meta: { title: '单据打印' }
  },
  {
    // 对账单单独一页：字段结构与出入库单不同（期初/本期发生/本期收付/期末），
    // 硬塞进 PrintDoc 会把打印模板做成 if/else 迷宫
    path: '/print/statement/:partnerId',
    name: 'printStatement',
    component: () => import('../views/print/PrintStatement.vue'),
    meta: { title: '对账单打印' }
  },
  {
    // 移动端查询：仓管/业务在手机或扫码枪上查库存、看临期，不带后台侧边栏
    path: '/m',
    name: 'mobileStock',
    component: () => import('../views/mobile/MobileStock.vue'),
    meta: { title: '移动查询' }
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

/** 页面级的权限拦截。权限码存在 localStorage 的登录信息里，无需请求。 */
function currentPermissions() {
  try {
    const user = JSON.parse(localStorage.getItem('liteerp_user') || 'null')
    if (!user) return { admin: false, perms: [] }
    return { admin: user.admin === true, perms: user.permissions || [] }
  } catch (e) {
    return { admin: false, perms: [] }
  }
}

router.beforeEach((to) => {
  const token = localStorage.getItem('liteerp_token')
  if (!to.meta.public && !token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && token) {
    return { path: '/dashboard' }
  }
  if (to.meta.perm) {
    const { admin, perms } = currentPermissions()
    if (!admin && !perms.includes(to.meta.perm)) {
      // 不要静默跳首页让人以为点了没反应，把原因带回去
      return { path: '/dashboard', query: { denied: to.meta.title || to.path } }
    }
  }
  document.title = to.meta.title ? `${to.meta.title} · LiteERP` : 'LiteERP'
  return true
})

export default router

/**
 * 发版后旧标签页仍在用旧的文件名：动态 import 找不到文件时，
 * 表现是"点了菜单没反应"，控制台只有一条看不懂的 SyntaxError。
 * 这里兜一层——识别到是资源加载失败就自动重载一次（15 秒内不重复，避免死循环）。
 */
const CHUNK_FAIL = /dynamically imported module|Importing a module script failed|Invalid or unexpected token|Failed to fetch/i
const RELOAD_KEY = 'liteerp_chunk_reload_at'

router.onError((err, to) => {
  const msg = String((err && err.message) || err)
  if (CHUNK_FAIL.test(msg)) {
    const last = Number(sessionStorage.getItem(RELOAD_KEY) || 0)
    if (Date.now() - last > 15000) {
      sessionStorage.setItem(RELOAD_KEY, String(Date.now()))
      // 失败时 hash 已经切到目标路由，重载后直接落在目标页
      window.location.reload()
      return
    }
    ElMessage.error('页面资源加载失败，可能是系统刚更新过，请按 Ctrl+F5 强制刷新')
    return
  }
  ElMessage.error('页面打开失败：' + msg)
})