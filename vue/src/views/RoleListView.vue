<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { createRole, deleteRole, fetchPermissions, fetchRoles, updateRole } from '@/api/roles'
import { fetchDepartments } from '@/api/departments'
import { useAuthStore } from '@/stores/auth'
import { useViewportWidth } from '@/composables/useViewportWidth'
import type { DepartmentView, Permission, RolePayload, RoleView } from '@/types'

interface RoleForm {
  code: string
  name: string
  description: string
  status: number
  sort: number
  dataScope: string
  deptIds: number[]
  permissionIds: number[]
}

const auth = useAuthStore()
const viewport = useViewportWidth()

const showRemark = computed(() => viewport.value >= 1050)

const loading = ref(false)
const saving = ref(false)
const rows = ref<RoleView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')
const permissions = ref<Permission[]>([])
const departments = ref<DepartmentView[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<RoleForm>({
  code: '',
  name: '',
  description: '',
  status: 0,
  sort: 0,
  dataScope: 'SELF',
  deptIds: [],
  permissionIds: [],
})

const rules: FormRules = {
  code: [
    { required: true, message: '请输入角色标识', trigger: 'blur' },
    {
      pattern: /^[A-Z][A-Z0-9_]{1,63}$/,
      message: '大写字母开头，仅允许大写字母、数字、下划线',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
}

const dataScopeLabels: Record<string, string> = {
  ALL: '全部',
  DEPT: '本部门',
  DEPT_AND_CHILD: '本部门及下级',
  SELF: '仅本人',
  CUSTOM: '自定义',
}

function permissionLabel(permission: Permission): string {
  return `${permission.name}（${permission.code}）`
}

function asRole(row: unknown): RoleView {
  return row as RoleView
}

async function load() {
  loading.value = true
  try {
    const result = await fetchRoles({ page: page.value, size: size.value, keyword: keyword.value || undefined })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadPermissions() {
  try {
    permissions.value = await fetchPermissions()
  } catch {
    permissions.value = []
  }
}

async function loadDepartments() {
  try {
    departments.value = await fetchDepartments()
  } catch {
    departments.value = []
  }
}

function openCreate() {
  editingId.value = null
  form.code = ''
  form.name = ''
  form.description = ''
  form.status = 0
  form.sort = 0
  form.dataScope = 'SELF'
  form.deptIds = []
  form.permissionIds = []
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(row: RoleView) {
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.description = row.description ?? ''
  form.status = row.status ?? 0
  form.sort = row.sort ?? 0
  form.dataScope = row.dataScope || 'SELF'
  form.deptIds = [...(row.deptIds ?? [])]
  form.permissionIds = [...row.permissionIds]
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
    const payload: RolePayload = {
      code: form.code,
      name: form.name,
      description: form.description || undefined,
      status: form.status,
      sort: form.sort,
      dataScope: form.dataScope,
      deptIds: form.dataScope === 'CUSTOM' ? form.deptIds : [],
      permissionIds: form.permissionIds,
    }
    if (editingId.value === null) {
      await createRole(payload)
    } else {
      await updateRole(editingId.value, payload)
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

async function remove(row: RoleView) {
  try {
    await ElMessageBox.confirm(`确定删除角色「${row.name}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteRole(row.id)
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
  void loadPermissions()
  void loadDepartments()
})
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <el-input
        v-model="keyword"
        placeholder="搜索角色标识 / 名称"
        clearable
        style="width: 240px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-button :icon="Search" @click="search">查询</el-button>
      <div class="spacer" />
      <el-button v-if="auth.hasPerm('system:role:create')" type="primary" :icon="Plus" @click="openCreate">
        新建角色
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="角色标识" min-width="130" />
      <el-table-column prop="name" label="角色名称" min-width="130" />
      <el-table-column v-if="showRemark" prop="description" label="备注" min-width="180">
        <template #default="{ row }">{{ row.description || '-' }}</template>
      </el-table-column>
      <el-table-column prop="userCount" label="用户数" width="80" align="center" />
      <el-table-column label="数据范围" width="130" align="center">
        <template #default="{ row }">{{ dataScopeLabels[row.dataScope] || row.dataScope }}</template>
      </el-table-column>
      <el-table-column label="权限数" width="80" align="center">
        <template #default="{ row }">{{ row.permissionIds.length }}</template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="auth.hasPerm('system:role:update')"
            link
            type="primary"
            @click="openEdit(asRole(row))"
          >
            编辑
          </el-button>
          <el-button
            v-if="auth.hasPerm('system:role:delete')"
            link
            type="danger"
            @click="remove(asRole(row))"
          >
            删除
          </el-button>
          <span v-if="!auth.hasAnyPerm(['system:role:update', 'system:role:delete'])" class="muted">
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
      :title="editingId === null ? '新建角色' : '编辑角色'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="角色标识" prop="code">
          <el-input v-model="form.code" placeholder="如 APPROVER" />
        </el-form-item>
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="数据范围">
          <el-select v-model="form.dataScope">
            <el-option label="全部" value="ALL" />
            <el-option label="本部门" value="DEPT" />
            <el-option label="本部门及下级" value="DEPT_AND_CHILD" />
            <el-option label="仅本人" value="SELF" />
            <el-option label="自定义" value="CUSTOM" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.dataScope === 'CUSTOM'" label="可见部门">
          <el-select v-model="form.deptIds" multiple filterable placeholder="选择部门" style="width: 100%">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="权限">
          <el-checkbox-group v-model="form.permissionIds" class="permission-group">
            <el-checkbox v-for="item in permissions" :key="item.id" :value="item.id">
              {{ permissionLabel(item) }}
            </el-checkbox>
          </el-checkbox-group>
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

<style scoped>
.permission-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
</style>
