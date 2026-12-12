<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { disableWorkflow, fetchWorkflow, fetchWorkflows } from '@/api/workflows'
import { useAuthStore } from '@/stores/auth'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { WorkflowDetail, WorkflowSummary } from '@/types'

const auth = useAuthStore()
const viewport = useViewportWidth()
const showMore = computed(() => viewport.value >= 1200)

const loading = ref(false)
const rows = ref<WorkflowSummary[]>([])
const detailVisible = ref(false)
const detail = ref<WorkflowDetail | null>(null)
const detailLoading = ref(false)

const typeText: Record<string, string> = {
  PURCHASE: '采购申请',
  EXPENSE_REIMBURSEMENT: '费用报销',
}

function requestTypeText(value: string): string {
  return typeText[value] ?? value
}

function formatDateTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function asWorkflow(row: unknown): WorkflowSummary {
  return row as WorkflowSummary
}

async function load() {
  loading.value = true
  try {
    rows.value = await fetchWorkflows()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function openDetail(row: WorkflowSummary) {
  detailLoading.value = true
  detailVisible.value = true
  try {
    detail.value = await fetchWorkflow(row.id)
  } catch (error) {
    ElMessage.error((error as Error).message)
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

async function disable(row: WorkflowSummary) {
  try {
    await ElMessageBox.confirm(`停用后「${row.name}」将不能再发起新单据，确定吗？`, '停用流程', {
      type: 'warning',
      confirmButtonText: '停用',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await disableWorkflow(row.id)
    ElMessage.success('已停用')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page-card">
    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="流程编码" min-width="150" />
      <el-table-column prop="name" label="流程名称" min-width="130" />
      <el-table-column label="单据类型" width="100">
        <template #default="{ row }">{{ requestTypeText(row.requestType) }}</template>
      </el-table-column>
      <el-table-column label="版本" width="70" align="center">
        <template #default="{ row }">V{{ row.versionNo ?? '-' }}</template>
      </el-table-column>
      <el-table-column v-if="showMore" label="节点数" width="70" align="center">
        <template #default="{ row }">{{ row.nodeCount }}</template>
      </el-table-column>
      <el-table-column label="发布状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">
            {{ row.status === 0 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="showMore" label="发布时间" width="150">
        <template #default="{ row }">{{ formatDateTime(row.publishedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(asWorkflow(row))">查看</el-button>
          <el-button
            v-if="row.status === 0 && auth.hasPerm('workflow:update')"
            link
            type="danger"
            @click="disable(asWorkflow(row))"
          >
            停用
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-drawer v-model="detailVisible" title="流程定义详情" size="520px">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="1" border>
            <el-descriptions-item label="编码">{{ detail.code }}</el-descriptions-item>
            <el-descriptions-item label="名称">{{ detail.name }}</el-descriptions-item>
            <el-descriptions-item label="单据类型">{{ requestTypeText(detail.requestType) }}</el-descriptions-item>
            <el-descriptions-item label="版本">
              V{{ detail.versionNo ?? '-' }}（{{ detail.versionStatus ?? '-' }}）
            </el-descriptions-item>
            <el-descriptions-item label="说明">{{ detail.description || '-' }}</el-descriptions-item>
          </el-descriptions>

          <h4>节点</h4>
          <el-timeline>
            <el-timeline-item v-for="node in detail.nodes" :key="node.nodeCode" :timestamp="node.nodeType">
              <div class="node-line">
                <strong>{{ node.order }}. {{ node.name }}</strong>
                <el-tag size="small" type="info">{{ node.nodeCode }}</el-tag>
              </div>
              <div v-for="(assignee, idx) in node.assignees" :key="idx" class="muted">
                审批人：{{ assignee.ruleTypeText }}
                <span v-if="assignee.sourceName">（{{ assignee.sourceName }}）</span>
              </div>
            </el-timeline-item>
          </el-timeline>

          <h4>流转</h4>
          <el-table :data="detail.transitions" border size="small">
            <el-table-column prop="fromNodeCode" label="从" width="130" />
            <el-table-column prop="toNodeCode" label="到" width="130" />
            <el-table-column prop="conditionType" label="条件" />
            <el-table-column prop="priority" label="优先级" width="80" align="center" />
          </el-table>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.detail-body {
  padding: 0 4px;
}

.node-line {
  display: flex;
  align-items: center;
  gap: 10px;
}
</style>
