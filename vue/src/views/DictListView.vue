<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import {
  createDictData,
  createDictType,
  deleteDictData,
  deleteDictType,
  fetchDictData,
  fetchDictTypes,
  updateDictData,
  updateDictType,
} from '@/api/dicts'
import { useAuthStore } from '@/stores/auth'
import type { DictDataPayload, DictDataView, DictTypePayload, DictTypeView } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const typeRows = ref<DictTypeView[]>([])
const selectedType = ref<DictTypeView | null>(null)
const dataRows = ref<DictDataView[]>([])

const typeDialog = ref(false)
const typeEditingId = ref<number | null>(null)
const typeFormRef = ref<FormInstance>()
const typeForm = reactive<DictTypePayload>({ dictType: '', name: '', status: 0, description: '' })

const dataDialog = ref(false)
const dataEditingId = ref<number | null>(null)
const dataFormRef = ref<FormInstance>()
const dataForm = reactive<DictDataPayload>({ typeId: 0, label: '', value: '', sort: 0, status: 0, description: '' })

const typeRules: FormRules = {
  dictType: [
    { required: true, message: '请输入字典类型', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9_]{1,63}$/, message: '小写字母开头，仅允许小写字母、数字、下划线', trigger: 'blur' },
  ],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
}
const dataRules: FormRules = {
  label: [{ required: true, message: '请输入标签', trigger: 'blur' }],
  value: [{ required: true, message: '请输入字典值', trigger: 'blur' }],
}

function asType(row: unknown): DictTypeView {
  return row as DictTypeView
}

function asData(row: unknown): DictDataView {
  return row as DictDataView
}

