<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Delete, Plus } from '@element-plus/icons-vue'
import { createDraft, fetchOrder, submitOrder, updateDraft } from '@/api/orders'
import { fetchBudgets, fetchVendors } from '@/api/reference'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type {
  OrderCreatePayload,
  OrderHeaderView,
  OrderItemPayload,
  RefBudgetView,
  RefVendorView,
} from '@/types'

interface ItemRow {
  key: number
  itemName: string
  description: string
  quantity: number
  unitPrice: number
  unit: string
  spec: string
  categoryCode: string
  materialCode: string
  taxRate: number
  discountAmount: number
  assetFlag: boolean
  expenseDate: string
}

const route = useRoute()
const router = useRouter()
const viewport = useViewportWidth()
const showExtra = computed(() => viewport.value >= 1400)

const isExpense = computed(() => route.path.startsWith('/orders/expense'))
const orderType = computed(() => (isExpense.value ? 'EXPENSE_REIMBURSEMENT' : 'PURCHASE'))
const listPath = computed(() => (isExpense.value ? '/orders/expense' : '/orders/purchase'))
const typeName = computed(() => (isExpense.value ? '费用报销单' : '采购申请单'))

const paymentMethodOptions = [
  { value: 'TRANSFER', label: '转账' },
  { value: 'MONTHLY', label: '月结' },
  { value: 'PREPAY', label: '预付' },
  { value: 'CHECK', label: '支票' },
  { value: 'CASH', label: '现金' },
  { value: 'OTHER', label: '其他' },
]
const urgencyOptions = [
  { value: 'LOW', label: '低' },
  { value: 'NORMAL', label: '普通' },
  { value: 'HIGH', label: '高' },
  { value: 'URGENT', label: '加急' },
]
const purchaseModeOptions = [
  { value: 'DIRECT', label: '直接采购' },
  { value: 'INQUIRY', label: '询价' },
  { value: 'TENDER', label: '招标' },
  { value: 'FRAMEWORK', label: '框架协议' },
]
const expenseCategoryOptions = [
  { value: 'TRAVEL', label: '差旅' },
  { value: 'OFFICE', label: '办公' },
  { value: 'ENTERTAIN', label: '业务招待' },
  { value: 'TRANSPORT', label: '交通' },
  { value: 'OTHER', label: '其他' },
]
const reimbursementTypeOptions = [
  { value: 'PUBLIC', label: '对公' },
  { value: 'PRIVATE', label: '对私' },
]

const loading = ref(false)
const saving = ref<'draft' | 'save' | 'submit' | null>(null)
const editingId = ref<number | null>(null)

const vendors = ref<RefVendorView[]>([])
const budgets = ref<RefBudgetView[]>([])
/** 库里已保存的收款账号只以脱敏值回显；留空提交时后端保留原值。 */
const savedPayeeAccountHint = ref('')

const form = reactive({
  title: '',
  reason: '',
  // 通用
  invoiceNo: '',
  invoiceDate: '',
  paymentMethod: '',
  urgency: 'NORMAL',
  budgetId: undefined as number | undefined,
  costCenter: '',
  projectCode: '',
  relatedOrderNo: '',
  attachmentCount: 0,
  // 采购
  vendorId: undefined as number | undefined,
  purchaseMode: '',
  expectArrivalDate: '',
  contractNo: '',
  paymentTerms: '',
  // 报销
  expenseCategory: '',
  expenseDate: '',
  payeeName: '',
  payeeAccount: '',
  reimbursementType: '',
  loanOffsetAmount: 0,
})

const items = ref<ItemRow[]>([])

let rowSeed = 0

function newRow(): ItemRow {
  rowSeed += 1
  return {
    key: rowSeed,
    itemName: '',
    description: '',
    quantity: 1,
    unitPrice: 0,
    unit: isExpense.value ? '' : '台',
    spec: '',
    categoryCode: '',
    materialCode: '',
    taxRate: 0,
    discountAmount: 0,
    assetFlag: false,
    expenseDate: '',
  }
}

function addRow() {
  items.value.push(newRow())
}

function removeRow(index: number) {
  items.value.splice(index, 1)
  if (items.value.length === 0) {
    items.value.push(newRow())
  }
}

function round2(value: number): number {
  return Number(value.toFixed(2))
}

/** 单价为不含税价：不含税金额 = 数量 × 单价 - 折扣。 */
function rowExTax(row: ItemRow): number {
  return round2(row.quantity * row.unitPrice - row.discountAmount)
}

/** 税额 = 不含税金额 × 税率。 */
function rowTax(row: ItemRow): number {
  return round2(rowExTax(row) * row.taxRate)
}

