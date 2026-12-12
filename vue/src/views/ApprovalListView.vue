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
import type { ApprovalCreatePayload, ApprovalView } from '@/types'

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
  amount: undefined,
})

const rules: FormRules = {
  title: [{ required: true, message: '请输入标题', trigger: 'blur' }],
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
  form.amount = undefined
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
  saving.value = true
  try {
    const id = await createApproval({
      title: form.title,
      category: form.category,
      content: form.content || undefined,
      amount: form.amount ?? undefined,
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
        <el-form-item label="金额">
          <el-input-number v-model="form.amount" :min="0" :precision="2" :step="100" style="width: 100%" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.content" type="textarea" :rows="4" maxlength="2000" show-word-limit />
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
