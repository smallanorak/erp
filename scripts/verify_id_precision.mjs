/**
 * 主键精度端到端验证（用 Node 跑，因为它和浏览器一样用 IEEE754 double 解析 JSON）。
 *
 * 用法：先起后端，再 `node scripts/verify_id_precision.mjs`
 * 环境变量：BASE_URL（默认 http://127.0.0.1:8088）、ADMIN_USER、ADMIN_PASSWORD
 *
 * 断言三件事：
 * 1) 雪花 id 在 JSON 里是字符串，JS 原样拿到；
 * 2) 用这个 id 能查回自己（不是 null）；
 * 3) 用这个 id 能改、能删，且不会多出一条（若精度丢了，改会变成"编码已存在"或插入新行）。
 */

const BASE = process.env.BASE_URL || 'http://127.0.0.1:8088'
const USER = process.env.ADMIN_USER || 'admin'
const PASS = process.env.ADMIN_PASSWORD || 'admin123'
const CODE = 'ID-JS-001'

let token = ''

async function api(method, path, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: 'Bearer ' + token } : {})
    },
    body: body ? JSON.stringify(body) : undefined
  })
  return res.json()
}

function fail(msg) {
  console.error('  [FAIL] ' + msg)
  process.exit(1)
}

function ok(msg) {
  console.log('  [PASS] ' + msg)
}

const login = await api('POST', '/api/auth/login', { username: USER, password: PASS })
if (login.code !== 0) fail('登录失败：' + login.msg)
token = login.data.token
ok(`登录 ${USER}`)

// 清掉上次残留
let page = await api('GET', `/api/md/materials?page=1&size=50&keyword=${CODE}`)
for (const row of page.data.records || []) {
  await api('DELETE', '/api/md/materials/' + row.id)
}

const created = await api('POST', '/api/md/materials', { code: CODE, name: 'JS精度测试', baseUnit: '个' })
if (created.code !== 0) fail('新建失败：' + created.msg)
ok('新建物料 ' + CODE)

page = await api('GET', `/api/md/materials?page=1&size=50&keyword=${CODE}`)
const row = page.data.records[0]
if (typeof row.id !== 'string') fail(`id 类型是 ${typeof row.id}（${row.id}），前端会丢精度`)
if (!/^\d{17,19}$/.test(row.id)) fail('id 不是 17-19 位雪花串：' + row.id)
ok(`id 以字符串下发：${row.id}`)
if (typeof page.data.total !== 'number') fail('total 被改成了非数字，分页会坏')
ok(`分页 total 仍是数字：${page.data.total}`)

const detail = await api('GET', '/api/md/materials/' + row.id)
if (detail.code !== 0 || !detail.data) fail('按该 id 查不到自己')
ok('按该 id 能查回自己')

const updated = await api('POST', '/api/md/materials', { id: row.id, code: CODE, name: 'JS精度测试-已改', baseUnit: '个' })
if (updated.code !== 0) fail('按该 id 保存失败：' + updated.msg)

page = await api('GET', `/api/md/materials?page=1&size=50&keyword=${CODE}`)
if (page.data.total !== 1) fail(`保存后同编码变成 ${page.data.total} 条，说明是插入不是更新`)
if (page.data.records[0].name !== 'JS精度测试-已改') fail('名称没改成功')
ok('编辑保存命中同一条记录（total 仍为 1）')

const removed = await api('DELETE', '/api/md/materials/' + row.id)
if (removed.code !== 0) fail('按该 id 删除失败：' + removed.msg)
page = await api('GET', `/api/md/materials?page=1&size=50&keyword=${CODE}`)
if (page.data.total !== 0) fail('删除后仍有残留')
ok('删除命中')

console.log('\n全部通过：主键在浏览器里不丢精度，增删改查闭环 ✅')