<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import {
  createApproval,
  fetchMyApprovals,
  fetchTodoApprovals,
  withdrawApproval,
} from '@/api/approvals'
import { useAuthStore } from '@/stores/auth'
import type { ApprovalCreatePayload, ApprovalLinePayload, ApprovalView } from '@/types'

const props = withDefaults(defineProps<{ mode?: 'mine' | 'todo' }>(), { mode: 'mine' })

const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const rows = ref<ApprovalView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const status = ref('')

const dialogVisible = ref(false)
const formRef = ref<FormInstance>()
const form = reactive<ApprovalCreatePayload>({
  title: '',
  category: 'GENERAL',
  content: '',
  lines: [],
})

const rules: FormRules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
}

const totalAmount = computed(() =>
  (form.lines ?? []).reduce((sum, line) => sum + (line.quantity || 0) * (line.unitPrice || 0), 0),
)

function addLine() {
  if (!form.lines) {
    form.lines = []
  }
  form.lines.push({ itemName: '', description: '', quantity: 1, unitPrice: 0 })
}

function removeLine(index: number) {
  form.lines?.splice(index, 1)
}

function lineAmount(line: ApprovalLinePayload): number {
  return (line.quantity || 0) * (line.unitPrice || 0)
}

function asLine(row: unknown): ApprovalLinePayload {
  return row as ApprovalLinePayload
}

const isTodo = computed(() => props.mode === 'todo')

const statusMeta: Record<string, { text: string; type: 'success' | 'info' | 'warning' | 'danger' }> = {
  PENDING: { text: '审批中', type: 'warning' },
  APPROVED: { text: '已通过', type: 'success' },
  REJECTED: { text: '已驳回', type: 'danger' },
  WITHDRAWN: { text: '已撤回', type: 'info' },
}

const categoryOptions = [
  { value: 'GENERAL', label: '通用审批' },
  { value: 'EXPENSE', label: '费用报销' },
  { value: 'PURCHASE', label: '采购申请' },
  { value: 'LEAVE', label: '请假申请' },
]

function statusText(value: string): string {
  return statusMeta[value]?.text ?? value
}

function statusType(value: string): 'success' | 'info' | 'warning' | 'danger' {
  return statusMeta[value]?.type ?? 'info'
}

function categoryText(value: string): string {
  return categoryOptions.find((item) => item.value === value)?.label ?? value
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

function asApproval(row: unknown): ApprovalView {
  return row as ApprovalView
}

async function load() {
  loading.value = true
  try {
    const result = isTodo.value
      ? await fetchTodoApprovals({ page: page.value, size: size.value })
      : await fetchMyApprovals({
          page: page.value,
          size: size.value,
          status: status.value || undefined,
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
  form.category = 'GENERAL'
  form.content = ''
  form.lines = [{ itemName: '', description: '', quantity: 1, unitPrice: 0 }]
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
  const lines = (form.lines ?? []).filter((line) => line.itemName.trim().length > 0)
  if (lines.length === 0) {
    ElMessage.warning('请至少填写一条明细')
    return
  }
  saving.value = true
  try {
    const id = await createApproval({
      title: form.title,
      category: form.category,
      content: form.content || undefined,
      lines: lines.map((line) => ({
        itemName: line.itemName,
        description: line.description || undefined,
        quantity: line.quantity,
        unitPrice: line.unitPrice,
      })),
    })
    ElMessage.success('已提交')
    dialogVisible.value = false
    await load()
    void router.push(`/approvals/${id}`)
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function withdraw(row: ApprovalView) {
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
    await withdrawApproval(row.id)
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
        v-if="!isTodo && auth.hasPerm('approval:create')"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新建申请
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="requestNo" label="单号" min-width="205" />
      <el-table-column prop="title" label="标题" min-width="180" />
      <el-table-column v-if="isTodo" prop="applicantName" label="申请人" min-width="110" />
      <el-table-column prop="departmentName" label="部门" min-width="110">
        <template #default="{ row }">{{ row.departmentName || '-' }}</template>
      </el-table-column>
      <el-table-column label="金额" width="110" align="right">
        <template #default="{ row }">{{ formatAmount(row.amount) }}</template>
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
          <el-button link type="primary" @click="router.push(`/approvals/${row.id}`)">详情</el-button>
          <el-button
            v-if="row.canWithdraw"
            link
            type="warning"
            @click="withdraw(asApproval(row))"
          >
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

    <el-dialog v-model="dialogVisible" title="新建申请" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" maxlength="200" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="form.category" style="width: 100%">
            <el-option
              v-for="item in categoryOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.content" type="textarea" :rows="3" maxlength="2000" show-word-limit />
        </el-form-item>
        <el-form-item label="明细">
          <div class="line-editor">
            <el-table :data="form.lines ?? []" border size="small">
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
                <template #default="{ row }">{{ lineAmount(asLine(row)).toFixed(2) }}</template>
              </el-table-column>
              <el-table-column label="" width="60" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" @click="removeLine($index)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="line-footer">
              <el-button size="small" @click="addLine">添加明细</el-button>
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