async function loadTypes() {
  loading.value = true
  try {
    const result = await fetchDictTypes({ page: 1, size: 100 })
    typeRows.value = result.records
    if (!selectedType.value && typeRows.value.length) {
      await selectType(typeRows.value[0])
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function selectType(row: DictTypeView) {
  selectedType.value = row
  try {
    dataRows.value = await fetchDictData(row.id)
  } catch (error) {
    dataRows.value = []
    ElMessage.error((error as Error).message)
  }
}

function openTypeCreate() {
  typeEditingId.value = null
  Object.assign(typeForm, { dictType: '', name: '', status: 0, description: '' })
  typeFormRef.value?.clearValidate()
  typeDialog.value = true
}

function openTypeEdit(row: DictTypeView) {
  typeEditingId.value = row.id
  Object.assign(typeForm, { dictType: row.dictType, name: row.name, status: row.status, description: row.description ?? '' })
  typeFormRef.value?.clearValidate()
  typeDialog.value = true
}

async function saveType() {
  if (!typeFormRef.value) {
    return
  }
  const valid = await typeFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  try {
    const payload = { ...typeForm, description: typeForm.description || undefined }
    if (typeEditingId.value === null) {
      await createDictType(payload)
    } else {
      await updateDictType(typeEditingId.value, payload)
    }
    ElMessage.success('保存成功')
    typeDialog.value = false
    selectedType.value = null
    await loadTypes()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

async function removeType(row: DictTypeView) {
  try {
    await ElMessageBox.confirm(`删除字典类型「${row.name}」会同时删除其数据，确定吗？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteDictType(row.id)
    ElMessage.success('已删除')
    selectedType.value = null
    dataRows.value = []
    await loadTypes()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function openDataCreate() {
  if (!selectedType.value) {
    ElMessage.warning('请先选择字典类型')
    return
  }
  dataEditingId.value = null
  Object.assign(dataForm, {
    typeId: selectedType.value.id,
    label: '',
    value: '',
    sort: 0,
    status: 0,
    description: '',
  })
  dataFormRef.value?.clearValidate()
  dataDialog.value = true
}

function openDataEdit(row: DictDataView) {
  dataEditingId.value = row.id
  Object.assign(dataForm, {
    typeId: row.typeId,
    label: row.label,
    value: row.value,
    sort: row.sort,
    status: row.status,
    description: row.description ?? '',
  })
  dataFormRef.value?.clearValidate()
  dataDialog.value = true
}

async function saveData() {
  if (!dataFormRef.value) {
    return
  }
  const valid = await dataFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  try {
    const payload = { ...dataForm, description: dataForm.description || undefined }
    if (dataEditingId.value === null) {
      await createDictData(payload)
    } else {
      await updateDictData(dataEditingId.value, payload)
    }
    ElMessage.success('保存成功')
    dataDialog.value = false
    if (selectedType.value) {
      await selectType(selectedType.value)
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

async function removeData(row: DictDataView) {
  try {
    await ElMessageBox.confirm(`确定删除字典项「${row.label}」吗？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteDictData(row.id)
    ElMessage.success('已删除')
    if (selectedType.value) {
      await selectType(selectedType.value)
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(loadTypes)
</script>

<template>
  <div class="page-card">
    <el-row :gutter="16">
      <el-col :xs="24" :lg="10">
        <div class="table-toolbar">
          <strong>字典类型</strong>
          <div class="spacer" />
          <el-button v-if="auth.hasPerm('system:dict:create')" size="small" type="primary" :icon="Plus" @click="openTypeCreate">
            新建类型
          </el-button>
        </div>
        <el-table v-loading="loading" :data="typeRows" border highlight-current-row @row-click="selectType">
          <el-table-column prop="dictType" label="类型" min-width="150" />
          <el-table-column prop="name" label="名称" min-width="120" />
          <el-table-column label="状态" width="80" align="center">
            <template #default="{ row }">
              <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">{{ row.status === 0 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button v-if="auth.hasPerm('system:dict:update')" link type="primary" @click.stop="openTypeEdit(asType(row))">编辑</el-button>
              <el-button v-if="auth.hasPerm('system:dict:delete')" link type="danger" @click.stop="removeType(asType(row))">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-col>

      <el-col :xs="24" :lg="14">
        <div class="table-toolbar">
          <strong>字典数据{{ selectedType ? ` · ${selectedType.name}` : '' }}</strong>
          <div class="spacer" />
          <el-button v-if="auth.hasPerm('system:dict:create')" size="small" type="primary" :icon="Plus" @click="openDataCreate">
            新建数据
          </el-button>
        </div>
        <el-table :data="dataRows" border>
          <el-table-column prop="label" label="标签" min-width="120" />
          <el-table-column prop="value" label="值" min-width="100" />
          <el-table-column prop="sort" label="排序" width="70" align="center" />
          <el-table-column label="状态" width="80" align="center">
            <template #default="{ row }">
              <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">{{ row.status === 0 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button v-if="auth.hasPerm('system:dict:update')" link type="primary" @click="openDataEdit(asData(row))">编辑</el-button>
              <el-button v-if="auth.hasPerm('system:dict:delete')" link type="danger" @click="removeData(asData(row))">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-col>
    </el-row>

    <el-dialog v-model="typeDialog" :title="typeEditingId === null ? '新建字典类型' : '编辑字典类型'" width="480px" destroy-on-close>
      <el-form ref="typeFormRef" :model="typeForm" :rules="typeRules" label-width="90px">
        <el-form-item label="类型编码" prop="dictType">
          <el-input v-model="typeForm.dictType" placeholder="如 user_status" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="typeForm.name" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="typeForm.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="typeForm.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="typeDialog = false">取消</el-button>
        <el-button type="primary" @click="saveType">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="dataDialog" :title="dataEditingId === null ? '新建字典数据' : '编辑字典数据'" width="480px" destroy-on-close>
      <el-form ref="dataFormRef" :model="dataForm" :rules="dataRules" label-width="90px">
        <el-form-item label="标签" prop="label">
          <el-input v-model="dataForm.label" />
        </el-form-item>
        <el-form-item label="值" prop="value">
          <el-input v-model="dataForm.value" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="dataForm.sort" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="dataForm.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="dataForm.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dataDialog = false">取消</el-button>
        <el-button type="primary" @click="saveData">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