/** 价税合计 = 不含税 + 税额（与后端口径一致）。 */
function rowAmount(row: ItemRow): number {
  return round2(rowExTax(row) + rowTax(row))
}

const totalExTax = computed(() => items.value.reduce((sum, row) => sum + rowExTax(row), 0).toFixed(2))
const totalTax = computed(() => items.value.reduce((sum, row) => sum + rowTax(row), 0).toFixed(2))
const totalAmount = computed(() => items.value.reduce((sum, row) => sum + rowAmount(row), 0).toFixed(2))

function asItem(row: unknown): ItemRow {
  return row as ItemRow
}

function fillForm(order: OrderHeaderView) {
  form.title = order.title ?? ''
  form.reason = order.reason ?? ''
  form.invoiceNo = order.invoiceNo ?? ''
  form.invoiceDate = order.invoiceDate ?? ''
  form.paymentMethod = order.paymentMethod ?? ''
  form.urgency = order.urgency ?? 'NORMAL'
  form.budgetId = order.budgetId ?? undefined
  form.costCenter = order.costCenter ?? ''
  form.projectCode = order.projectCode ?? ''
  form.relatedOrderNo = order.relatedOrderNo ?? ''
  form.attachmentCount = order.attachmentCount ?? 0

  form.vendorId = order.vendorId ?? undefined
  form.purchaseMode = order.purchaseMode ?? ''
  form.expectArrivalDate = order.expectArrivalDate ?? ''
  form.contractNo = order.contractNo ?? ''
  form.paymentTerms = order.paymentTerms ?? ''

  form.expenseCategory = order.expenseCategory ?? ''
  form.expenseDate = order.expenseDate ?? ''
  form.payeeName = order.payeeName ?? ''
  form.payeeAccount = ''
  savedPayeeAccountHint.value = order.payeeAccount ? `已保存 ${order.payeeAccount}，留空则保持不变` : ''
  form.reimbursementType = order.reimbursementType ?? ''
  form.loanOffsetAmount = Number(order.loanOffsetAmount ?? 0)

  items.value = order.items.map((item) => {
    rowSeed += 1
    return {
      key: rowSeed,
      itemName: item.itemName,
      description: item.description ?? '',
      quantity: Number(item.quantity),
      unitPrice: Number(item.unitPrice),
      unit: item.unit ?? '',
      spec: item.spec ?? '',
      categoryCode: item.categoryCode ?? '',
      materialCode: item.materialCode ?? '',
      taxRate: Number(item.taxRate ?? 0),
      discountAmount: Number(item.discountAmount ?? 0),
      assetFlag: Boolean(item.assetFlag),
      expenseDate: item.expenseDate ?? '',
    }
  })
  if (items.value.length === 0) {
    items.value.push(newRow())
  }
}

function collectItems(requireComplete: boolean): OrderItemPayload[] | null {
  const rows = items.value.filter(
    (row) => row.itemName.trim() || row.description.trim() || row.unitPrice > 0,
  )
  const usable = rows.filter((row) => row.itemName.trim())
  if (usable.length === 0) {
    ElMessage.warning('请至少填写一条明细')
    return null
  }
  if (requireComplete) {
    for (const row of usable) {
      if (!Number.isFinite(row.quantity) || row.quantity <= 0) {
        ElMessage.warning(`「${row.itemName}」的数量必须大于 0`)
        return null
      }
      if (!Number.isFinite(row.unitPrice) || row.unitPrice < 0) {
        ElMessage.warning(`「${row.itemName}」的单价不能为负数`)
        return null
      }
      if (!isExpense.value && !row.unit.trim()) {
        ElMessage.warning(`「${row.itemName}」请填写计量单位`)
        return null
      }
      if (row.taxRate < 0 || row.taxRate >= 1) {
        ElMessage.warning(`「${row.itemName}」的税率必须在 0 到 1 之间`)
        return null
      }
      if (row.discountAmount > round2(row.quantity * row.unitPrice)) {
        ElMessage.warning(`「${row.itemName}」的折扣金额不能大于金额`)
        return null
      }
    }
  }
  return usable.map((row) => ({
    itemName: row.itemName.trim(),
    description: row.description.trim() || undefined,
    quantity: row.quantity,
    unitPrice: row.unitPrice,
    unit: row.unit.trim() || undefined,
    spec: row.spec.trim() || undefined,
    categoryCode: row.categoryCode.trim() || undefined,
    materialCode: row.materialCode.trim() || undefined,
    taxRate: row.taxRate || undefined,
    discountAmount: row.discountAmount || undefined,
    assetFlag: row.assetFlag || undefined,
    expenseDate: row.expenseDate || undefined,
  }))
}

