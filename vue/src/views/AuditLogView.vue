<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Search } from '@element-plus/icons-vue'
import { exportAuditLogs, fetchAuditLogs, type AuditLogFilter, type AuditLogQuery } from '@/api/audit'
import { useViewportWidth } from '@/composables/useViewportWidth'
import { useAuthStore } from '@/stores/auth'
import type { AuditLogView } from '@/types'

const auth = useAuthStore()
const viewport = useViewportWidth()
const showModule = computed(() => viewport.value >= 1100)
const showDuration = computed(() => viewport.value >= 1240)
const showIp = computed(() => viewport.value >= 1380)

const loading = ref(false)
const rows = ref<AuditLogView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)

const filters = reactive({
  category: '',
  eventType: '',
  module: '',
  action: '',
  actorName: '',
  targetType: '',
  targetId: '',
  result: '',
  traceId: '',
  timeRange: [] as Date[],
})

const drawerVisible = ref(false)
const current = ref<AuditLogView | null>(null)

function formatDateTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function pretty(value?: string): string {
  if (!value) {
    return ''
  }
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

function asLog(row: unknown): AuditLogView {
  return row as AuditLogView
}

function resultTagType(result: string): 'success' | 'danger' | 'info' {
  if (result === 'SUCCESS') {
    return 'success'
  }
  return result === 'FAILED' ? 'danger' : 'info'
}

function buildFilterQuery(): AuditLogFilter {
  const [start, end] = filters.timeRange
  return {
    category: filters.category || undefined,
    eventType: filters.eventType || undefined,
    module: filters.module || undefined,
    action: filters.action || undefined,
    actorName: filters.actorName || undefined,
    targetType: filters.targetType || undefined,
    targetId: filters.targetId || undefined,
    result: filters.result || undefined,
    traceId: filters.traceId || undefined,
    startTime: start ? start.toISOString() : undefined,
    endTime: end ? end.toISOString() : undefined,
  }
}

function buildQuery(): AuditLogQuery {
  return {
    page: page.value,
    size: size.value,
    ...buildFilterQuery(),
  }
}

async function load() {
  loading.value = true
  try {
    const result = await fetchAuditLogs(buildQuery())
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  void load()
}

function reset() {
  filters.category = ''
  filters.eventType = ''
  filters.module = ''
  filters.action = ''
  filters.actorName = ''
  filters.targetType = ''
  filters.targetId = ''
  filters.result = ''
  filters.traceId = ''
  filters.timeRange = []
  page.value = 1
  void load()
}

async function handleExport() {
  try {
    const blob = await exportAuditLogs(buildFilterQuery())
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `audit-logs-${new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '')}.csv`
    link.click()
    URL.revokeObjectURL(url)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function openDetail(row: unknown) {
  current.value = asLog(row)
  drawerVisible.value = true
}

onMounted(load)
</script>

<template>
  <div class="page">
    <el-card shadow="never" class="filters">
      <div class="filter-row">
        <el-select v-model="filters.category" placeholder="类别" clearable style="width: 130px">
          <el-option label="认证事件" value="AUTH" />
          <el-option label="业务操作" value="OPER" />
        </el-select>
        <el-input v-model="filters.eventType" placeholder="事件类型，如 USER_CREATED" clearable style="width: 220px" />
        <el-input v-model="filters.module" placeholder="模块" clearable style="width: 130px" />
        <el-input v-model="filters.action" placeholder="动作" clearable style="width: 130px" />
        <el-input v-model="filters.actorName" placeholder="操作人" clearable style="width: 150px" />
        <el-input v-model="filters.targetType" placeholder="目标类型" clearable style="width: 130px" />
        <el-input v-model="filters.targetId" placeholder="目标 ID" clearable style="width: 130px" />
        <el-input v-model="filters.traceId" placeholder="traceId" clearable style="width: 180px" />
        <el-select v-model="filters.result" placeholder="结果" clearable style="width: 120px">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAILED" />
          <el-option label="跳过" value="SKIPPED" />
        </el-select>
        <el-date-picker
          v-model="filters.timeRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="width: 360px"
        />
        <el-button :icon="Search" type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
        <el-button v-if="auth.hasPerm('system:auditlog:export')" :icon="Download" @click="handleExport">导出</el-button>
      </div>
    </el-card>

    <el-card shadow="never" class="table-card">
      <el-table
        v-loading="loading"
        :data="rows"
        row-key="id"
        size="small"
        @row-click="openDetail"
      >
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatDateTime(asLog(row).createdTime) }}</template>
        </el-table-column>
        <el-table-column label="类别" width="90">
          <template #default="{ row }">
            <el-tag :type="asLog(row).category === 'AUTH' ? 'warning' : 'info'" size="small">
              {{ asLog(row).category === 'AUTH' ? '认证' : '操作' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="eventType" label="事件" width="180" show-overflow-tooltip />
        <el-table-column v-if="showModule" label="模块 / 动作" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">
            {{ [asLog(row).module, asLog(row).action].filter(Boolean).join(' / ') || '-' }}
          </template>
        </el-table-column>
        <el-table-column prop="actorName" label="操作人" width="120" show-overflow-tooltip />
        <el-table-column label="目标" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            {{ asLog(row).targetType ? `${asLog(row).targetType} #${asLog(row).targetId ?? '-'}` : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="结果" width="90">
          <template #default="{ row }">
            <el-tag :type="resultTagType(asLog(row).result)" size="small">{{ asLog(row).result }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="showDuration" label="耗时" width="90">
          <template #default="{ row }">
            {{ asLog(row).durationMs != null ? `${asLog(row).durationMs} ms` : '-' }}
          </template>
        </el-table-column>
        <el-table-column v-if="showIp" prop="ip" label="IP" width="140" show-overflow-tooltip />
      </el-table>

      <el-pagination
        v-model:current-page="page"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        class="pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <el-drawer v-model="drawerVisible" title="审计详情" size="520px">
      <template v-if="current">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="时间">{{ formatDateTime(current.createdTime) }}</el-descriptions-item>
          <el-descriptions-item label="事件">{{ current.eventType }}</el-descriptions-item>
          <el-descriptions-item label="类别">{{ current.category }}</el-descriptions-item>
          <el-descriptions-item label="模块 / 动作">
            {{ [current.module, current.action].filter(Boolean).join(' / ') || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="操作人">
            {{ current.actorName || '-' }}（id: {{ current.actorId ?? '-' }}）
          </el-descriptions-item>
          <el-descriptions-item label="目标">
            {{ current.targetType || '-' }} / {{ current.targetId ?? '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="接口">
            {{ current.requestMethod || '-' }} {{ current.requestUri || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="结果">
            {{ current.result }}
            <span v-if="current.errorCode">（{{ current.errorCode }}：{{ current.errorMsg }}）</span>
          </el-descriptions-item>
          <el-descriptions-item label="耗时">
            {{ current.durationMs != null ? `${current.durationMs} ms` : '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="来源">
            {{ current.ip || '-' }} · {{ current.userAgent || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="traceId">{{ current.traceId || '-' }}</el-descriptions-item>
          <el-descriptions-item v-if="current.detail" label="明细">{{ current.detail }}</el-descriptions-item>
        </el-descriptions>
        <template v-if="current.extra">
          <div class="section-title">结构化上下文</div>
          <pre class="json">{{ pretty(current.extra) }}</pre>
        </template>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.filter-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.table-card :deep(.el-table__row) {
  cursor: pointer;
}

.pager {
  margin-top: 12px;
  justify-content: flex-end;
}

.section-title {
  margin: 16px 0 8px;
  font-weight: 600;
  font-size: 14px;
}

.json {
  margin: 0;
  padding: 12px;
  background: #f6f8fa;
  border-radius: 6px;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
