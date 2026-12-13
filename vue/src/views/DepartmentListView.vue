<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import {
  createDepartment,
  deleteDepartment,
  fetchDepartments,
  updateDepartment,
} from '@/api/departments'
import { fetchUsers } from '@/api/users'
import { useAuthStore } from '@/stores/auth'
import type { DepartmentPayload, DepartmentView, UserView } from '@/types'

const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const rows = ref<DepartmentView[]>([])
const userOptions = ref<UserView[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<DepartmentPayload>({
  code: '',
  name: '',
  parentId: undefined,
  managerId: undefined,
  status: 0,
  description: '',
  order: 0,
})

const parentOptions = computed(() =>
  rows.value.filter((row) => row.id !== editingId.value),
)

const rules: FormRules = {
  code: [
    { required: true, message: '请输入部门编码', trigger: 'blur' },
    {
      pattern: /^[A-Z][A-Z0-9_]{1,63}$/,
      message: '大写字母开头，仅允许大写字母、数字、下划线',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, message: '请输入部门名称', trigger: 'blur' }],
}

function asDepartment(row: unknown): DepartmentView {
  return row as DepartmentView
}

async function load() {
  loading.value = true
  try {
    rows.value = await fetchDepartments()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadUsers() {
  try {
    const result = await fetchUsers({ page: 1, size: 100 })
    userOptions.value = result.records
  } catch {
    userOptions.value = []
  }
}

function openCreate() {
  editingId.value = null
  form.code = ''
  form.name = ''
  form.parentId = undefined
  form.managerId = undefined
  form.status = 0
  form.description = ''
  form.order = 0
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(row: DepartmentView) {
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.parentId = row.parentId
  form.managerId = row.managerId
  form.status = row.status ?? 0
  form.description = row.description ?? ''
  form.order = row.order
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function parentName(row: DepartmentView): string {
  if (!row.parentId) {
    return '-'
  }
  return rows.value.find((item) => item.id === row.parentId)?.name ?? '-'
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
    const payload: DepartmentPayload = {
      code: form.code,
      name: form.name,
      parentId: form.parentId ?? undefined,
      managerId: form.managerId ?? undefined,
      status: form.status ?? 0,
      description: form.description || undefined,
      order: form.order ?? 0,
    }
    if (editingId.value === null) {
      await createDepartment(payload)
    } else {
      await updateDepartment(editingId.value, payload)
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function remove(row: DepartmentView) {
  try {
    await ElMessageBox.confirm(`确定删除部门「${row.name}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteDepartment(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(() => {
  void load()
  void loadUsers()
})
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <div class="spacer" />
      <el-button
        v-if="auth.hasPerm('system:dept:create')"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新建部门
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="编码" min-width="120" />
      <el-table-column prop="name" label="部门名称" min-width="140" />
      <el-table-column label="上级部门" min-width="120">
        <template #default="{ row }">{{ parentName(row as DepartmentView) }}</template>
      </el-table-column>
      <el-table-column label="主管" min-width="120">
        <template #default="{ row }">{{ row.managerName || '-' }}</template>
      </el-table-column>
      <el-table-column prop="userCount" label="人数" width="80" align="center" />
      <el-table-column prop="description" label="备注" min-width="180">
        <template #default="{ row }">{{ row.description || '-' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="auth.hasPerm('system:dept:update')"
            link
            type="primary"
            @click="openEdit(asDepartment(row))"
          >
            编辑
          </el-button>
          <el-button
            v-if="auth.hasPerm('system:dept:delete')"
            link
            type="danger"
            @click="remove(asDepartment(row))"
          >
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId === null ? '新建部门' : '编辑部门'"
      width="520px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="编码" prop="code">
          <el-input v-model="form.code" placeholder="如 TECH" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="如 技术部" />
        </el-form-item>
        <el-form-item label="上级部门">
          <el-select v-model="form.parentId" clearable filterable placeholder="不选表示一级部门" style="width: 100%">
            <el-option
              v-for="dept in parentOptions"
              :key="dept.id"
              :label="dept.name"
              :value="dept.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="主管">
          <el-select v-model="form.managerId" clearable filterable placeholder="选择部门主管" style="width: 100%">
            <el-option
              v-for="user in userOptions"
              :key="user.id"
              :label="`${user.nickname || user.username}（${user.username}）`"
              :value="user.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.order" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>
