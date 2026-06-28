<template>
  <div class="dashboard">
    <!-- 统计卡片 -->
    <div class="stats-row">
      <div class="stat-card">
        <div class="stat-icon" style="background:#ecf5ff">💬</div>
        <div class="stat-body">
          <div class="stat-num">{{ stats.sessions }}</div>
          <div class="stat-label">历史会话总数</div>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon" style="background:#fdf6ec">📋</div>
        <div class="stat-body">
          <div class="stat-num">{{ stats.pendingOrders }}</div>
          <div class="stat-label">待处理工单</div>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon" style="background:#f0f9eb">📚</div>
        <div class="stat-body">
          <div class="stat-num">{{ stats.documents }}</div>
          <div class="stat-label">知识库文档</div>
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-icon" style="background:#fef0f0">👤</div>
        <div class="stat-body">
          <div class="stat-num">{{ stats.onlineAgents }}</div>
          <div class="stat-label">在线坐席</div>
        </div>
      </div>
    </div>

    <!-- 双栏面板 -->
    <div class="panel-row">
      <!-- 最近会话 -->
      <div class="panel">
        <div class="panel-header">
          <span>最近会话</span>
          <router-link to="/admin/sessions" class="panel-link">全部 →</router-link>
        </div>
        <DataTable :columns="sessionColumns" :data="recentSessions" :loading="loading"
                   empty-text="暂无会话" :page-size="5" :total="0">
          <template #col-userId="{ row }">
            {{ row.userId || row.id?.substring(0,14) + '...' || '匿名' }}
          </template>
        </DataTable>
      </div>

      <!-- 最近工单 -->
      <div class="panel">
        <div class="panel-header">
          <span>最近工单</span>
          <router-link to="/admin/orders" class="panel-link">全部 →</router-link>
        </div>
        <DataTable :columns="orderColumns" :data="recentOrders" :loading="loading"
                   empty-text="暂无工单" :page-size="5" :total="0">
          <template #col-status="{ row }">
            <StatusTag :status="row.status" />
          </template>
        </DataTable>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { getSessionList, getOrderList, getDocList } from '../../api'
import DataTable from '../../components/DataTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import api from '../../api'

const loading = ref(false)
const recentSessions = ref([])
const recentOrders = ref([])
const stats = reactive({ sessions: 0, pendingOrders: 0, documents: 0, onlineAgents: 0 })
let timer = null

const sessionColumns = [
  { prop: 'userId', label: '用户', minWidth: '120' },
  { prop: 'status', label: '状态', width: '90', tag: true },
  { prop: 'createTime', label: '时间', minWidth: '140' }
]

const orderColumns = [
  { prop: 'id', label: '工单号', width: '140', truncate: 14 },
  { prop: 'issueType', label: '类型', width: '90' },
  { prop: 'status', label: '状态', width: '100' },
  { prop: 'createTime', label: '时间', width: '140' }
]

async function loadData() {
  loading.value = true
  try {
    const [sRes, oRes, dRes, aRes] = await Promise.all([
      getSessionList(1, 5),
      getOrderList(1, 5),
      getDocList(1, 1),
      api.get('/agent/online').catch(() => ({ data: { data: { count: 0 } } }))
    ])
    recentSessions.value = sRes.data?.data?.records || []
    recentOrders.value = oRes.data?.data?.records || []
    stats.sessions = sRes.data?.data?.total || 0
    stats.pendingOrders = oRes.data?.data?.total || 0
    stats.documents = dRes.data?.data?.total || 0
    stats.onlineAgents = aRes.data?.data?.count || 0
  } catch (e) { /* ignore */ }
  loading.value = false
}

onMounted(() => { loadData(); timer = setInterval(loadData, 30000) })
onUnmounted(() => { clearInterval(timer) })
</script>

<style scoped>
.stats-row { display:grid; grid-template-columns:repeat(4,1fr); gap:16px; margin-bottom:20px }
.stat-card { background:#fff; border-radius:8px; padding:20px; display:flex; align-items:center; gap:16px; box-shadow:0 1px 3px rgba(0,0,0,.05) }
.stat-icon { width:48px; height:48px; border-radius:10px; display:flex; align-items:center; justify-content:center; font-size:24px }
.stat-num { font-size:28px; font-weight:700; color:#303133 }
.stat-label { font-size:13px; color:#909399; margin-top:4px }
.panel-row { display:grid; grid-template-columns:1fr 1fr; gap:16px }
.panel { background:#fff; border-radius:8px; box-shadow:0 1px 3px rgba(0,0,0,.05); overflow:hidden }
.panel-header { padding:14px 20px; border-bottom:1px solid #ebeef5; font-size:15px; font-weight:600; display:flex; justify-content:space-between; align-items:center }
.panel-link { font-size:13px; color:#409eff; text-decoration:none; font-weight:400 }
</style>
