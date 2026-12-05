<template>
  <div class="faq-root">
    <!-- 问答面板 -->
    <transition name="faq-pop">
      <div v-if="panelOpen" class="faq-panel">
        <div class="faq-panel-head">
          <span class="faq-panel-title">智能助手</span>
          <el-icon class="faq-close" @click="panelOpen = false"><Close /></el-icon>
        </div>

        <div ref="msgBox" class="faq-messages">
          <div v-for="m in messages" :key="m.id" class="msg" :class="m.role">
            <div class="bubble">{{ m.content }}</div>
            <div v-if="m.role === 'assistant' && m.traceId && !m.rated" class="fb">
              <span @click="feedback(m, true)">有用</span>
              <span @click="feedback(m, false)">无用</span>
            </div>
          </div>
          <div v-if="typing" class="msg assistant"><div class="bubble typing">…</div></div>
        </div>

        <div v-if="messages.length <= 1" class="faq-quick">
          <span v-for="q in quick" :key="q" @click="send(q)">{{ q }}</span>
        </div>

        <div class="faq-input">
          <textarea
            v-model="draft"
            rows="1"
            placeholder="输入你的问题，回车发送"
            @keydown.enter.exact.prevent="send()"
          ></textarea>
          <el-icon class="faq-send" :class="{ disabled: busy }" @click="send()"><Promotion /></el-icon>
        </div>
      </div>
    </transition>

    <!-- 右侧竖向悬浮栏（腾讯云式） -->
    <div class="faq-rail">
      <div class="rail-btn" title="智能问答" @click="togglePanel">
        <el-icon><Service /></el-icon>
      </div>
      <div class="rail-btn" title="帮助文档" @click="openManual">
        <el-icon><Reading /></el-icon>
      </div>
      <a class="rail-btn" title="下载使用手册" :href="baseUrl + 'manual.html'" download="LiteERP使用手册.html">
        <el-icon><Download /></el-icon>
      </a>
      <div class="rail-btn" title="意见反馈" @click="togglePanel">
        <el-icon><ChatDotRound /></el-icon>
      </div>
      <div class="rail-avatar" title="智能助手">
        <el-icon><User /></el-icon>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Service,
  Reading,
  Download,
  ChatDotRound,
  User,
  Close,
  Promotion
} from '@element-plus/icons-vue'

const panelOpen = ref(false)
const draft = ref('')
const typing = ref(false)
const busy = ref(false)
const messages = ref([])
const msgBox = ref(null)
const baseUrl = import.meta.env.BASE_URL

// 会话标识：刷新页面保持不变，便于 FAQ Platform 串联多轮
const sessionId = ref(localStorage.getItem('liteerp_faq_session') || newSessionId())

const quick = [
  '如何创建采购订单？',
  '如何查看经营报表？',
  '如何新增物料？',
  '销售出库怎么操作？'
]

onMounted(() => {
  messages.value.push({ id: 1, role: 'assistant', content: '你好，我是 LiteERP 智能助手，请问有什么可以帮你？' })
})

function newSessionId() {
  const id = 'erp-' + Math.random().toString(36).slice(2) + Date.now().toString(36)
  localStorage.setItem('liteerp_faq_session', id)
  return id
}

function togglePanel() {
  panelOpen.value = !panelOpen.value
  if (panelOpen.value) {
    nextTick(() => msgBox.value?.scrollTo({ top: msgBox.value.scrollHeight }))
  }
}

function openManual() {
  window.open(baseUrl + 'manual.html', '_blank')
}

async function send(text) {
  const question = (text ?? draft.value).trim()
  if (!question || busy.value) return
  busy.value = true
  draft.value = ''
  messages.value.push({ id: Date.now(), role: 'user', content: question })
  const answer = { id: Date.now() + 1, role: 'assistant', content: '', traceId: null }
  messages.value.push(answer)
  typing.value = true
  await scrollBottom()

  try {
    const token = localStorage.getItem('liteerp_token')
    const resp = await fetch('/api/faq/ask/stream', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: JSON.stringify({ question, sessionId: sessionId.value })
    })

    if (!resp.ok) {
      const text = await resp.text()
      throw new Error(parseError(text) || `请求失败(${resp.status})`)
    }
    if (!resp.body) {
      throw new Error('当前浏览器不支持流式响应')
    }

    await consumeSse(resp, (evt) => {
      if (evt.event === 'delta') {
        const d = evt.data || {}
        answer.content += d.text || ''
        scrollBottom()
      } else if (evt.event === 'done') {
        const d = evt.data || {}
        answer.traceId = d.traceId || null
      } else if (evt.event === 'error') {
        const e = evt.data || {}
        throw new Error(e.message || '服务繁忙，请稍后重试')
      }
    })

    if (!answer.content) {
      answer.content = '抱歉，暂时没有找到答案，可以换个问法试试。'
    }
  } catch (err) {
    answer.content = err.message || '网络异常，请稍后重试'
  } finally {
    typing.value = false
    busy.value = false
    await scrollBottom()
  }
}

