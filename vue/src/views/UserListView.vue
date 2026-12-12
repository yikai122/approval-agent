<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { createUser, deleteUser, fetchUsers, resetUserPassword, updateUser } from '@/api/users'
import { fetchRoleOptions } from '@/api/roles'
import { fetchDepartments } from '@/api/departments'
import { useAuthStore } from '@/stores/auth'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { DepartmentView, RoleView, UserPayload, UserView } from '@/types'

interface UserForm {
  username: string
  password: string
  nickname: string
  email: string
  phone: string
  departmentId?: number
  status: number
  roleIds: number[]
}

const auth = useAuthStore()
const viewport = useViewportWidth()

// 窄窗口下按重要程度依次隐藏次要列，避免固定操作列遮挡内容
// 阈值按“内容区宽度 ≈ 视口 - 侧边栏 270 - 内边距”估算，保证可见列不超出容器
const showNickname = computed(() => viewport.value >= 1000)
const showLastLogin = computed(() => viewport.value >= 1160)
const showEmail = computed(() => viewport.value >= 1340)
const showPhone = computed(() => viewport.value >= 1460)

const loading = ref(false)
const saving = ref(false)
const rows = ref<UserView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')
const roleOptions = ref<RoleView[]>([])
const departmentOptions = ref<DepartmentView[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<UserForm>({
  username: '',
  password: '',
  nickname: '',
  email: '',
  phone: '',
  departmentId: undefined,
  status: 0,
  roleIds: [],
})

const resetVisible = ref(false)
const resetTarget = ref<UserView | null>(null)
const resetFormRef = ref<FormInstance>()
const resetForm = reactive({ password: '' })

const rules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    {
      pattern: /^[a-zA-Z0-9_.-]{3,64}$/,
      message: '3-64 位，仅允许字母、数字、下划线、点、中划线',
      trigger: 'blur',
    },
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 12, message: '密码长度至少 12 位', trigger: 'blur' },
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}

const resetRules: FormRules = {
  password: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 12, message: '密码长度至少 12 位', trigger: 'blur' },
  ],
}

function formatDateTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function asUser(row: unknown): UserView {
  return row as UserView
}

