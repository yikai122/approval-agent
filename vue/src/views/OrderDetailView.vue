<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft } from '@element-plus/icons-vue'
import { approveOrder, fetchOrder, rejectOrder, withdrawOrder } from '@/api/orders'
import { fetchBudgets } from '@/api/reference'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { OrderHeaderView, RefBudgetView } from '@/types'

const route = useRoute()
const router = useRouter()
const viewport = useViewportWidth()
const showExtra = computed(() => viewport.value >= 1400)

const loading = ref(false)
const saving = ref(false)
const order = ref<OrderHeaderView | null>(null)
const budgets = ref<RefBudgetView[]>([])

const paymentMethodLabels: Record<string, string> = {
  TRANSFER: '转账',
  MONTHLY: '月结',
  PREPAY: '预付',
  CHECK: '支票',
  CASH: '现金',
  OTHER: '其他',
}
const urgencyLabels: Record<string, string> = {
  LOW: '低',
  NORMAL: '普通',
  HIGH: '高',
  URGENT: '加急',
}
const purchaseModeLabels: Record<string, string> = {
  DIRECT: '直接采购',
  INQUIRY: '询价',
  TENDER: '招标',
  FRAMEWORK: '框架协议',
}
const expenseCategoryLabels: Record<string, string> = {
  TRAVEL: '差旅',
  OFFICE: '办公',
  ENTERTAIN: '业务招待',
  TRANSPORT: '交通',
  OTHER: '其他',
}
const reimbursementTypeLabels: Record<string, string> = {
  PUBLIC: '对公',
  PRIVATE: '对私',
}

function labelOf(labels: Record<string, string>, value?: string): string {
  if (!value) {
    return '-'
  }
  return labels[value] ?? value
}

function money(value?: number): string {
  return value == null ? '-' : Number(value).toFixed(2)
}

const budgetLabel = computed(() => {
  if (!order.value?.budgetId) {
    return '-'
  }
  const budget = budgets.value.find((item) => item.id === order.value?.budgetId)
  return budget
    ? `${budget.periodCode}（总额 ${budget.totalAmount}，已用 ${budget.usedAmount}）`
    : `#${order.value.budgetId}`
})

const isExpense = computed(() => order.value?.orderType === 'EXPENSE_REIMBURSEMENT')

const id = computed(() => Number(route.params.id))

const statusMeta: Record<string, { text: string; type: 'success' | 'info' | 'warning' | 'danger' }> = {
  PENDING: { text: '审批中', type: 'warning' },
  APPROVED: { text: '已通过', type: 'success' },
  REJECTED: { text: '已驳回', type: 'danger' },
  WITHDRAWN: { text: '已撤回', type: 'info' },
}

const taskMeta: Record<string, { text: string; type: 'success' | 'info' | 'warning' | 'danger' }> = {
  PENDING: { text: '待处理', type: 'warning' },
  APPROVED: { text: '已通过', type: 'success' },
  REJECTED: { text: '已驳回', type: 'danger' },
  SKIPPED: { text: '已跳过', type: 'info' },
}

function statusText(value?: string): string {
  return value ? statusMeta[value]?.text ?? value : '-'
}

function statusType(value?: string): 'success' | 'info' | 'warning' | 'danger' {
  return value ? statusMeta[value]?.type ?? 'info' : 'info'
}

function taskText(value: string): string {
  return taskMeta[value]?.text ?? value
}

function taskType(value: string): 'success' | 'info' | 'warning' | 'danger' {
  return taskMeta[value]?.type ?? 'info'
}

function formatDateTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function orderTypeText(value?: string): string {
  if (value === 'PURCHASE') {
    return '采购申请'
  }
  if (value === 'EXPENSE_REIMBURSEMENT') {
    return '费用报销'
  }
  return value || '-'
}

