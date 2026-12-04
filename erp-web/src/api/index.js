import request from './request'

// ---------- 认证 ----------
export const authApi = {
  login: (data) => request.post('/auth/login', data),
  me: () => request.get('/auth/me')
}

// ---------- 通用主数据 ----------
function masterData(resource) {
  return {
    page: (params) => request.get(`/md/${resource}`, { params }),
    list: () => request.get(`/md/${resource}/list`),
    detail: (id) => request.get(`/md/${resource}/${id}`),
    save: (data) => request.post(`/md/${resource}`, data),
    remove: (id) => request.delete(`/md/${resource}/${id}`)
  }
}

export const materialApi = masterData('materials')
export const customerApi = masterData('customers')
export const supplierApi = masterData('suppliers')
export const warehouseApi = masterData('warehouses')
export const unitApi = masterData('units')

// ---------- 采购 ----------
export const purchaseApi = {
  orders: (params) => request.get('/pur/orders', { params }),
  orderDetail: (id) => request.get(`/pur/orders/${id}`),
  saveOrder: (data) => request.post('/pur/orders', data),
  confirmOrder: (id) => request.post(`/pur/orders/${id}/confirm`),
  closeOrder: (id) => request.post(`/pur/orders/${id}/close`),
  cancelOrder: (id) => request.post(`/pur/orders/${id}/cancel`),
  deleteOrder: (id) => request.delete(`/pur/orders/${id}`),

  receipts: (params) => request.get('/pur/receipts', { params }),
  receiptDetail: (id) => request.get(`/pur/receipts/${id}`),
  saveReceipt: (data) => request.post('/pur/receipts', data),
  confirmReceipt: (id) => request.post(`/pur/receipts/${id}/confirm`),
  cancelReceipt: (id) => request.post(`/pur/receipts/${id}/cancel`),
  deleteReceipt: (id) => request.delete(`/pur/receipts/${id}`)
}

// ---------- 销售 ----------
export const salesApi = {
  orders: (params) => request.get('/sal/orders', { params }),
  orderDetail: (id) => request.get(`/sal/orders/${id}`),
  saveOrder: (data) => request.post('/sal/orders', data),
  confirmOrder: (id) => request.post(`/sal/orders/${id}/confirm`),
  closeOrder: (id) => request.post(`/sal/orders/${id}/close`),
  cancelOrder: (id) => request.post(`/sal/orders/${id}/cancel`),
  deleteOrder: (id) => request.delete(`/sal/orders/${id}`),

  shipments: (params) => request.get('/sal/shipments', { params }),
  shipmentDetail: (id) => request.get(`/sal/shipments/${id}`),
  saveShipment: (data) => request.post('/sal/shipments', data),
  confirmShipment: (id) => request.post(`/sal/shipments/${id}/confirm`),
  cancelShipment: (id) => request.post(`/sal/shipments/${id}/cancel`),
  deleteShipment: (id) => request.delete(`/sal/shipments/${id}`)
}

// ---------- 库存 ----------
export const inventoryApi = {
  stocks: (params) => request.get('/inv/stocks', { params }),
  warning: () => request.get('/inv/stocks/warning'),
  txns: (params) => request.get('/inv/txns', { params }),
  summary: () => request.get('/inv/summary')
}

// ---------- 往来账 ----------
export const financeApi = {
  arap: (params) => request.get('/fin/arap', { params }),
  summary: (type) => request.get('/fin/arap/summary', { params: { type } }),
  open: (partnerId, type) => request.get('/fin/arap/open', { params: { partnerId, type } }),
  settle: (data) => request.post('/fin/settlements', data),
  settlements: (params) => request.get('/fin/settlements', { params }),
  settlementItems: (id) => request.get(`/fin/settlements/${id}/items`)
}

// ---------- 系统 ----------
export const systemApi = {
  users: (params) => request.get('/system/users', { params }),
  saveUser: (data) => request.post('/system/users', data),
  deleteUser: (id) => request.delete(`/system/users/${id}`),
  resetPassword: (id, password) =>
    request.post(`/system/users/${id}/reset-password`, null, { params: { password } }),
  roles: () => request.get('/system/roles')
}