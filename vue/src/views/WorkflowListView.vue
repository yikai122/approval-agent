<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createVersion, createWorkflow, disableWorkflow, fetchWorkflow, fetchWorkflows } from '@/api/workflows'
import { useAuthStore } from '@/stores/auth'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { FlowPackagePayload, WorkflowDetail, WorkflowSummary } from '@/types'

const auth = useAuthStore()
const router = useRouter()
const viewport = useViewportWidth()
const showMore = computed(() => viewport.value >= 1200)

const loading = ref(false)
const rows = ref<WorkflowSummary[]>([])
const detailVisible = ref(false)
const detail = ref<WorkflowDetail | null>(null)
const detailLoading = ref(false)

const createVisible = ref(false)
const createSaving = ref(false)
const createForm = reactive<FlowPackagePayload>({
  code: '',
  name: '',
  orderType: 'PURCHASE',
  description: '',
})

const typeText: Record<string, string> = {
  PURCHASE: '采购申请',
  EXPENSE_REIMBURSEMENT: '费用报销',
}

function orderTypeText(value: string): string {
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

function openCreate() {
  createForm.code = ''
  createForm.name = ''
  createForm.orderType = 'PURCHASE'
  createForm.description = ''
  createVisible.value = true
}

async function submitCreate() {
  if (!createForm.code || !createForm.name) {
    ElMessage.warning('请填写流程编码与名称')
    return
  }
  createSaving.value = true
  try {
    const flowId = await createWorkflow({ ...createForm })
    const versionId = await createVersion(flowId)
    createVisible.value = false
    ElMessage.success('已创建，进入设计')
    await router.push(`/workflows/versions/${versionId}/design`)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    createSaving.value = false
  }
}

async function openDesign(row: WorkflowSummary) {
  try {
    const versionId = await createVersion(row.id)
    await router.push(`/workflows/versions/${versionId}/design`)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <div class="spacer" />
      <el-button
        v-if="auth.hasPerm('workflow:update')"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新建流程
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="流程编码" min-width="150" />
      <el-table-column prop="name" label="流程名称" min-width="130" />
      <el-table-column label="单据类型" width="100">
        <template #default="{ row }">{{ orderTypeText(row.orderType) }}</template>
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
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="auth.hasPerm('workflow:update')"
            link
            type="primary"
            @click="openDesign(asWorkflow(row))"
          >
            设计
          </el-button>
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

    <el-dialog v-model="createVisible" title="新建流程" width="480px">
      <el-form label-width="88px">
        <el-form-item label="编码">
          <el-input v-model="createForm.code" placeholder="如 PURCHASE_V2" />
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="createForm.name" placeholder="如 采购申请流程" />
        </el-form-item>
        <el-form-item label="单据类型">
          <el-select v-model="createForm.orderType" style="width: 100%">
            <el-option label="采购申请" value="PURCHASE" />
            <el-option label="费用报销" value="EXPENSE_REIMBURSEMENT" />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="createForm.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="createVisible = false">取消</el-button>
          <el-button type="primary" :loading="createSaving" @click="submitCreate">创建并设计</el-button>
        </div>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" title="流程管理详情" size="520px">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="1" border>
            <el-descriptions-item label="编码">{{ detail.code }}</el-descriptions-item>
            <el-descriptions-item label="名称">{{ detail.name }}</el-descriptions-item>
            <el-descriptions-item label="单据类型">{{ orderTypeText(detail.orderType) }}</el-descriptions-item>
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