async function load() {
  loading.value = true
  try {
    order.value = await fetchOrder(id.value)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadBudgets() {
  try {
    budgets.value = await fetchBudgets()
  } catch {
    budgets.value = []
  }
}

async function approve() {
  if (!order.value) {
    return
  }
  let text = ''
  try {
    const result = await ElMessageBox.prompt('通过意见（可留空）', '审批通过', {
      confirmButtonText: '通过',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '可填写审批意见',
    })
    text = result.value ?? ''
  } catch {
    return
  }
  saving.value = true
  try {
    await approveOrder(order.value.id, text || undefined)
    ElMessage.success('已通过')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function reject() {
  if (!order.value) {
    return
  }
  let text = ''
  try {
    const result = await ElMessageBox.prompt('请填写驳回原因（必填）', '审批驳回', {
      confirmButtonText: '驳回',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPattern: /\S+/,
      inputErrorMessage: '驳回必须填写意见',
    })
    text = result.value ?? ''
  } catch {
    return
  }
  saving.value = true
  try {
    await rejectOrder(order.value.id, text)
    ElMessage.success('已驳回')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function withdraw() {
  if (!order.value) {
    return
  }
  try {
    await ElMessageBox.confirm('确定撤回该申请吗？撤回后不可继续审批。', '撤回确认', {
      type: 'warning',
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  saving.value = true
  try {
    await withdrawOrder(order.value.id)
    ElMessage.success('已撤回')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void load()
  void loadBudgets()
})
</script>

<template>
  <div v-loading="loading" class="order-detail">
    <div class="detail-head">
      <el-button link :icon="ArrowLeft" @click="router.back()">返回</el-button>
      <h2>{{ order?.title || '单据详情' }}</h2>
      <el-tag v-if="order" :type="statusType(order.status)" size="small">
        {{ statusText(order.status) }}
      </el-tag>
      <div class="spacer" />
      <template v-if="order">
        <el-button v-if="order.canApprove" type="primary" :loading="saving" @click="approve">
          通过
        </el-button>
        <el-button v-if="order.canApprove" type="danger" plain :loading="saving" @click="reject">
          驳回
        </el-button>
        <el-button v-if="order.canWithdraw" type="warning" plain :loading="saving" @click="withdraw">
          撤回
        </el-button>
      </template>
    </div>

    <el-card v-if="order" shadow="never" class="block">
      <template #header>
        <span>单据信息</span>
      </template>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="单号">{{ order.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="类型">{{ orderTypeText(order.orderType) }}</el-descriptions-item>
        <el-descriptions-item label="申请人">{{ order.applicantName }}</el-descriptions-item>
        <el-descriptions-item label="部门">{{ order.deptName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="不含税金额">{{ money(order.amountExTax) }}</el-descriptions-item>
        <el-descriptions-item label="税额">{{ money(order.taxAmount) }}</el-descriptions-item>
        <el-descriptions-item label="价税合计">{{ money(order.totalAmount) }}</el-descriptions-item>
        <el-descriptions-item label="紧急程度">{{ labelOf(urgencyLabels, order.urgency) }}</el-descriptions-item>
        <el-descriptions-item label="进度">
          第 {{ order.currentStep }}/{{ order.totalSteps }} 步
          <span v-if="order.currentApproverName" class="muted">
            （当前：{{ order.currentApproverName }}）
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="提交时间">{{ formatDateTime(order.submittedAt) }}</el-descriptions-item>
        <el-descriptions-item label="结束时间">{{ formatDateTime(order.finishedAt) }}</el-descriptions-item>
        <el-descriptions-item label="说明">{{ order.reason || '-' }}</el-descriptions-item>
        <el-descriptions-item label="发票号">{{ order.invoiceNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="发票日期">{{ order.invoiceDate || '-' }}</el-descriptions-item>
        <el-descriptions-item label="付款方式">{{ labelOf(paymentMethodLabels, order.paymentMethod) }}</el-descriptions-item>
        <el-descriptions-item label="预算">{{ budgetLabel }}</el-descriptions-item>
        <el-descriptions-item label="成本中心">{{ order.costCenter || '-' }}</el-descriptions-item>
        <el-descriptions-item label="项目号">{{ order.projectCode || '-' }}</el-descriptions-item>
        <el-descriptions-item label="关联单号">{{ order.relatedOrderNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="附件数量">{{ order.attachmentCount ?? 0 }}</el-descriptions-item>
        <template v-if="!isExpense">
          <el-descriptions-item label="供应商">{{ order.vendorName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="采购方式">{{ labelOf(purchaseModeLabels, order.purchaseMode) }}</el-descriptions-item>
          <el-descriptions-item label="期望到货">{{ order.expectArrivalDate || '-' }}</el-descriptions-item>
          <el-descriptions-item label="合同号">{{ order.contractNo || '-' }}</el-descriptions-item>
          <el-descriptions-item label="付款账期">{{ order.paymentTerms || '-' }}</el-descriptions-item>
        </template>
        <template v-else>
          <el-descriptions-item label="费用类别">{{ labelOf(expenseCategoryLabels, order.expenseCategory) }}</el-descriptions-item>
          <el-descriptions-item label="费用日期">{{ order.expenseDate || '-' }}</el-descriptions-item>
          <el-descriptions-item label="收款人">{{ order.payeeName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="收款账号">{{ order.payeeAccount || '-' }}</el-descriptions-item>
          <el-descriptions-item label="报销类型">{{ labelOf(reimbursementTypeLabels, order.reimbursementType) }}</el-descriptions-item>
          <el-descriptions-item label="借款冲销">{{ money(order.loanOffsetAmount) }}</el-descriptions-item>
        </template>
      </el-descriptions>
    </el-card>

    <el-card v-if="order && order.items.length" shadow="never" class="block">
      <template #header>
        <span>明细</span>
      </template>
      <el-table :data="order.items" border size="small">
        <el-table-column prop="seqNo" label="#" width="60" align="center" />
        <el-table-column prop="itemName" label="项目" min-width="160">
          <template #default="{ row }">
            {{ row.itemName }}
            <div v-if="row.description" class="muted">{{ row.description }}</div>
          </template>
        </el-table-column>
        <el-table-column v-if="showExtra" prop="spec" label="规格" width="140">
          <template #default="{ row }">{{ row.spec || '-' }}</template>
        </el-table-column>
        <el-table-column prop="unit" label="单位" width="90">
          <template #default="{ row }">{{ row.unit || '-' }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="100" align="right" />
        <el-table-column label="单价(不含税)" width="130" align="right">
          <template #default="{ row }">{{ row.unitPrice.toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="税率" width="90" align="right">
          <template #default="{ row }">
            {{ row.taxRate == null ? '-' : `${(row.taxRate * 100).toFixed(0)}%` }}
          </template>
        </el-table-column>
        <el-table-column label="不含税" width="120" align="right">
          <template #default="{ row }">{{ money(row.amountExTax) }}</template>
        </el-table-column>
        <el-table-column label="税额" width="110" align="right">
          <template #default="{ row }">{{ money(row.taxAmount) }}</template>
        </el-table-column>
        <el-table-column label="价税合计" width="130" align="right">
          <template #default="{ row }">{{ row.amount.toFixed(2) }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card v-if="order" shadow="never" class="block">
      <template #header>
        <span>审批记录</span>
      </template>
      <el-timeline>
        <el-timeline-item
          v-for="task in order.tasks"
          :key="task.stepNo"
          :timestamp="formatDateTime(task.decidedAt)"
          :type="taskType(task.status)"
        >
          <div class="step-line">
            <strong>第 {{ task.stepNo }} 步 · {{ task.nodeName }}</strong>
            <span class="muted">{{ task.assigneeName }}</span>
            <el-tag :type="taskType(task.status)" size="small">{{ taskText(task.status) }}</el-tag>
          </div>
          <div v-if="task.comment" class="step-comment">{{ task.comment }}</div>
        </el-timeline-item>
      </el-timeline>
    </el-card>
  </div>
</template>

<style scoped>
.order-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.detail-head h2 {
  margin: 0;
  font-size: 18px;
}

.block {
  margin: 0;
}

.step-line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.step-comment {
  margin-top: 6px;
  color: #606266;
  font-size: 13px;
  white-space: pre-wrap;
}
</style>
