<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Delete, Plus } from '@element-plus/icons-vue'
import { createDraft, fetchOrder, submitOrder, updateDraft } from '@/api/orders'
import type { OrderCreatePayload, OrderItemPayload } from '@/types'

interface ItemRow {
  key: number
  itemName: string
  description: string
  quantity: number
  unitPrice: number
}

const route = useRoute()
const router = useRouter()

const isExpense = computed(() => route.path.startsWith('/orders/expense'))
const orderType = computed(() => (isExpense.value ? 'EXPENSE_REIMBURSEMENT' : 'PURCHASE'))
const listPath = computed(() => (isExpense.value ? '/orders/expense' : '/orders/purchase'))
const typeName = computed(() => (isExpense.value ? '费用报销单' : '采购申请单'))

const loading = ref(false)
const saving = ref<'draft' | 'save' | 'submit' | null>(null)
const editingId = ref<number | null>(null)

const form = reactive({
  title: '',
  reason: '',
  invoiceNo: '',
})

const items = ref<ItemRow[]>([])

let rowSeed = 0

function newRow(): ItemRow {
  rowSeed += 1
  return { key: rowSeed, itemName: '', description: '', quantity: 1, unitPrice: 0 }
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

function rowAmount(row: ItemRow): number {
  return Number((row.quantity * row.unitPrice).toFixed(2))
}

function asItem(row: unknown): ItemRow {
  return row as ItemRow
}

const totalAmount = computed(() =>
  items.value.reduce((sum, row) => sum + rowAmount(row), 0).toFixed(2),
)

function fillForm(order: {
  title?: string
  reason?: string
  items: { itemName: string; description?: string; quantity: number; unitPrice: number }[]
}) {
  form.title = order.title ?? ''
  form.reason = order.reason ?? ''
  items.value = order.items.map((item) => {
    rowSeed += 1
    return {
      key: rowSeed,
      itemName: item.itemName,
      description: item.description ?? '',
      quantity: Number(item.quantity),
      unitPrice: Number(item.unitPrice),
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
      if (!row.itemName.trim()) {
        ElMessage.warning('明细项目名称不能为空')
        return null
      }
      if (!Number.isFinite(row.quantity) || row.quantity <= 0) {
        ElMessage.warning(`「${row.itemName}」的数量必须大于 0`)
        return null
      }
      if (!Number.isFinite(row.unitPrice) || row.unitPrice < 0) {
        ElMessage.warning(`「${row.itemName}」的单价不能为负数`)
        return null
      }
    }
  }
  return usable.map((row) => ({
    itemName: row.itemName.trim(),
    description: row.description.trim() || undefined,
    quantity: row.quantity,
    unitPrice: row.unitPrice,
  }))
}

function buildPayload(requireComplete: boolean): OrderCreatePayload | null {
  if (!form.title.trim()) {
    ElMessage.warning('请输入标题')
    return null
  }
  const payloadItems = collectItems(requireComplete)
  if (!payloadItems) {
    return null
  }
  return {
    title: form.title.trim(),
    orderType: orderType.value,
    reason: form.reason.trim() || undefined,
    invoiceNo: isExpense.value ? form.invoiceNo.trim() || undefined : undefined,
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

    <el-form label-width="90px" class="edit-form">
      <el-row :gutter="16">
        <el-col :xs="24" :lg="12">
          <el-form-item label="标题" required>
            <el-input v-model="form.title" maxlength="200" placeholder="请输入单据标题" />
          </el-form-item>
        </el-col>
        <el-col v-if="isExpense" :xs="24" :lg="12">
          <el-form-item label="发票号">
            <el-input v-model="form.invoiceNo" maxlength="64" placeholder="可留空" />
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

    <div class="items-head">
      <span class="items-title">明细</span>
      <div class="spacer" />
      <span class="muted">合计：{{ totalAmount }}</span>
      <el-button :icon="Plus" size="small" @click="addRow">添加明细</el-button>
    </div>

    <el-table :data="items" border size="small" class="items-table">
      <el-table-column label="#" width="50" align="center">
        <template #default="{ $index }">{{ $index + 1 }}</template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="180">
        <template #default="{ row }">
          <el-input v-model="row.itemName" maxlength="200" placeholder="必填" />
        </template>
      </el-table-column>
      <el-table-column label="说明" min-width="200">
        <template #default="{ row }">
          <el-input v-model="row.description" maxlength="500" placeholder="可留空" />
        </template>
      </el-table-column>
      <el-table-column label="数量" width="140">
        <template #default="{ row }">
          <el-input-number v-model="row.quantity" :min="0" :step="1" controls-position="right" />
        </template>
      </el-table-column>
      <el-table-column label="单价" width="150">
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
      <el-table-column label="小计" width="110" align="right">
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

.items-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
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
