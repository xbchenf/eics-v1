<template>
  <div class="page">
    <PageHeader title="知识库管理" subtitle="上传和管理知识库文档" />

    <div class="panel">
      <div class="panel-header">文档列表</div>
      <div class="toolbar">
        <SearchBar placeholder="搜索文档标题..." filter-placeholder="全部状态"
          :filters="statusFilters" v-model="keyword" v-model:filter="statusFilter"
          @search="(p) => { keyword = p.keyword; statusFilter = p.filter; onSearch() }" />
        <input ref="fileInput" type="file" accept=".pdf,.docx,.doc,.txt,.md"
               style="display:none" @change="handleUpload" />
        <el-button type="primary" :loading="uploading" @click="$refs.fileInput.click()">
          📎 上传文档
        </el-button>
      </div>

      <DataTable :columns="columns" :data="docs" :loading="loading"
        :total="total" :page-size="pageSize" :current-page="page"
        empty-text="暂无文档" empty-icon="📚" empty-action="上传文档"
        @page-change="onPageChange">
        <template #col-fileType="{ row }">
          <StatusTag :status="row.fileType?.toUpperCase()" :label="row.fileType" />
        </template>
        <template #col-status="{ row }">
          <StatusTag :status="row.status" />
        </template>
        <template #col-fileSize="{ row }">
          {{ formatSize(row.fileSize) }}
        </template>
        <template #actions="{ row }">
          <el-popconfirm title="确定删除此文档？切片数据也将清除" @confirm="handleDelete(row)">
            <template #reference>
              <el-button type="danger" size="small">删除</el-button>
            </template>
          </el-popconfirm>
        </template>
      </DataTable>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getDocList, uploadDoc, deleteDoc } from '../../api'
import PageHeader from '../../components/PageHeader.vue'
import SearchBar from '../../components/SearchBar.vue'
import DataTable from '../../components/DataTable.vue'
import StatusTag from '../../components/StatusTag.vue'
import { ElMessage } from 'element-plus'

const loading = ref(false)
const uploading = ref(false)
const docs = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const statusFilter = ref('')
const fileInput = ref(null)

const statusFilters = [
  { label: '就绪', value: 'READY' },
  { label: '解析中', value: 'PARSING' },
  { label: '失败', value: 'FAILED' }
]

const columns = [
  { prop: 'title', label: '标题', minWidth: '180' },
  { prop: 'fileType', label: '类型', width: '70' },
  { prop: 'fileSize', label: '大小', width: '80' },
  { prop: 'chunkCount', label: '切片', width: '60' },
  { prop: 'status', label: '状态', width: '80' },
  { prop: 'createTime', label: '上传时间', minWidth: '140' }
]

function formatSize(bytes) {
  if (!bytes) return '-'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1024*1024) return (bytes/1024).toFixed(1) + ' KB'
  return (bytes/(1024*1024)).toFixed(1) + ' MB'
}

async function load() {
  loading.value = true
  try {
    const res = await getDocList(page.value, pageSize.value, statusFilter.value || undefined, keyword.value || undefined)
    docs.value = res.data?.data?.records || []
    total.value = res.data?.data?.total || 0
  } catch (e) { ElMessage.error('加载失败') }
  loading.value = false
}

function onSearch() { page.value = 1; load() }
function onPageChange(p) { page.value = p; load() }

async function handleUpload(e) {
  const file = e.target.files[0]
  if (!file) return
  uploading.value = true
  try {
    const res = await uploadDoc(file)
    if (res.code === 200) { ElMessage.success(`「${file.name}」上传成功`); load() }
    else ElMessage.error(res.message || '上传失败')
  } catch (err) { ElMessage.error('上传失败') }
  uploading.value = false
  e.target.value = ''
}

async function handleDelete(row) {
  try {
    await deleteDoc(row.id)
    ElMessage.success('已删除')
    load()
  } catch (e) { ElMessage.error('删除失败') }
}

onMounted(load)
</script>

<style scoped>
.panel { background:#fff; border-radius:8px; box-shadow:0 1px 3px rgba(0,0,0,.05); overflow:hidden }
.panel-header { padding:14px 20px; font-size:15px; font-weight:600; border-bottom:1px solid #ebeef5 }
.toolbar { display:flex; align-items:center; justify-content:space-between; padding:16px 20px; gap:12px }
</style>
