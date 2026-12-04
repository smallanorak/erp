import { createRouter, createWebHashHistory } from 'vue-router'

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
      { path: 'dashboard', name: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '经营看板' } },

      { path: 'md/materials', name: 'materials', component: () => import('../views/masterdata/Materials.vue'), meta: { title: '物料档案' } },
      { path: 'md/customers', name: 'customers', component: () => import('../views/masterdata/Customers.vue'), meta: { title: '客户档案' } },
      { path: 'md/suppliers', name: 'suppliers', component: () => import('../views/masterdata/Suppliers.vue'), meta: { title: '供应商档案' } },
      { path: 'md/warehouses', name: 'warehouses', component: () => import('../views/masterdata/Warehouses.vue'), meta: { title: '仓库档案' } },

      { path: 'pur/orders', name: 'purOrders', component: () => import('../views/purchase/PurchaseOrders.vue'), meta: { title: '采购订单' } },
      { path: 'pur/receipts', name: 'purReceipts', component: () => import('../views/purchase/PurchaseReceipts.vue'), meta: { title: '采购入库' } },

      { path: 'sal/orders', name: 'salOrders', component: () => import('../views/sales/SalesOrders.vue'), meta: { title: '销售订单' } },
      { path: 'sal/shipments', name: 'salShipments', component: () => import('../views/sales/SalesShipments.vue'), meta: { title: '销售出库' } },

      { path: 'inv/stocks', name: 'stocks', component: () => import('../views/inventory/Stocks.vue'), meta: { title: '库存余额' } },
      { path: 'inv/txns', name: 'txns', component: () => import('../views/inventory/Txns.vue'), meta: { title: '出入库流水' } },
      { path: 'inv/adjustments', name: 'adjustments', component: () => import('../views/inventory/Adjustments.vue'), meta: { title: '库存调整' } },

      { path: 'fin/arap', name: 'arap', component: () => import('../views/finance/ArAp.vue'), meta: { title: '应收应付' } },
      { path: 'fin/settlements', name: 'settlements', component: () => import('../views/finance/Settlements.vue'), meta: { title: '收付款单' } },

      { path: 'system/users', name: 'users', component: () => import('../views/system/Users.vue'), meta: { title: '用户管理' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  const token = localStorage.getItem('liteerp_token')
  if (!to.meta.public && !token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && token) {
    return { path: '/dashboard' }
  }
  document.title = to.meta.title ? `${to.meta.title} · LiteERP` : 'LiteERP'
  return true
})

export default router