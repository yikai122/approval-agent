<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { createConfig, deleteConfig, fetchConfigs, updateConfig } from '@/api/configs'
import { useAuthStore } from '@/stores/auth'
import type { ConfigPayload, ConfigView } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const saving = ref(false)
const rows = ref<ConfigView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<ConfigPayload>({ configKey: '', configValue: '', name: '', status: 0, description: '' })

const rules: FormRules = {
  configKey: [{ required: true, message: '请输入参数键', trigger: 'blur' }],
  name: [{ required: true, message: '请输入参数名称', trigger: 'blur' }],
}

function asConfig(row: unknown): ConfigView {
  return row as ConfigView
}

async function load() {
  loading.value = true
  try {
    const result = await fetchConfigs({ page: page.value, size: size.value, keyword: keyword.value || undefined })
    rows.value = result.records
    total.value = result.total
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, { configKey: '', configValue: '', name: '', status: 0, description: '' })
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(row: ConfigView) {
  editingId.value = row.id
  Object.assign(form, {
    configKey: row.configKey,
    configValue: row.configValue ?? '',
    name: row.name,
    status: row.status,
    description: row.description ?? '',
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
  saving.value = true
  try {
    const payload: ConfigPayload = { ...form, description: form.description || undefined }
    if (editingId.value === null) {
      await createConfig(payload)
    } else {
      await updateConfig(editingId.value, payload)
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

async function remove(row: ConfigView) {
  try {
    await ElMessageBox.confirm(`确定删除参数「${row.name}」吗？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteConfig(row.id)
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
      <el-input v-model="keyword" placeholder="参数键 / 名称" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-button :icon="Search" @click="page = 1; load()">查询</el-button>
      <div class="spacer" />
      <el-button v-if="auth.hasPerm('system:config:create')" type="primary" :icon="Plus" @click="openCreate">
        新建参数
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="configKey" label="参数键" min-width="200" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="configValue" label="参数值" min-width="220">
        <template #default="{ row }">{{ row.configValue || '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">{{ row.status === 0 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="description" label="备注" min-width="160">
        <template #default="{ row }">{{ row.description || '-' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" v-if="auth.hasAnyPerm(['system:config:update', 'system:config:delete'])">
        <template #default="{ row }">
          <el-button v-if="auth.hasPerm('system:config:update')" link type="primary" @click="openEdit(asConfig(row))">编辑</el-button>
          <el-button v-if="auth.hasPerm('system:config:delete')" link type="danger" @click="remove(asConfig(row))">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination-bar">
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="(value: number) => { page = value; load() }"
      />
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId === null ? '新建参数' : '编辑参数'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="参数键" prop="configKey">
          <el-input v-model="form.configKey" placeholder="如 approval.demo.notice" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="参数值">
          <el-input v-model="form.configValue" type="textarea" :rows="3" />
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
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
