<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { createPost, deletePost, fetchPosts, updatePost } from '@/api/posts'
import { useAuthStore } from '@/stores/auth'
import type { PostPayload, PostView } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const saving = ref(false)
const rows = ref<PostView[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<PostPayload>({ code: '', name: '', sort: 0, status: 0, description: '' })

const rules: FormRules = {
  code: [
    { required: true, message: '请输入岗位编码', trigger: 'blur' },
    { pattern: /^[A-Z][A-Z0-9_]{1,63}$/, message: '大写字母开头，仅允许大写字母、数字、下划线', trigger: 'blur' },
  ],
  name: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }],
}

function asPost(row: unknown): PostView {
  return row as PostView
}

async function load() {  loading.value = true
  try {
    const result = await fetchPosts({ page: page.value, size: size.value, keyword: keyword.value || undefined })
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
  form.code = ''
  form.name = ''
  form.sort = 0
  form.status = 0
  form.description = ''
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(row: PostView) {
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.sort = row.sort
  form.status = row.status
  form.description = row.description ?? ''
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
    const payload: PostPayload = { ...form, description: form.description || undefined }
    if (editingId.value === null) {
      await createPost(payload)
    } else {
      await updatePost(editingId.value, payload)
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

async function remove(row: PostView) {
  try {
    await ElMessageBox.confirm(`确定删除岗位「${row.name}」吗？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deletePost(row.id)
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
      <el-input v-model="keyword" placeholder="编码 / 名称" clearable style="width: 220px" @keyup.enter="page = 1; load()" />
      <el-button :icon="Search" @click="page = 1; load()">查询</el-button>
      <div class="spacer" />
      <el-button v-if="auth.hasPerm('system:post:create')" type="primary" :icon="Plus" @click="openCreate">
        新建岗位
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="编码" min-width="140" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="sort" label="排序" width="80" align="center" />
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">
            {{ row.status === 0 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="description" label="备注" min-width="180">
        <template #default="{ row }">{{ row.description || '-' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" v-if="auth.hasAnyPerm(['system:post:update', 'system:post:delete'])">
        <template #default="{ row }">
          <el-button v-if="auth.hasPerm('system:post:update')" link type="primary" @click="openEdit(asPost(row))">编辑</el-button>
          <el-button v-if="auth.hasPerm('system:post:delete')" link type="danger" @click="remove(asPost(row))">删除</el-button>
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

    <el-dialog v-model="dialogVisible" :title="editingId === null ? '新建岗位' : '编辑岗位'" width="480px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="编码" prop="code">
          <el-input v-model="form.code" placeholder="如 FINANCE_STAFF" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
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
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