async function load() {
  loading.value = true
  try {
    const result = await fetchUsers({ page: page.value, size: size.value, keyword: keyword.value || undefined })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadRoles() {
  try {
    roleOptions.value = await fetchRoleOptions()
  } catch {
    roleOptions.value = []
  }
}

async function loadDepartments() {
  try {
    departmentOptions.value = await fetchDepartments()
  } catch {
    departmentOptions.value = []
  }
}

function resetFormModel() {
  form.username = ''
  form.password = ''
  form.nickname = ''
  form.email = ''
  form.phone = ''
  form.departmentId = undefined
  form.status = 0
  form.roleIds = []
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = null
  resetFormModel()
  dialogVisible.value = true
}

function openEdit(row: UserView) {
  editingId.value = row.id
  form.username = row.username
  form.password = ''
  form.nickname = row.nickname ?? ''
  form.email = row.email ?? ''
  form.phone = row.phone ?? ''
  form.departmentId = row.departmentId
  form.status = row.status
  form.roleIds = row.roles.map((role) => role.id)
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
    if (editingId.value === null) {
      const payload: UserPayload = {
        username: form.username,
        password: form.password,
        nickname: form.nickname || undefined,
        email: form.email || undefined,
        phone: form.phone || undefined,
        departmentId: form.departmentId ?? undefined,
        status: form.status,
        roleIds: form.roleIds,
      }
      await createUser(payload)
    } else {
      const payload: UserPayload = {
        nickname: form.nickname || undefined,
        email: form.email || undefined,
        phone: form.phone || undefined,
        departmentId: form.departmentId ?? undefined,
        status: form.status,
        roleIds: form.roleIds,
      }
      await updateUser(editingId.value, payload)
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

function openReset(row: UserView) {
  resetTarget.value = row
  resetForm.password = ''
  resetFormRef.value?.clearValidate()
  resetVisible.value = true
}

async function submitReset() {
  if (!resetFormRef.value || !resetTarget.value) {
    return
  }
  const valid = await resetFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    await resetUserPassword(resetTarget.value.id, resetForm.password)
    ElMessage.success('密码已重置')
    resetVisible.value = false
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function remove(row: UserView) {
  try {
    await ElMessageBox.confirm(`确定删除用户「${row.username}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteUser(row.id)
    ElMessage.success('已删除')
    if (rows.value.length === 1 && page.value > 1) {
      page.value -= 1
    }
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
  void loadRoles()
  void loadDepartments()
})
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索用户名 / 昵称"
        clearable
        style="width: 240px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-button :icon="Search" @click="search">查询</el-button>
      <div class="spacer" />
      <el-button v-if="auth.hasPerm('system:user:create')" type="primary" :icon="Plus" @click="openCreate">
        新建用户
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="username" label="用户名" min-width="130" />
      <el-table-column v-if="showNickname" prop="nickname" label="昵称" min-width="110" />
      <el-table-column label="角色" min-width="150">
        <template #default="{ row }">
          <el-tag v-for="role in row.roles" :key="role.id" size="small" class="role-tag">
            {{ role.name }}
          </el-tag>
          <span v-if="!row.roles.length" class="muted">未分配</span>
        </template>
      </el-table-column>
      <el-table-column v-if="showNickname" label="部门" min-width="110">
        <template #default="{ row }">{{ row.departmentName || '-' }}</template>
      </el-table-column>
      <el-table-column v-if="showEmail" prop="email" label="邮箱" min-width="180">
        <template #default="{ row }">{{ row.email || '-' }}</template>
      </el-table-column>
      <el-table-column v-if="showPhone" prop="phone" label="手机号" min-width="130">
        <template #default="{ row }">{{ row.phone || '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'danger'" size="small">
            {{ row.status === 0 ? '正常' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="showLastLogin" label="上次登录" min-width="160">
        <template #default="{ row }">{{ formatDateTime(row.lastLoginAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="auth.hasPerm('system:user:update')"
            link
            type="primary"
            @click="openEdit(asUser(row))"
          >
            编辑
          </el-button>
          <el-button
            v-if="auth.hasPerm('system:user:update')"
            link
            type="primary"
            @click="openReset(asUser(row))"
          >
            重置密码
          </el-button>
          <el-button
            v-if="auth.hasPerm('system:user:delete')"
            link
            type="danger"
            @click="remove(asUser(row))"
          >
            删除
          </el-button>
          <span
            v-if="
              !auth.hasAnyPerm(['system:user:update', 'system:user:delete'])
            "
            class="muted"
          >
            只读
          </span>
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

    <el-dialog
      v-model="dialogVisible"
      :title="editingId === null ? '新建用户' : '编辑用户'"
      width="520px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" :disabled="editingId !== null" autocomplete="off" />
        </el-form-item>
        <el-form-item v-if="editingId === null" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="form.nickname" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="form.departmentId" clearable placeholder="选择部门" style="width: 100%">
            <el-option
              v-for="dept in departmentOptions"
              :key="dept.id"
              :label="dept.name"
              :value="dept.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="正常" inactive-text="停用" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple clearable placeholder="请选择角色" style="width: 100%">
            <el-option v-for="role in roleOptions" :key="role.id" :label="role.name" :value="role.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" title="重置密码" width="420px" destroy-on-close>
      <p class="muted">为「{{ resetTarget?.username }}」设置新密码，保存后该用户需使用新密码登录。</p>
      <el-form ref="resetFormRef" :model="resetForm" :rules="resetRules" label-width="88px">
        <el-form-item label="新密码" prop="password">
          <el-input v-model="resetForm.password" type="password" show-password autocomplete="new-password" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="resetVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitReset">确认重置</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.role-tag {
  margin-right: 6px;
}
</style>
