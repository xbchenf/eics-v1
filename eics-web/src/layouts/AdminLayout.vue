<template>
  <div class="admin-layout">
    <!-- Sidebar -->
    <div class="sidebar">
      <div class="logo">EICS<span>智能客服</span></div>
      <div class="nav-menu">
        <router-link v-for="item in navItems" :key="item.path"
          :to="item.path" class="nav-item"
          :class="{ active: route.path.startsWith(item.path) }">
          <span class="nav-icon">{{ item.icon }}</span>
          {{ item.label }}
        </router-link>
      </div>
      <div class="sidebar-footer">EICS v1.0.0</div>
    </div>

    <!-- Main -->
    <div class="main">
      <div class="topbar">
        <span class="breadcrumb">{{ currentTitle }}</span>
        <div class="user-info">
          <span class="online-dot" :class="online ? 'on' : 'off'" />
          <span>{{ authStore.agentName }}</span>
          <StatusTag :status="authStore.agentRole === 'ADMIN' ? 'ADMIN' : 'AGENT_ROLE'"
                     :label="authStore.agentRole" />
          <el-button type="danger" size="small" @click="handleLogout">退出登录</el-button>
        </div>
      </div>
      <div class="content">
        <router-view />
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { agentOnline, agentOffline } from '../api'
import StatusTag from '../components/StatusTag.vue'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const online = ref(false)

onMounted(async () => {
  try { await agentOnline(); online.value = true } catch (_) { /* ignore */ }
})

const navItems = [
  { path: '/admin/dashboard', icon: '📊', label: '工作台总览' },
  { path: '/admin/sessions', icon: '💬', label: '会话管理' },
  { path: '/admin/orders', icon: '📋', label: '工单管理' },
  { path: '/admin/knowledge', icon: '📚', label: '知识库管理' },
  { path: '/admin/settings', icon: '⚙️', label: '系统设置' }
]

const currentTitle = computed(() => {
  const item = navItems.find(n => route.path.startsWith(n.path))
  return item ? item.label : '管理后台'
})

function handleLogout() {
  agentOffline().catch(() => {})
  authStore.logout()
  router.push('/login')
}
</script>

<style scoped>
.admin-layout { display:flex; height:100vh }
.sidebar {
  width:220px; background:#001529; color:#fff; display:flex; flex-direction:column; flex-shrink:0;
  user-select:none;
}
.logo { padding:20px; font-size:17px; font-weight:700; border-bottom:1px solid rgba(255,255,255,.08) }
.logo span { color:#409eff; margin-left:2px }
.nav-menu { flex:1; padding-top:8px }
.nav-item {
  display:flex; align-items:center; gap:10px; padding:13px 24px; font-size:14px;
  color:rgba(255,255,255,.6); text-decoration:none; border-left:3px solid transparent;
  transition:all .2s;
}
.nav-item:hover { color:#fff; background:rgba(255,255,255,.05) }
.nav-item.active, .nav-item.router-link-exact-active {
  color:#fff; background:#409eff; border-left-color:#66b1ff;
}
.nav-icon { font-size:17px; width:22px; text-align:center }
.sidebar-footer { padding:14px 20px; font-size:11px; color:rgba(255,255,255,.3); border-top:1px solid rgba(255,255,255,.08) }

.main { flex:1; display:flex; flex-direction:column; overflow:hidden }
.topbar {
  height:56px; background:#fff; border-bottom:1px solid #e4e7ed;
  display:flex; align-items:center; justify-content:space-between; padding:0 24px; flex-shrink:0;
}
.breadcrumb { font-size:14px; color:#606266; font-weight:500 }
.user-info { display:flex; align-items:center; gap:10px; font-size:14px }
.online-dot { width:8px; height:8px; border-radius:50% }
.online-dot.on { background:#67c23a }
.online-dot.off { background:#c0c4cc }
.content { flex:1; overflow-y:auto; padding:20px 24px; background:#f0f2f5 }
</style>