function buildPayload(requireComplete: boolean): OrderCreatePayload | null {
  if (!form.title.trim()) {
    ElMessage.warning('请输入标题')
    return null
  }
  if (requireComplete) {
    if (!isExpense.value) {
      if (!form.expectArrivalDate) {
        ElMessage.warning('请填写期望到货日期')
        return null
      }
    } else {
      if (!form.expenseCategory) {
        ElMessage.warning('请选择费用类别')
        return null
      }
      if (!form.expenseDate) {
        ElMessage.warning('请填写费用发生日期')
        return null
      }
      if (!form.payeeName.trim()) {
        ElMessage.warning('请填写收款人')
        return null
      }
    }
  }
  const payloadItems = collectItems(requireComplete)
  if (!payloadItems) {
    return null
  }
  return {
    title: form.title.trim(),
    orderType: orderType.value,
    reason: form.reason.trim() || undefined,
    invoiceNo: form.invoiceNo.trim() || undefined,
    invoiceDate: form.invoiceDate || undefined,
    paymentMethod: form.paymentMethod || undefined,
    urgency: form.urgency || undefined,
    budgetId: form.budgetId,
    costCenter: form.costCenter.trim() || undefined,
    projectCode: form.projectCode.trim() || undefined,
    relatedOrderNo: form.relatedOrderNo.trim() || undefined,
    attachmentCount: form.attachmentCount || undefined,
    vendorId: isExpense.value ? undefined : form.vendorId,
    purchaseMode: isExpense.value ? undefined : form.purchaseMode || undefined,
    expectArrivalDate: isExpense.value ? undefined : form.expectArrivalDate || undefined,
    contractNo: isExpense.value ? undefined : form.contractNo.trim() || undefined,
    paymentTerms: isExpense.value ? undefined : form.paymentTerms.trim() || undefined,
    expenseCategory: isExpense.value ? form.expenseCategory || undefined : undefined,
    expenseDate: isExpense.value ? form.expenseDate || undefined : undefined,
    payeeName: isExpense.value ? form.payeeName.trim() || undefined : undefined,
    payeeAccount: isExpense.value ? form.payeeAccount.trim() || undefined : undefined,
    reimbursementType: isExpense.value ? form.reimbursementType || undefined : undefined,
    loanOffsetAmount: isExpense.value && form.loanOffsetAmount ? form.loanOffsetAmount : undefined,
    items: payloadItems,
  }
}

async function persist(payload: OrderCreatePayload): Promise<number> {
  if (editingId.value) {
    await updateDraft(editingId.value, payload)
    return editingId.value
  }
  const id = await createDraft(payload)
  editingId.value = id
  await router.replace({ path: route.path, query: { ...route.query, id: String(id) } })
  return id
}

