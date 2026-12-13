<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createPermission, deletePermission, fetchPermissionTree, updatePermission } from '@/api/permissions'
import { useAuthStore } from '@/stores/auth'
import type { PermissionNode, PermissionPayload } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const tree = ref<PermissionNode[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<PermissionPayload>({
  parentId: undefined,
  name: '',
  type: 'MENU',
  code: '',
  routePath: '',
  component: '',
  icon: '',
  visible: true,
  status: 0,
  module: '',
  description: '',
  sort: 0,
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入资源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择类型', trigger: 'change' }],
}

const flatOptions = computed(() => flatten(tree.value))
const typeTag: Record<string, 'primary' | 'success' | 'warning' | 'info' | 'danger'> = {
  DIR: 'info',
  MENU: 'primary',
  BUTTON: 'warning',
  API: 'success',
}

function flatten(nodes: PermissionNode[]): PermissionNode[] {
  return nodes.flatMap((node) => [node, ...(node.children ? flatten(node.children) : [])])
}

function asPermission(row: unknown): PermissionNode {
  return row as PermissionNode
}

async function load() {
  loading.value = true
  try {
    tree.value = await fetchPermissionTree()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function openCreate(parent?: PermissionNode) {
  editingId.value = null
  Object.assign(form, {
    parentId: parent?.id,
    name: '',
    type: parent?.type === 'DIR' ? 'MENU' : parent?.type === 'MENU' ? 'API' : 'DIR',
    code: '',
    routePath: '',
    component: '',
    icon: '',
    visible: true,
    status: 0,
    module: '',
    description: '',
    sort: 0,
  })
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(node: PermissionNode) {
  editingId.value = node.id
  Object.assign(form, {
    parentId: node.parentId,
    name: node.name,
    type: node.type,
    code: node.code ?? '',
    routePath: node.routePath ?? '',
    component: node.component ?? '',
    icon: node.icon ?? '',
    visible: node.visible ?? true,
    status: node.status ?? 0,
    module: node.module ?? '',
    description: node.description ?? '',
    sort: node.sort ?? 0,
  })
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
  try {
    const payload: PermissionPayload = {
      ...form,
      parentId: form.type === 'DIR' ? undefined : form.parentId,
      code: form.type === 'MENU' || form.type === 'DIR' ? undefined : form.code || undefined,
      routePath: form.type === 'MENU' ? form.routePath || undefined : undefined,
      component: form.type === 'MENU' ? form.component || undefined : undefined,
      icon: form.icon || undefined,
      module: form.module || undefined,
      description: form.description || undefined,
    }
    if (editingId.value === null) {
      await createPermission(payload)
    } else {
      await updatePermission(editingId.value, payload)
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

async function remove(node: PermissionNode) {
  try {
    await ElMessageBox.confirm(`确定删除资源「${node.name}」吗？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deletePermission(node.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <div class="spacer" />
      <el-button v-if="auth.hasPerm('system:permission:create')" type="primary" :icon="Plus" @click="openCreate()">
        新建资源
      </el-button>
    </div>

    <el-table
      v-loading="loading"
      :data="tree"
      row-key="id"
      border
      default-expand-all
      :tree-props="{ children: 'children' }"
    >
      <el-table-column prop="name" label="名称" min-width="180" />
      <el-table-column label="类型" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="typeTag[row.type] || 'info'" size="small">{{ row.type }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="routePath" label="路由" min-width="180">
        <template #default="{ row }">{{ row.routePath || '-' }}</template>
      </el-table-column>
      <el-table-column prop="sort" label="排序" width="70" align="center" />
      <el-table-column label="操作" width="200" v-if="auth.hasAnyPerm(['system:permission:create', 'system:permission:update', 'system:permission:delete'])">
        <template #default="{ row }">
          <el-button v-if="auth.hasPerm('system:permission:create')" link type="primary" @click="openCreate(asPermission(row))">加子项</el-button>
          <el-button v-if="auth.hasPerm('system:permission:update')" link type="primary" @click="openEdit(asPermission(row))">编辑</el-button>
          <el-button v-if="auth.hasPerm('system:permission:delete')" link type="danger" @click="remove(asPermission(row))">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="editingId === null ? '新建资源' : '编辑资源'" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="类型" prop="type">
          <el-select v-model="form.type" :disabled="editingId !== null">
            <el-option label="目录 DIR" value="DIR" />
            <el-option label="菜单 MENU" value="MENU" />
            <el-option label="按钮 BUTTON" value="BUTTON" />
            <el-option label="接口 API" value="API" />
          </el-select>
        </el-form-item>
        <el-form-item label="上级资源" v-if="form.type !== 'DIR'">
          <el-select v-model="form.parentId" clearable filterable placeholder="不选表示根级菜单">
            <el-option
              v-for="node in flatOptions.filter((item) => item.id !== editingId && item.type !== 'BUTTON' && item.type !== 'API')"
              :key="node.id"
              :label="`${node.name}（${node.type}）`"
              :value="node.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="权限码" v-if="form.type === 'BUTTON' || form.type === 'API'">
          <el-input v-model="form.code" placeholder="如 system:user:list" />
        </el-form-item>
        <el-form-item label="路由" v-if="form.type === 'MENU'">
          <el-input v-model="form.routePath" placeholder="/system/users" />
        </el-form-item>
        <el-form-item label="组件" v-if="form.type === 'MENU'">
          <el-input v-model="form.component" placeholder="system/user/index" />
        </el-form-item>
        <el-form-item label="图标">
          <el-input v-model="form.icon" placeholder="如 User" />
        </el-form-item>
        <el-form-item label="模块">
          <el-input v-model="form.module" placeholder="如 用户管理" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
