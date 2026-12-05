import request from './request'

// ---------- 认证 ----------
export const authApi = {
  login: (data) => request.post('/auth/login', data),
  me: () => request.get('/auth/me')
}

// ---------- 角色与权限 ----------
export const roleApi = {
  list: () => request.get('/system/roles'),
  permissions: () => request.get('/system/roles/permissions'),
  rolePermissions: (id) => request.get(`/system/roles/${id}/permissions`),
  savePermissions: (id, permissionIds) => request.put(`/system/roles/${id}/permissions`, permissionIds)
}

// ---------- 通用主数据 ----------
function masterData(resource) {
  return {
    page: (params) => request.get(`/md/${resource}`, { params }),
    list: () => request.get(`/md/${resource}/list`),
    detail: (id) => request.get(`/md/${resource}/${id}`),
    save: (data) => request.post(`/md/${resource}`, data),
    remove: (id) => request.delete(`/md/${resource}/${id}`),
    importExcel: (file) => uploadFile(`/md/${resource}/import`, file),
    downloadTemplate: () => request.get(`/md/${resource}/import-template`, { responseType: 'blob' })
  }
}

// 统一的 multipart 上传封装
function uploadFile(url, file) {
  const form = new FormData()
  form.append('file', file)
  return request.post(url, form, { headers: { 'Content-Type': 'multipart/form-data' } })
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
  reverseReceipt: (id, reason) =>
    request.post(`/pur/receipts/${id}/reverse`, null, { params: { reason } }),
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
  reverseShipment: (id, reason) =>
    request.post(`/sal/shipments/${id}/reverse`, null, { params: { reason } }),
  cancelShipment: (id) => request.post(`/sal/shipments/${id}/cancel`),
  deleteShipment: (id) => request.delete(`/sal/shipments/${id}`)
}

// ---------- 库存 ----------
export const inventoryApi = {
  stocks: (params) => request.get('/inv/stocks', { params }),
  batches: (params) => request.get('/inv/batches', { params }),
  warning: () => request.get('/inv/stocks/warning'),
  txns: (params) => request.get('/inv/txns', { params }),
  summary: () => request.get('/inv/summary'),
  importInitStock: (file) => uploadFile('/inv/stocks/import', file),
  downloadInitTemplate: () => request.get('/inv/stocks/import-template', { responseType: 'blob' })
}

// ---------- 往来账 ----------
export const financeApi = {
  arap: (params) => request.get('/fin/arap', { params }),
  summary: (type) => request.get('/fin/arap/summary', { params: { type } }),
  aging: (type) => request.get('/fin/arap/aging', { params: { type } }),
  open: (partnerId, type) => request.get('/fin/arap/open', { params: { partnerId, type } }),
  settle: (data) => request.post('/fin/settlements', data),
  settlements: (params) => request.get('/fin/settlements', { params }),
  settlementItems: (id) => request.get(`/fin/settlements/${id}/items`),
  reverseSettlement: (id, reason) =>
    request.post(`/fin/settlements/${id}/reverse`, null, { params: { reason } }),
  openingImport: (type, file) => uploadFile(`/fin/arap/opening-import?type=${type}`, file),
  openingTemplate: (type) =>
    request.get('/fin/arap/opening-template', { params: { type }, responseType: 'blob' })
}

// ---------- 库存调整 ----------
export const adjustmentApi = {
  page: (params) => request.get('/inv/adjustments', { params }),
  detail: (id) => request.get(`/inv/adjustments/${id}`),
  create: (data) => request.post('/inv/adjustments', data),
  confirm: (id) => request.post(`/inv/adjustments/${id}/confirm`),
  cancel: (id) => request.post(`/inv/adjustments/${id}/cancel`),
  reverse: (id, reason) =>
    request.post(`/inv/adjustments/${id}/reverse`, null, { params: { reason } })
}

// ---------- 系统 ----------
export const systemApi = {
  users: (params) => request.get('/system/users', { params }),
  saveUser: (data) => request.post('/system/users', data),
  deleteUser: (id) => request.delete(`/system/users/${id}`),
  resetPassword: (id, password) =>
    request.post(`/system/users/${id}/reset-password`, null, { params: { password } }),
  roles: () => request.get('/system/roles'),
  allPermissions: () => request.get('/system/roles/permissions'),
  rolePermissions: (id) => request.get(`/system/roles/${id}/permissions`),
  saveRolePermissions: (id, permissionIds) =>
    request.put(`/system/roles/${id}/permissions`, permissionIds)
}