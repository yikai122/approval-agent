<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Search } from '@element-plus/icons-vue'
import { exportLoginLogs, fetchLoginLogs } from '@/api/loginLogs'
import { useAuthStore } from '@/stores/auth'
import type { LoginLogView } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const rows = ref<LoginLogView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const filters = reactive({
  username: '',
  result: '',
  timeRange: [] as Date[],
})

function buildFilter() {
  const [start, end] = filters.timeRange
  return {
    username: filters.username || undefined,
    result: filters.result || undefined,
    startTime: start ? start.toISOString() : undefined,
    endTime: end ? end.toISOString() : undefined,
  }
}

async function load() {
  loading.value = true
  try {
    const data = await fetchLoginLogs({
      page: page.value,
      size: size.value,
      ...buildFilter(),
    })
    rows.value = data.records
    total.value = data.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function formatTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function search() {
  page.value = 1
  void load()
}

async function handleExport() {
  try {
    const blob = await exportLoginLogs(buildFilter())
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `login-logs-${new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '')}.csv`
    link.click()
    URL.revokeObjectURL(url)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <el-input v-model="filters.username" placeholder="用户名" clearable style="width: 180px" @keyup.enter="search" />
      <el-select v-model="filters.result" clearable placeholder="结果" style="width: 120px">
        <el-option label="成功" value="SUCCESS" />
        <el-option label="失败" value="FAILURE" />
      </el-select>
      <el-date-picker
        v-model="filters.timeRange"
        type="datetimerange"
        range-separator="至"
        start-placeholder="开始时间"
        end-placeholder="结束时间"
        style="width: 360px"
      />
      <el-button :icon="Search" @click="search">查询</el-button>
      <el-button v-if="auth.hasPerm('system:loginlog:export')" :icon="Download" @click="handleExport">导出</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="username" label="用户名" min-width="130" />
      <el-table-column prop="userId" label="用户ID" width="90" align="center">
        <template #default="{ row }">{{ row.userId ?? '-' }}</template>
      </el-table-column>
      <el-table-column label="结果" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.result === 'SUCCESS' ? 'success' : 'danger'" size="small">
            {{ row.result === 'SUCCESS' ? '成功' : '失败' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="message" label="原因" min-width="180">
        <template #default="{ row }">{{ row.message || '-' }}</template>
      </el-table-column>
      <el-table-column prop="ip" label="IP" width="140" />
      <el-table-column prop="userAgent" label="客户端" min-width="200">
        <template #default="{ row }">
          <span :title="row.userAgent">{{ row.userAgent || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
      </el-table-column>
    </el-table>

    <div class="pagination-bar">
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="(value: number) => { page = value; load() }"
      />
    </div>
  </div>
</template>