async function feedback(msg, useful) {
  try {
    const token = localStorage.getItem('liteerp_token')
    await fetch('/api/faq/feedback', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: JSON.stringify({ traceId: msg.traceId, useful })
    })
    msg.rated = true
  } catch (err) {
    ElMessage.error('反馈提交失败，请重试')
  }
}

async function scrollBottom() {
  await nextTick()
  if (msgBox.value) {
    msgBox.value.scrollTop = msgBox.value.scrollHeight
  }
}

function parseError(text) {
  try {
    const obj = JSON.parse(text)
    return obj.msg || obj.message
  } catch (e) {
    return null
  }
}

/**
 * 解析 SSE 流。事件格式与 FAQ Platform 一致：event: 与 data: 行，空行分隔事件。
 */
async function consumeSse(resp, onEvent) {
  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  let event = 'message'
  let data = ''

  const handleLine = (line) => {
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      data += (data ? '\n' : '') + line.slice(5).trim()
    } else if (line === '' && data) {
      let parsed = data
      try { parsed = JSON.parse(data) } catch (e) { /* 非 JSON 按原文 */ }
      onEvent({ event, data: parsed })
      event = 'message'
      data = ''
    }
  }

  while (true) {
    const { done, value } = await reader.read()
    buffer += decoder.decode(value || new Uint8Array(), { stream: !done })
    let idx
    while ((idx = buffer.indexOf('\n')) >= 0) {
      const line = buffer.slice(0, idx)
      buffer = buffer.slice(idx + 1)
      handleLine(line)
    }
    if (done) {
      if (buffer) handleLine(buffer)
      break
    }
  }
}
</script>

<style scoped>
.faq-root {
  position: fixed;
  right: 18px;
  top: 50%;
  transform: translateY(-50%);
  z-index: 3000;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

/* 问答面板 */
.faq-panel {
  position: absolute;
  right: 64px;
  bottom: 0;
  width: min(360px, calc(100vw - 100px));
  height: min(520px, calc(100vh - 120px));
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.18);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid #e5e7eb;
}

.faq-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  background: #2563eb;
  color: #fff;
}

.faq-panel-title {
  font-size: 15px;
  font-weight: 600;
}

.faq-close {
  cursor: pointer;
  font-size: 18px;
}

.faq-messages {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: #f7f8fa;
}

.msg {
  display: flex;
  flex-direction: column;
}

.msg.user {
  align-items: flex-end;
}

.msg.assistant {
  align-items: flex-start;
}

.bubble {
  max-width: 84%;
  padding: 9px 12px;
  border-radius: 12px;
  font-size: 14px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
}

.msg.user .bubble {
  background: #2563eb;
  color: #fff;
  border-bottom-right-radius: 4px;
}

.msg.assistant .bubble {
  background: #fff;
  color: #1f2937;
  border: 1px solid #e5e7eb;
  border-bottom-left-radius: 4px;
}

.bubble.typing::after {
  content: '…';
  animation: blink 1s infinite;
}

@keyframes blink {
  50% { opacity: 0.3; }
}

.fb {
  display: flex;
  gap: 10px;
  margin-top: 4px;
  font-size: 12px;
  color: #6b7280;
}

.fb span {
  cursor: pointer;
}

.fb span:hover {
  color: #2563eb;
}

.faq-quick {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 14px;
  border-top: 1px solid #eef0f3;
  background: #fff;
}

.faq-quick span {
  font-size: 12px;
  color: #2563eb;
  background: #eff6ff;
  padding: 5px 10px;
  border-radius: 14px;
  cursor: pointer;
}

.faq-input {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px;
  border-top: 1px solid #e5e7eb;
  background: #fff;
}

.faq-input textarea {
  flex: 1;
  resize: none;
  border: 1px solid #d1d5db;
  border-radius: 10px;
  padding: 9px 11px;
  font-size: 14px;
  font-family: inherit;
  max-height: 96px;
  outline: none;
}

.faq-input textarea:focus {
  border-color: #2563eb;
}

.faq-send {
  width: 34px;
  height: 34px;
  cursor: pointer;
  color: #fff;
  background: #2563eb;
  border-radius: 10px;
  padding: 7px;
}

.faq-send.disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* 竖向悬浮栏 */
.faq-rail {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 24px;
  padding: 6px;
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.12);
}

.rail-btn {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  cursor: pointer;
  color: #4b5563;
  font-size: 18px;
  text-decoration: none;
  transition: all 0.15s;
}

.rail-btn:hover {
  background: #eff6ff;
  color: #2563eb;
}

.rail-avatar {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: #2563eb;
  color: #fff;
  font-size: 18px;
  margin-top: 2px;
}

.faq-pop-enter-active,
.faq-pop-leave-active {
  transition: opacity 0.15s, transform 0.15s;
}

.faq-pop-enter-from,
.faq-pop-leave-to {
  opacity: 0;
  transform: translateY(8px);
}
</style>
