<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { createOrder, fetchMyOrders, fetchTodoOrders, withdrawOrder } from '@/api/orders'
import { useAuthStore } from '@/stores/auth'
import type { OrderCreatePayload, OrderHeaderView, OrderItemPayload } from '@/types'

const props = withDefaults(defineProps<{ mode?: 'mine' | 'todo'; orderType?: string }>(), { mode: 'mine' })

const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const rows = ref<OrderHeaderView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const status = ref('')

const dialogVisible = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<OrderCreatePayload>({
  title: '',
  orderType: props.orderType ?? 'PURCHASE',
  reason: '',
  items: [],
})

const rules: FormRules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
  orderType: [{ required: true, message: '请选择单据类型', trigger: 'change' }],
}

const isTodo = computed(() => props.mode === 'todo')
const orderType = computed(() => props.orderType)

const statusMeta: Record<string, { text: string; type: 'success' | 'info' | 'warning' | 'danger' }> = {
  PENDING: { text: '审批中', type: 'warning' },
  APPROVED: { text: '已通过', type: 'success' },
  REJECTED: { text: '已驳回', type: 'danger' },
  WITHDRAWN: { text: '已撤回', type: 'info' },
}

const orderTypeOptions = [
  { value: 'PURCHASE', label: '采购申请' },
  { value: 'EXPENSE_REIMBURSEMENT', label: '费用报销' },
]

const totalAmount = computed(() =>
  (form.items ?? []).reduce((sum, item) => sum + (item.quantity || 0) * (item.unitPrice || 0), 0),
)

function statusText(value: string): string {
  return statusMeta[value]?.text ?? value
}

function statusType(value: string): 'success' | 'info' | 'warning' | 'danger' {
  return statusMeta[value]?.type ?? 'info'
}

function orderTypeText(value: string): string {
  return orderTypeOptions.find((item) => item.value === value)?.label ?? value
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

function itemAmount(item: OrderItemPayload): number {
  return (item.quantity || 0) * (item.unitPrice || 0)
}

function asItem(row: unknown): OrderItemPayload {
  return row as OrderItemPayload
}

function addItem() {
  if (!form.items) {
    form.items = []
  }
  form.items.push({ itemName: '', description: '', quantity: 1, unitPrice: 0 })
}

function removeItem(index: number) {
  form.items?.splice(index, 1)
}

async function load() {
  loading.value = true
  try {
    const result = isTodo.value
      ? await fetchTodoOrders({ page: page.value, size: size.value })
      : await fetchMyOrders({
          page: page.value,
          size: size.value,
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
  form.title = ''
  form.orderType = props.orderType ?? 'PURCHASE'
  form.reason = ''
  form.items = [{ itemName: '', description: '', quantity: 1, unitPrice: 0 }]
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

async function save() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  const items = (form.items ?? []).filter((item) => item.itemName.trim().length > 0)
  if (items.length === 0) {
    ElMessage.warning('请至少填写一条明细')
    return
  }
  saving.value = true
  try {
    const id = await createOrder({
      title: form.title,
      orderType: props.orderType ?? form.orderType,
      reason: form.reason || undefined,
      items: items.map((item) => ({
        itemName: item.itemName,
        description: item.description || undefined,
        quantity: item.quantity,
        unitPrice: item.unitPrice,
      })),
    })
    ElMessage.success('已提交')
    dialogVisible.value = false
    await load()
    void router.push(`/orders/${id}`)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function withdraw(row: OrderHeaderView) {
  try {
    await ElMessageBox.confirm(`确定撤回「${row.title}」吗？撤回后不可继续审批。`, '撤回确认', {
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

function onPageChange(value: number) {
  page.value = value
  void load()
}

function onSizeChange(value: number) {
  size.value = value
  page.value = 1
  void load()
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <el-select
        v-if="!isTodo"
        v-model="status"
        placeholder="全部状态"
        clearable
        style="width: 140px"
        @change="search"
      >
        <el-option label="审批中" value="PENDING" />
        <el-option label="已通过" value="APPROVED" />
        <el-option label="已驳回" value="REJECTED" />
        <el-option label="已撤回" value="WITHDRAWN" />
      </el-select>
      <el-button :icon="Search" @click="search">刷新</el-button>
      <div class="spacer" />
      <el-button
        v-if="!isTodo && auth.hasPerm('order:create')"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新建申请
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="orderNo" label="单号" min-width="205" />
      <el-table-column prop="title" label="标题" min-width="180" />
      <el-table-column v-if="isTodo" prop="applicantName" label="申请人" min-width="110" />
      <el-table-column prop="deptName" label="部门" min-width="110">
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
      <el-table-column label="进度" width="100" align="center">
        <template #default="{ row }">
          {{ row.status === 'PENDING' ? `第 ${row.currentStep}/${row.totalSteps} 步` : '-' }}
        </template>
      </el-table-column>
      <el-table-column label="提交时间" width="170">
        <template #default="{ row }">{{ formatDateTime(row.submittedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="router.push(`/orders/${row.id}`)">详情</el-button>
          <el-button v-if="row.canWithdraw" link type="warning" @click="withdraw(asOrder(row))">
            撤回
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
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog v-model="dialogVisible" title="新建申请" width="620px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" maxlength="200" />
        </el-form-item>
        <el-form-item v-if="!orderType" label="类型" prop="orderType">
          <el-select v-model="form.orderType" style="width: 100%">
            <el-option
              v-for="item in orderTypeOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.reason" type="textarea" :rows="3" maxlength="2000" show-word-limit />
        </el-form-item>
        <el-form-item label="明细">
          <div class="line-editor">
            <el-table :data="form.items ?? []" border size="small">
              <el-table-column label="项目" min-width="140">
                <template #default="{ row }">
                  <el-input v-model="row.itemName" placeholder="如 服务器" />
                </template>
              </el-table-column>
              <el-table-column label="数量" width="110">
                <template #default="{ row }">
                  <el-input-number v-model="row.quantity" :min="0.0001" :precision="2" :controls="false" style="width: 100%" />
                </template>
              </el-table-column>
              <el-table-column label="单价" width="130">
                <template #default="{ row }">
                  <el-input-number v-model="row.unitPrice" :min="0" :precision="2" :controls="false" style="width: 100%" />
                </template>
              </el-table-column>
              <el-table-column label="小计" width="110" align="right">
                <template #default="{ row }">{{ itemAmount(asItem(row)).toFixed(2) }}</template>
              </el-table-column>
              <el-table-column label="" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" @click="removeItem($index)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="line-footer">
              <el-button size="small" @click="addItem">添加明细</el-button>
              <span class="muted">合计：{{ totalAmount.toFixed(2) }}</span>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">提交</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.line-editor {
  width: 100%;
}

.line-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}
</style>
