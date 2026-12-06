/**
 * 表格排序 → 后端分页参数。
 *
 * Element Plus 的 `sortable` 默认只排当前页，翻页就露馅；要"按金额排序"就得把排序下推数据库。
 * 这里只做参数搬运，字段白名单在后端（`Sorts.apply`），前端传什么都进不了 SQL。
 *
 * 用法：
 *   const query = reactive({ page: 1, size: 20, sortBy: '', sortOrder: '' })
 *   const onSortChange = createSortChange(query, load)
 *   <el-table @sort-change="onSortChange">
 *   <el-table-column prop="totalAmount" sortable="custom" />
 */
export function createSortChange(query, load) {
  return ({ prop, order }) => {
    query.sortBy = order ? prop : ''
    query.sortOrder = order === 'ascending' ? 'asc' : order === 'descending' ? 'desc' : ''
    query.page = 1
    load()
  }
}