<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import {
  deleteOrder,
  fetchAllOrders,
  fetchDoneOrders,
  fetchInitiatedOrders,
  fetchOrders,
  fetchTodoOrders,
  submitOrder,
  withdrawOrder,
} from '@/api/orders'
import { useAuthStore } from '@/stores/auth'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { OrderHeaderView } from '@/types'

const props = withDefaults(
  defineProps<{ mode?: 'documents' | 'todo' | 'done' | 'initiated' | 'cc' | 'all'; orderType?: string }>(),
  { mode: 'documents' },
)

const router = useRouter()
const auth = useAuthStore()
const viewport = useViewportWidth()
const showExtra = computed(() => viewport.value >= 1200)

const loading = ref(false)
const rows = ref<OrderHeaderView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const status = ref('')
const selected = ref<OrderHeaderView[]>([])

const isDocuments = computed(() => props.mode === 'documents')
const isTodo = computed(() => props.mode === 'todo')
const isCc = computed(() => props.mode === 'cc')

const statusMeta: Record<string, { text: string; type: 'success' | 'info' | 'warning' | 'danger' }> = {
  DRAFT: { text: '暂存', type: 'info' },
  PENDING: { text: '审批中', type: 'warning' },
  APPROVED: { text: '已通过', type: 'success' },
  REJECTED: { text: '已驳回', type: 'danger' },
  WITHDRAWN: { text: '已撤回', type: 'info' },
}

function statusText(value: string): string {
  return statusMeta[value]?.text ?? value
}

function statusType(value: string): 'success' | 'info' | 'warning' | 'danger' {
  return statusMeta[value]?.type ?? 'info'
}

function formatDateTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function formatAmount(value?: number): string {
  return value == null ? '-' : value.toFixed(2)
}

function asOrder(row: unknown): OrderHeaderView {
  return row as OrderHeaderView
}

const canSubmit = computed(() =>
  selected.value.length > 0 && selected.value.every((row) => row.status === 'DRAFT'),
)

const canDelete = computed(
  () =>
    selected.value.length > 0 &&
    selected.value.every((row) => row.status === 'DRAFT' || row.status === 'WITHDRAWN'),
)

async function load() {
  if (isCc.value) {
    rows.value = []
    total.value = 0
    return
  }
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    const result = isTodo.value
      ? await fetchTodoOrders(params)
      : props.mode === 'done'
        ? await fetchDoneOrders(params)
        : props.mode === 'initiated'
          ? await fetchInitiatedOrders({
              ...params,
              status: status.value || undefined,
              orderType: props.orderType,
            })
          : props.mode === 'all'
            ? await fetchAllOrders({
                ...params,
                status: status.value || undefined,
                orderType: props.orderType,
              })
            : await fetchOrders({
                ...params,
                status: status.value || undefined,
                orderType: props.orderType,
              })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function openCreate() {
  const type = props.orderType === 'EXPENSE_REIMBURSEMENT' ? 'expense' : 'purchase'
  void router.push(`/orders/${type}/new`)
}

function openEdit(row: OrderHeaderView) {
  const type = row.orderType === 'EXPENSE_REIMBURSEMENT' ? 'expense' : 'purchase'
  void router.push({ path: `/orders/${type}/new`, query: { id: String(row.id) } })
}

async function submitSelected() {
  try {
    await ElMessageBox.confirm(`确定提交选中的 ${selected.value.length} 张单据吗？`, '提交确认', {
      type: 'warning',
      confirmButtonText: '提交',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  let failed = 0
  for (const row of selected.value) {
    try {
      await submitOrder(row.id)
    } catch {
      failed += 1
    }
  }
  if (failed > 0) {
    ElMessage.warning(`${failed} 张提交失败`)
  } else {
    ElMessage.success('已提交')
  }
  await load()
}

async function removeSelected() {
  try {
    await ElMessageBox.confirm(`确定删除选中的 ${selected.value.length} 张单据吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  let failed = 0
  for (const row of selected.value) {
    try {
      await deleteOrder(row.id)
    } catch {
      failed += 1
    }
  }
  if (failed > 0) {
    ElMessage.warning(`${failed} 张删除失败`)
  } else {
    ElMessage.success('已删除')
  }
  await load()
}

async function withdraw(row: OrderHeaderView) {
  try {
    await ElMessageBox.confirm(`确定撤回「${row.title}」吗？`, '撤回确认', {
      type: 'warning',
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await withdrawOrder(row.id)
    ElMessage.success('已撤回')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function search() {
  page.value = 1
  void load()
}

function onSelectionChange(value: OrderHeaderView[]) {
  selected.value = value
}

onMounted(() => {
  void load()
})

// 列表页在不同模式/单据类型间复用同一个组件，路由切换时重新加载
watch(
  () => [props.mode, props.orderType],
  () => {
    page.value = 1
    status.value = ''
    selected.value = []
    void load()
  },
)
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <el-select
        v-if="isDocuments || mode === 'initiated' || mode === 'all'"
        v-model="status"
        placeholder="全部状态"
        clearable
        style="width: 140px"
        @change="search"
      >
        <el-option label="暂存" value="DRAFT" />
        <el-option label="审批中" value="PENDING" />
        <el-option label="已通过" value="APPROVED" />
        <el-option label="已驳回" value="REJECTED" />
        <el-option label="已撤回" value="WITHDRAWN" />
      </el-select>
      <el-button :icon="Search" @click="search">刷新</el-button>
      <div class="spacer" />
      <template v-if="isDocuments">
        <el-button v-if="auth.hasPerm('approval:order:create')" type="primary" :icon="Plus" @click="openCreate">
          新增
        </el-button>
        <el-button :disabled="!canSubmit" @click="submitSelected">提交</el-button>
        <el-button type="danger" plain :disabled="!canDelete" @click="removeSelected">删除</el-button>
      </template>
    </div>

    <el-empty v-if="isCc" description="暂未启用抄送" />

    <template v-else>
      <el-table v-loading="loading" :data="rows" border @selection-change="onSelectionChange">
        <el-table-column v-if="isDocuments" type="selection" width="44" />
        <el-table-column prop="orderNo" label="单号" min-width="205" />
        <el-table-column prop="title" label="标题" min-width="180" />
        <el-table-column v-if="isTodo || mode === 'done' || mode === 'all'" prop="applicantName" label="申请人" min-width="110" />
        <el-table-column v-if="showExtra" prop="deptName" label="部门" min-width="110">
          <template #default="{ row }">{{ row.deptName || '-' }}</template>
        </el-table-column>
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">{{ formatAmount(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="showExtra" label="进度" width="100" align="center">
          <template #default="{ row }">
            {{ row.status === 'PENDING' ? `第 ${row.currentStep}/${row.totalSteps} 步` : '-' }}
          </template>
        </el-table-column>
        <el-table-column v-if="showExtra" label="提交时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/orders/${row.id}`)">详情</el-button>
            <el-button
              v-if="isDocuments && row.status === 'DRAFT'"
              link
              type="primary"
              @click="openEdit(asOrder(row))"
            >
              编辑
            </el-button>
            <el-button
              v-if="isDocuments && row.canWithdraw"
              link
              type="warning"
              @click="withdraw(asOrder(row))"
            >
              撤回
            </el-button>
            <el-button
              v-if="isTodo && row.canApprove"
              link
              type="success"
              @click="router.push(`/orders/${row.id}`)"
            >
              审核
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          :current-page="page"
          :page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="(value: number) => { page = value; load() }"
          @size-change="(value: number) => { size = value; page = 1; load() }"
        />
      </div>
    </template>
  </div>
</template>