async function saveDraft(closeAfter: boolean) {
  if (saving.value) {
    return
  }
  const payload = buildPayload(false)
  if (!payload) {
    return
  }
  saving.value = closeAfter ? 'draft' : 'save'
  try {
    await persist(payload)
    ElMessage.success('草稿已保存')
    if (closeAfter) {
      await router.push(listPath.value)
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = null
  }
}

async function handleSubmit() {
  if (saving.value) {
    return
  }
  const payload = buildPayload(true)
  if (!payload) {
    return
  }
  try {
    await ElMessageBox.confirm('提交后将进入审批流程，且不能直接修改，确定提交吗？', '提交确认', {
      type: 'warning',
      confirmButtonText: '提交',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  saving.value = 'submit'
  try {
    const id = await persist(payload)
    await submitOrder(id)
    ElMessage.success('已提交，等待审批')
    await router.push(listPath.value)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = null
  }
}

function goBack() {
  void router.push(listPath.value)
}

async function loadReference() {
  try {
    const [vendorList, budgetList] = await Promise.all([fetchVendors(), fetchBudgets()])
    vendors.value = vendorList
    budgets.value = budgetList
  } catch {
    // 参考数据为空或未授权时不影响建单
    vendors.value = []
    budgets.value = []
  }
}

async function loadDraft() {
  const queryId = Number(route.query.id)
  if (!Number.isFinite(queryId) || queryId <= 0) {
    items.value = [newRow()]
    return
  }
  loading.value = true
  try {
    const order = await fetchOrder(queryId)
    if (order.orderType !== orderType.value) {
      await router.replace(`/orders/${order.id}`)
      return
    }
    if (order.status !== 'DRAFT') {
      ElMessage.warning('只有暂存单据可以编辑')
      await router.replace(`/orders/${order.id}`)
      return
    }
    editingId.value = order.id
    fillForm(order)
  } catch (error) {
    ElMessage.error((error as Error).message)
    await router.replace(listPath.value)
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadReference()
  void loadDraft()
})
</script>

<template>
  <div v-loading="loading" class="page-card order-edit">
    <div class="edit-head">
      <el-button link :icon="ArrowLeft" @click="goBack">返回</el-button>
      <h2>{{ editingId ? `编辑${typeName}` : `新增${typeName}` }}</h2>
      <span class="muted">草稿可反复保存，提交后进入审批流程</span>
    </div>

    <el-form label-width="96px" class="edit-form">
      <el-row :gutter="16">
        <el-col :xs="24" :lg="12">
          <el-form-item label="标题" required>
            <el-input v-model="form.title" maxlength="200" placeholder="请输入单据标题" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="12">
          <el-form-item label="紧急程度">
            <el-select v-model="form.urgency" class="full" placeholder="普通">
              <el-option
                v-for="option in urgencyOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="说明">
        <el-input
          v-model="form.reason"
          type="textarea"
          :rows="2"
          maxlength="2000"
          show-word-limit
          placeholder="请输入申请说明"
        />
      </el-form-item>
    </el-form>

    <div class="section-title">通用信息</div>
    <el-form label-width="96px" class="edit-form">
      <el-row :gutter="16">
        <el-col :xs="24" :lg="8">
          <el-form-item label="发票号">
            <el-input v-model="form.invoiceNo" maxlength="64" placeholder="可留空" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="发票日期">
            <el-date-picker v-model="form.invoiceDate" type="date" value-format="YYYY-MM-DD" class="full" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="付款方式">
            <el-select v-model="form.paymentMethod" clearable class="full" placeholder="可留空">
              <el-option
                v-for="option in paymentMethodOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="预算">
            <el-select
              v-model="form.budgetId"
              clearable
              filterable
              class="full"
              placeholder="可留空"
              no-data-text="暂无预算参考数据"
            >
              <el-option
                v-for="budget in budgets"
                :key="budget.id"
                :label="`${budget.periodCode} 预算 ${budget.totalAmount}（已用 ${budget.usedAmount}）`"
                :value="budget.id"
              />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="成本中心">
            <el-input v-model="form.costCenter" maxlength="64" placeholder="可留空" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="项目号">
            <el-input v-model="form.projectCode" maxlength="64" placeholder="可留空" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="关联单号">
            <el-input v-model="form.relatedOrderNo" maxlength="64" placeholder="合同号/借款单号" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-form-item label="附件数量">
            <el-input-number v-model="form.attachmentCount" :min="0" :step="1" controls-position="right" class="full" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <template v-if="!isExpense">
      <div class="section-title">采购信息</div>
      <el-form label-width="96px" class="edit-form">
        <el-row :gutter="16">
          <el-col :xs="24" :lg="8">
            <el-form-item label="供应商">
              <el-select
                v-model="form.vendorId"
                clearable
                filterable
                class="full"
                placeholder="可留空"
                no-data-text="暂无供应商参考数据"
              >
                <el-option
                  v-for="vendor in vendors"
                  :key="vendor.id"
                  :label="`${vendor.name}（${vendor.vendorCode}）`"
                  :value="vendor.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="采购方式">
              <el-select v-model="form.purchaseMode" clearable class="full" placeholder="可留空">
                <el-option
                  v-for="option in purchaseModeOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="期望到货" required>
              <el-date-picker
                v-model="form.expectArrivalDate"
                type="date"
                value-format="YYYY-MM-DD"
                class="full"
                placeholder="提交必填"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="合同号">
              <el-input v-model="form.contractNo" maxlength="64" placeholder="可留空" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="付款账期">
              <el-input v-model="form.paymentTerms" maxlength="64" placeholder="如：月结30天" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </template>

    <template v-else>
      <div class="section-title">报销信息</div>
      <el-form label-width="96px" class="edit-form">
        <el-row :gutter="16">
          <el-col :xs="24" :lg="8">
            <el-form-item label="费用类别" required>
              <el-select v-model="form.expenseCategory" class="full" placeholder="请选择">
                <el-option
                  v-for="option in expenseCategoryOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="费用日期" required>
              <el-date-picker
                v-model="form.expenseDate"
                type="date"
                value-format="YYYY-MM-DD"
                class="full"
                placeholder="费用发生日期"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="报销类型">
              <el-select v-model="form.reimbursementType" clearable class="full" placeholder="可留空">
                <el-option
                  v-for="option in reimbursementTypeOptions"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="收款人" required>
              <el-input v-model="form.payeeName" maxlength="64" placeholder="收款人姓名" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="收款账号">
              <el-input
                v-model="form.payeeAccount"
                maxlength="64"
                :placeholder="savedPayeeAccountHint || '可留空，展示时脱敏'"
              />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :lg="8">
            <el-form-item label="借款冲销">
              <el-input-number
                v-model="form.loanOffsetAmount"
                :min="0"
                :step="100"
                :precision="2"
                controls-position="right"
                class="full"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </template>

    <div class="items-head">
      <span class="items-title">明细</span>
      <span class="muted">单价为不含税价，税额按税率自动计算</span>
      <div class="spacer" />
      <span class="muted">
        不含税：{{ totalExTax }} ｜ 税额：{{ totalTax }} ｜ 价税合计：{{ totalAmount }}
      </span>
      <el-button :icon="Plus" size="small" @click="addRow">添加明细</el-button>
    </div>

    <el-table :data="items" border size="small" class="items-table">
      <el-table-column label="#" width="50" align="center">
        <template #default="{ $index }">{{ $index + 1 }}</template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="160">
        <template #default="{ row }">
          <el-input v-model="row.itemName" maxlength="200" placeholder="必填" />
        </template>
      </el-table-column>
      <el-table-column v-if="showExtra" label="规格" min-width="140">
        <template #default="{ row }">
          <el-input v-model="row.spec" maxlength="255" placeholder="可留空" />
        </template>
      </el-table-column>
      <el-table-column label="单位" width="96">
        <template #default="{ row }">
          <el-input v-model="row.unit" maxlength="16" :placeholder="isExpense ? '可留空' : '必填'" />
        </template>
      </el-table-column>
      <el-table-column v-if="showExtra" label="类目/科目" min-width="120">
        <template #default="{ row }">
          <el-input v-model="row.categoryCode" maxlength="64" placeholder="可留空" />
        </template>
      </el-table-column>
      <el-table-column label="数量" width="120">
        <template #default="{ row }">
          <el-input-number v-model="row.quantity" :min="0" :step="1" controls-position="right" />
        </template>
      </el-table-column>
      <el-table-column label="单价(不含税)" width="140">
        <template #default="{ row }">
          <el-input-number
            v-model="row.unitPrice"
            :min="0"
            :step="1"
            :precision="2"
            controls-position="right"
          />
        </template>
      </el-table-column>
      <el-table-column v-if="showExtra" label="折扣" width="120">
        <template #default="{ row }">
          <el-input-number
            v-model="row.discountAmount"
            :min="0"
            :step="1"
            :precision="2"
            controls-position="right"
          />
        </template>
      </el-table-column>
      <el-table-column label="税率" width="110">
        <template #default="{ row }">
          <el-select v-model="row.taxRate" size="small">
            <el-option label="免税" :value="0" />
            <el-option label="1%" :value="0.01" />
            <el-option label="3%" :value="0.03" />
            <el-option label="6%" :value="0.06" />
            <el-option label="9%" :value="0.09" />
            <el-option label="13%" :value="0.13" />
          </el-select>
        </template>
      </el-table-column>
      <el-table-column label="不含税" width="110" align="right">
        <template #default="{ row }">{{ rowExTax(asItem(row)).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="税额" width="100" align="right">
        <template #default="{ row }">{{ rowTax(asItem(row)).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="价税合计" width="110" align="right">
        <template #default="{ row }">{{ rowAmount(asItem(row)).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="80" align="center">
        <template #default="{ $index }">
          <el-button link type="danger" :icon="Delete" @click="removeRow($index)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="edit-actions">
      <el-button :loading="saving === 'draft'" :disabled="saving !== null" @click="saveDraft(true)">
        暂存
      </el-button>
      <el-button :loading="saving === 'save'" :disabled="saving !== null" @click="saveDraft(false)">
        保存
      </el-button>
      <el-button
        type="primary"
        :loading="saving === 'submit'"
        :disabled="saving !== null"
        @click="handleSubmit"
      >
        提交
      </el-button>
    </div>
  </div>
</template>

<style scoped>
.order-edit {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edit-head {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.edit-head h2 {
  margin: 0;
  font-size: 18px;
}

.edit-form {
  margin-top: 4px;
}

.section-title {
  font-weight: 600;
  font-size: 14px;
  color: #1f2a3d;
  border-left: 3px solid #2f6bff;
  padding-left: 8px;
  margin-top: 4px;
}

.full {
  width: 100%;
}

.items-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
  flex-wrap: wrap;
}

.items-head .spacer {
  flex: 1;
}

.items-title {
  font-weight: 600;
}

.items-table {
  width: 100%;
}

.edit-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 8px;
}
</style>
