/**
 * 展示层时间格式化。
 *
 * 后端返回的是 LocalDateTime 序列化结果（`2026-12-06T10:00:00` 或 `2026-12-06 10:00:00`），
 * 直接渲染会带一个 `T`，各页面各写各的迟早不一致。金额已经有 money()，时间也收在这里。
 */

function toDate(value) {
  if (value instanceof Date) return value
  if (value === null || value === undefined || value === '') return null
  // Safari 不接受 yyyy-MM-dd HH:mm 这种空格分隔，统一换成 T
  const d = new Date(String(value).replace(' ', 'T'))
  return Number.isNaN(d.getTime()) ? null : d
}

function pad(n) {
  return String(n).padStart(2, '0')
}

/** 2026-12-06 10:00 */
export function formatTime(value) {
  const d = toDate(value)
  if (!d) return value ? String(value) : '—'
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} `
    + `${pad(d.getHours())}:${pad(d.getMinutes())}`
}

/** 2026-12-06 */
export function formatDate(value) {
  const d = toDate(value)
  if (!d) return value ? String(value) : '—'
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 相对时间：刚刚 / 12 分钟前 / 3 小时前 / 2 天前，超过 7 天回落到日期 */
export function fromNow(value) {
  const d = toDate(value)
  if (!d) return '—'
  const diff = Date.now() - d.getTime()
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)} 小时前`
  if (diff < 7 * 86_400_000) return `${Math.floor(diff / 86_400_000)} 天前`
  return formatDate(value)
}