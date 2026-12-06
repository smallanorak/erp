import { computed, ref } from 'vue'
import { materialApi } from '../api'

/**
 * 物料候选池。
 *
 * 背景：物料档案可能上万条，单据页不能再"进页面就拉全量"。首屏只带前 200 条（后端已截断），
 * 用户在下拉里输入关键字时再按需远程补齐；已选中的物料即使不在结果集中也保留在池子里，
 * 否则编辑旧单据时下拉会显示成空白，连带单位、限价一起丢。
 *
 * @param {import('vue').ComputedRef<Array>|import('vue').Ref<Array>} baseMaterials 首屏带下来的物料
 */
export function useMaterialPool(baseMaterials) {
  const remote = ref([])

  const pool = computed(() => {
    const map = new Map()
    for (const m of baseMaterials.value || []) {
      map.set(m.id, m)
    }
    for (const m of remote.value) {
      map.set(m.id, m)
    }
    return map
  })

  const options = computed(() => Array.from(pool.value.values()))

  let timer = null

  /** el-select 的 remote-method：250ms 防抖，清空关键字时回到首屏集合 */
  function search(keyword) {
    clearTimeout(timer)
    timer = setTimeout(async () => {
      const q = (keyword || '').trim()
      if (!q) {
        remote.value = []
        return
      }
      try {
        remote.value = await materialApi.search(q, 50)
      } catch {
        remote.value = []
      }
    }, 250)
  }

  /**
   * 编辑旧单据时，把不在首屏集合里的物料按编码补回来。
   * 通常一个都不缺，只有物料总量超过首屏上限时才会触发。
   */
  async function ensure(items, codeOf = (i) => i.materialCode) {
    const missing = (items || []).filter((i) => i.materialId && !pool.value.has(i.materialId))
    if (!missing.length) return
    const lists = await Promise.all(
      missing.map((i) => materialApi.search(codeOf(i) || '', 5).catch(() => []))
    )
    remote.value = [...remote.value, ...lists.flat()]
  }

  return { pool, options, search, ensure }
}