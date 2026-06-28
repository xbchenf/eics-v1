<template>
  <div class="chat-container">
    <!-- 头部 -->
    <el-header class="chat-header">
      <h2>EICS 智能客服</h2>
      <el-tag :type="statusTagType">{{ statusText }}</el-tag>
    </el-header>

    <!-- 消息列表 -->
    <div class="chat-messages" ref="msgBox">
      <EmptyState v-if="messages.length === 0" icon="💬"
        description="您好！我是 EICS 智能助手，有什么可以帮您？" />
      <div v-for="(msg, i) in messages" :key="i"
           :class="['message', msg.sender === 'user' ? 'message-user' : 'message-bot']">
        <div class="message-bubble">
          {{ msg.text }}
          <div v-if="msg.buttons && msg.buttons.length" class="msg-buttons">
            <button v-for="(b, j) in msg.buttons" :key="j"
                    class="quick-reply-btn" @click="handleButtonClick(b.payload)">
              {{ b.title }}
            </button>
          </div>
        </div>
        <div class="message-time">{{ msg.time }}</div>
      </div>
      <div v-if="sending" class="message message-user">
        <div class="message-bubble sending">{{ inputText || '...' }}</div>
      </div>
      <div v-if="receiving" class="message message-bot">
        <div class="message-bubble typing">正在输入...</div>
      </div>
      <div v-if="reconnecting" class="reconnect-bar">
        ⚠ 连接断开，正在重连... ({{ reconnectAttempt }}/3)
      </div>
    </div>

    <!-- 输入区域 -->
    <div class="chat-input">
      <el-input v-model="inputText" placeholder="输入您的问题..."
                @keyup.enter="sendMessage" :disabled="sending || reconnecting">
        <template #append>
          <el-button @click="sendMessage" :disabled="!inputText.trim() || sending || reconnecting" :loading="sending">
            发送
          </el-button>
        </template>
      </el-input>
      <div class="quick-actions">
        <el-button size="small" @click="quickSend('转人工')">🔁 转人工</el-button>
        <el-button size="small" @click="quickSend('提交工单')">📋 提交工单</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, onUnmounted } from 'vue'
import EmptyState from '../components/EmptyState.vue'

const SENDER_ID = 'user-' + Math.random().toString(36).substring(2, 10)
const WS_PROTOCOL = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
const WS_URL = `${WS_PROTOCOL}//${window.location.host}/ws/chat`

const messages = ref([])
const inputText = ref('')
const sending = ref(false)
const receiving = ref(false)
const reconnecting = ref(false)
const reconnectAttempt = ref(0)
const msgBox = ref(null)
const statusText = ref('🤖 AI 机器人接待中')
const statusTagType = ref('success')
let ws = null
let reconnectTimer = null
const MAX_RECONNECT = 3

function addMessage(text, sender, buttons) {
  messages.value.push({ text, sender, time: new Date().toLocaleTimeString(), buttons: buttons || [] })
}

function handleButtonClick(payload) {
  inputText.value = payload
  sendMessage()
}

function scrollToBottom() {
  nextTick(() => {
    if (msgBox.value) msgBox.value.scrollTop = msgBox.value.scrollHeight
  })
}

function connectWebSocket() {
  reconnecting.value = true
  ws = new WebSocket(`${WS_URL}/${SENDER_ID}`)

  ws.onopen = () => {
    reconnecting.value = false
    reconnectAttempt.value = 0
  }

  ws.onmessage = (event) => {
    receiving.value = false
    try {
      const data = JSON.parse(event.data)
      if (data.type === 'session_closed') {
        addMessage(data.content || '人工服务已结束。', 'bot')
        statusText.value = '🤖 AI 机器人接待中'
        statusTagType.value = 'success'
      } else if (data.type === 'error') {
        addMessage(data.content || '发送失败，请稍后重试', 'bot')
      } else if (data.type === 'message') {
        addMessage(data.content, 'bot', data.buttons)
        const txt = data.content || ''
        if (txt.includes('转接人工坐席') || txt.includes('转接人工客服')) {
          statusText.value = '🧑 等待坐席接入中'
          statusTagType.value = 'warning'
        }
      }
      scrollToBottom()
    } catch (e) { /* ignore */ }
  }

  ws.onerror = () => { /* handled by onclose */ }

  ws.onclose = () => {
    ws = null
    reconnecting.value = false
    if (reconnectAttempt.value < MAX_RECONNECT) {
      reconnectAttempt.value++
      const delay = Math.pow(2, reconnectAttempt.value - 1) * 1000 // 1s, 2s, 4s
      reconnectTimer = setTimeout(connectWebSocket, delay)
    }
  }
}

function sendMessage() {
  const text = inputText.value.trim()
  if (!text || !ws || ws.readyState !== WebSocket.OPEN) return

  addMessage(text, 'user')
  sending.value = true
  receiving.value = true
  try {
    ws.send(JSON.stringify({ sender_type: 'USER', content: text }))
  } catch (e) {
    addMessage('发送失败，请稍后重试', 'bot')
  }
  sending.value = false
  inputText.value = ''
  scrollToBottom()
}

function quickSend(text) {
  inputText.value = text
  sendMessage()
}

onMounted(() => { connectWebSocket() })
onUnmounted(() => {
  if (ws) { ws.close(); ws = null }
  if (reconnectTimer) clearTimeout(reconnectTimer)
})
</script>

<style scoped>
.chat-container {
  max-width:720px; margin:0 auto; height:100vh;
  display:flex; flex-direction:column; background:#fff; box-shadow:0 0 20px rgba(0,0,0,.05);
}
.chat-header {
  display:flex; justify-content:space-between; align-items:center;
  padding:16px 20px; border-bottom:1px solid #ebeef5; background:#fff;
}
.chat-header h2 { margin:0; font-size:18px; color:#303133 }
.chat-messages { flex:1; overflow-y:auto; padding:20px; background:#fafafa }
.message { margin-bottom:16px; display:flex; flex-direction:column }
.message-user { align-items:flex-end }
.message-bot { align-items:flex-start }
.message-bubble {
  max-width:75%; padding:10px 16px; border-radius:12px; font-size:14px;
  line-height:1.6; white-space:pre-wrap; word-break:break-word;
}
.message-user .message-bubble { background:#409eff; color:#fff; border-bottom-right-radius:4px }
.message-bot .message-bubble { background:#fff; color:#303133; border:1px solid #e4e7ed; border-bottom-left-radius:4px }
.message-time { font-size:11px; color:#c0c4cc; margin-top:4px }
.sending { opacity:.6 }
.typing { color:#909399; font-style:italic }
.reconnect-bar {
  text-align:center; padding:8px; background:#fdf6ec; color:#e6a23c;
  border-radius:6px; font-size:13px; margin:8px 0;
}
.chat-input { padding:16px 20px; border-top:1px solid #ebeef5; background:#fff }
.quick-actions { margin-top:8px; display:flex; gap:8px }
.msg-buttons { margin-top:8px; display:flex; flex-wrap:wrap; gap:6px }
.quick-reply-btn {
  padding:5px 14px; border:1px solid #409eff; background:#fff; color:#409eff;
  border-radius:16px; cursor:pointer; font-size:13px; transition:all .15s;
}
.quick-reply-btn:hover { background:#409eff; color:#fff }
</style>
