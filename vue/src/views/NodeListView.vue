<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createNode, deleteNode, fetchNodes, updateNode } from '@/api/workflowNodes'
import { fetchDepartments } from '@/api/departments'
import { fetchRoleOptions } from '@/api/roles'
import { fetchUsers } from '@/api/users'
import { useAuthStore } from '@/stores/auth'
import type { DepartmentView, NodeLibraryPayload, NodeLibraryView, RoleView, UserView } from '@/types'

interface ParticipantRow {
  ruleType: 'USER' | 'DEPT' | 'ROLE'
  deptId?: number
  userId?: number
  roleId?: number
  deptScope: 'MANAGER' | 'ALL'
  allowSelfApproval: boolean
}

const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const rows = ref<NodeLibraryView[]>([])
const departments = ref<DepartmentView[]>([])
const users = ref<UserView[]>([])
const roles = ref<RoleView[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const form = reactive({
  code: '',
  name: '',
  executorType: 'MANUAL' as 'MANUAL' | 'AGENT',
  description: '',
  config: '{}',
  status: 0,
  participants: [] as ParticipantRow[],
})

const rules: FormRules = {
  code: [
    { required: true, message: '请输入节点编码', trigger: 'blur' },
    {
      pattern: /^[A-Z][A-Z0-9_]{1,63}$/,
      message: '大写字母开头，仅允许大写字母、数字、下划线',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, message: '请输入节点名称', trigger: 'blur' }],
}

function asNode(row: unknown): NodeLibraryView {
  return row as NodeLibraryView
}

function deptName(id?: number) {
  return departments.value.find((dept) => dept.id === id)?.name ?? '申请人所在部门'
}

function userName(id?: number) {
  const user = users.value.find((item) => item.id === id)
  return user ? user.nickname || user.username : '-'
}

function usersOfDept(deptId?: number) {
  if (!deptId) {
    return users.value
  }
  return users.value.filter((user) => user.departmentId === deptId)
}

function participantSummary(node: NodeLibraryView) {
  if (!node.participants.length) {
    return node.executorType === 'AGENT' ? 'Agent 执行' : '-'
  }
  return node.participants
    .map((participant) => {
      if (participant.ruleType === 'ROLE') {
        return participant.sourceName || '角色'
      }
      if (participant.ruleType === 'USER') {
        return participant.sourceName || userName(participant.sourceId)
      }
      return `${participant.sourceName || deptName(participant.sourceId)}·${
        participant.deptScope === 'ALL' ? '全员' : '主管'
      }`
    })
    .join('、')
}

async function load() {
  loading.value = true
  try {
    rows.value = await fetchNodes()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function loadOptions() {
  try {
    departments.value = await fetchDepartments()
  } catch {
    departments.value = []
  }
  try {
    const result = await fetchUsers({ page: 1, size: 200 })
    users.value = result.records
  } catch {
    users.value = []
  }
  try {
    roles.value = await fetchRoleOptions()
  } catch {
    roles.value = []
  }
}

function resetForm() {
  form.code = ''
  form.name = ''
  form.executorType = 'MANUAL'
  form.description = ''
  form.config = '{}'
  form.status = 0
  form.participants = [{ ruleType: 'DEPT', deptId: undefined, deptScope: 'MANAGER', allowSelfApproval: false }]
}

function openCreate() {
  editingId.value = null
  resetForm()
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function openEdit(node: NodeLibraryView) {
  editingId.value = node.id
  form.code = node.code
  form.name = node.name
  form.executorType = node.executorType
  form.description = node.description ?? ''
  form.config = node.config || '{}'
  form.status = node.status
  form.participants = node.participants.map((participant) => ({
    ruleType: participant.ruleType,
    deptId: participant.ruleType === 'DEPT' ? participant.sourceId : undefined,
    userId: participant.ruleType === 'USER' ? participant.sourceId : undefined,
    roleId: participant.ruleType === 'ROLE' ? participant.sourceId : undefined,
    deptScope: participant.deptScope,
    allowSelfApproval: participant.allowSelfApproval,
  }))
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

function addParticipant() {
  form.participants.push({
    ruleType: 'DEPT',
    deptId: undefined,
    deptScope: 'MANAGER',
    allowSelfApproval: false,
  })
}

function removeParticipant(index: number) {
  form.participants.splice(index, 1)
}

async function save() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  if (form.executorType === 'MANUAL' && form.participants.length === 0) {
    ElMessage.warning('人工节点至少需要一条办理人规则')
    return
  }
  for (const participant of form.participants) {
    if (participant.ruleType === 'USER' && !participant.userId) {
      ElMessage.warning('选人规则需要先选部门，再选用户')
      return
    }
    if (participant.ruleType === 'ROLE' && !participant.roleId) {
      ElMessage.warning('角色规则需要选择角色')
      return
    }
  }

  saving.value = true
  try {
    const payload: NodeLibraryPayload = {
      code: form.code,
      name: form.name,
      executorType: form.executorType,
      description: form.description || undefined,
      config: form.config || '{}',
      status: form.status,
      participants:
        form.executorType === 'AGENT'
          ? []
          : form.participants.map((participant, index) => ({
              ruleType: participant.ruleType,
              sourceId:
                participant.ruleType === 'USER'
                  ? participant.userId
                  : participant.ruleType === 'ROLE'
                    ? participant.roleId
                    : participant.deptId,
              deptScope: participant.ruleType === 'DEPT' ? participant.deptScope : 'MANAGER',
              allowSelfApproval: participant.allowSelfApproval,
              priority: index,
            })),
    }
    if (editingId.value === null) {
      await createNode(payload)
    } else {
      await updateNode(editingId.value, payload)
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

async function remove(node: NodeLibraryView) {
  try {
    await ElMessageBox.confirm(`确定删除节点「${node.name}」吗？被流程引用时无法删除。`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deleteNode(node.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(() => {
  void load()
  void loadOptions()
})
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <div class="spacer" />
      <el-button
        v-if="auth.hasPerm('workflow:node:create')"
        type="primary"
        :icon="Plus"
        @click="openCreate"
      >
        新建节点
      </el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="code" label="编码" min-width="150" />
      <el-table-column prop="name" label="节点名称" min-width="140" />
      <el-table-column label="执行者" width="100" align="center">
        <template #default="{ row }">
          {{ row.executorType === 'AGENT' ? 'Agent' : '人工' }}
        </template>
      </el-table-column>
      <el-table-column label="办理人" min-width="220">
        <template #default="{ row }">{{ participantSummary(asNode(row)) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'info'">
            {{ row.status === 0 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="auth.hasPerm('workflow:node:update')"
            link
            type="primary"
            @click="openEdit(asNode(row))"
          >
            编辑
          </el-button>
          <el-button
            v-if="auth.hasPerm('workflow:node:delete')"
            link
            type="danger"
            @click="remove(asNode(row))"
          >
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId === null ? '新建节点' : '编辑节点'"
      width="720px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="编码" prop="code">
          <el-input v-model="form.code" placeholder="如 FINANCE_APPROVAL" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="如 财务审批" />
        </el-form-item>
        <el-form-item label="执行者">
          <el-radio-group v-model="form.executorType">
            <el-radio value="MANUAL">人工</el-radio>
            <el-radio value="AGENT">Agent</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="0" :inactive-value="1" active-text="启用" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>

        <template v-if="form.executorType === 'AGENT'">
          <el-form-item label="Agent 配置">
            <el-input
              v-model="form.config"
              type="textarea"
              :rows="6"
              placeholder='{"agent":{"profileCode":"PRE_REVIEW","canApprove":true}}'
            />
          </el-form-item>
        </template>

        <template v-else>
          <el-form-item label="办理人">
            <div class="participant-list">
              <div v-for="(participant, index) in form.participants" :key="index" class="participant-row">
                <el-select v-model="participant.ruleType" style="width: 100px">
                  <el-option label="选部门" value="DEPT" />
                  <el-option label="选人" value="USER" />
                  <el-option label="选角色" value="ROLE" />
                </el-select>

                <el-select
                  v-if="participant.ruleType !== 'ROLE'"
                  v-model="participant.deptId"
                  clearable
                  filterable
                  placeholder="选择部门"
                  style="width: 170px"
                >
                  <el-option
                    v-for="dept in departments"
                    :key="dept.id"
                    :label="dept.name"
                    :value="dept.id"
                  />
                </el-select>

                <el-select
                  v-if="participant.ruleType === 'DEPT'"
                  v-model="participant.deptScope"
                  style="width: 120px"
                >
                  <el-option label="部门主管" value="MANAGER" />
                  <el-option label="部门全员" value="ALL" />
                </el-select>

                <el-select
                  v-else-if="participant.ruleType === 'ROLE'"
                  v-model="participant.roleId"
                  filterable
                  placeholder="选择角色"
                  style="width: 160px"
                >
                  <el-option
                    v-for="role in roles"
                    :key="role.id"
                    :label="role.name"
                    :value="role.id"
                  />
                </el-select>

                <el-select
                  v-else
                  v-model="participant.userId"
                  filterable
                  placeholder="选择用户"
                  style="width: 200px"
                >
                  <el-option
                    v-for="user in usersOfDept(participant.deptId)"
                    :key="user.id"
                    :label="`${user.nickname || user.username}（${user.departmentName || '未分配'}）`"
                    :value="user.id"
                  />
                </el-select>

                <el-checkbox v-model="participant.allowSelfApproval">允许自审</el-checkbox>

                <el-button link type="danger" @click="removeParticipant(index)">移除</el-button>
              </div>
              <el-button link type="primary" :icon="Plus" @click="addParticipant">添加办理人</el-button>
            </div>
          </el-form-item>
        </template>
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
.participant-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.participant-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
</style>
