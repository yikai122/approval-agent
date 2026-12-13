<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, ArrowUp, Delete, Plus } from '@element-plus/icons-vue'
import FlowPreview from '@/components/FlowPreview.vue'
import { fetchVersion, publishVersion, saveVersion } from '@/api/workflows'
import { fetchNodes } from '@/api/workflowNodes'
import { useAuthStore } from '@/stores/auth'
import type {
  NodeLibraryView,
  WorkflowActivityPayload,
  WorkflowTransitionPayload,
  WorkflowVersionView,
} from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const versionId = Number(route.params.versionId)
const loading = ref(false)
const saving = ref(false)
const publishing = ref(false)
const status = ref('')
const versionNo = ref(0)
const startNodeCode = ref('')
const activities = ref<WorkflowActivityPayload[]>([])
const branches = ref<WorkflowTransitionPayload[]>([])
const nodes = ref<NodeLibraryView[]>([])

const editable = computed(() => status.value === 'DRAFT')
const nodeOptions = computed(() => nodes.value.filter((node) => node.status === 0))
const conditionTypes = ['ALWAYS', 'AMOUNT_BRANCH', 'PRE_REVIEW_PASS', 'PRE_REVIEW_NOT_PASS']

const nodeCodes = computed(() => activities.value.map((item) => item.nodeCode).filter(Boolean))

/**
 * 链式编辑：相邻节点自动生成 ALWAYS 流转；
 * 某节点存在条件分支时，由分支决定出口，不再生成默认流转。
 */
const linearTransitions = computed<WorkflowTransitionPayload[]>(() => {
  const withBranch = new Set(branches.value.map((branch) => branch.fromNodeCode))
  const result: WorkflowTransitionPayload[] = []
  for (let index = 0; index < activities.value.length - 1; index += 1) {
    const from = activities.value[index].nodeCode
    const to = activities.value[index + 1].nodeCode
    if (!from || !to || withBranch.has(from)) {
      continue
    }
    result.push({
      fromNodeCode: from,
      toNodeCode: to,
      conditionType: 'ALWAYS',
      priority: result.length,
    })
  }
  return result
})

const validBranches = computed<WorkflowTransitionPayload[]>(() => {
  const codes = new Set(nodeCodes.value)
  return branches.value
    .filter((branch) => codes.has(branch.fromNodeCode) && codes.has(branch.toNodeCode))
    .map((branch, index) => ({ ...branch, priority: branch.priority ?? index }))
})

const allTransitions = computed(() => [...linearTransitions.value, ...validBranches.value])

function asPayload() {
  return {
    startNodeCode: startNodeCode.value || activities.value[0]?.nodeCode || '',
    activities: activities.value.map((activity, index) => ({
      nodeCode: activity.nodeCode,
      nodeType: activity.nodeType,
      name: activity.name,
      order: index + 1,
      nodeId: activity.nodeType === 'NODE' ? activity.nodeId : undefined,
      config: activity.config || '{}',
    })),
    transitions: allTransitions.value,
  }
}

async function load() {
  loading.value = true
  try {
    const detail: WorkflowVersionView = await fetchVersion(versionId)
    status.value = detail.status
    versionNo.value = detail.versionNo
    startNodeCode.value = detail.startNodeCode
    activities.value = detail.activities.map((activity) => ({ ...activity }))
    const indexOf = new Map(activities.value.map((activity, index) => [activity.nodeCode, index]))
    branches.value = detail.transitions.filter((transition) => {
      const from = indexOf.get(transition.fromNodeCode)
      const to = indexOf.get(transition.toNodeCode)
      return !(from !== undefined && to === from + 1 && transition.conditionType === 'ALWAYS')
    })
    nodes.value = await fetchNodes()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

function insertActivity(index: number, type: 'SUBMIT' | 'NODE' | 'END') {
  activities.value.splice(index, 0, {
    nodeCode: type === 'NODE' ? `NODE_${activities.value.length + 1}` : '',
    nodeType: type,
    name: type === 'SUBMIT' ? '发起' : type === 'END' ? '结束' : '审批节点',
    nodeId: undefined,
    config: '{}',
  })
}

function addNode() {
  const endIndex = activities.value.findIndex((activity) => activity.nodeType === 'END')
  insertActivity(endIndex >= 0 ? endIndex : activities.value.length, 'NODE')
}

function move(index: number, delta: number) {
  const target = index + delta
  if (target < 0 || target >= activities.value.length) {
    return
  }
  const list = activities.value
  ;[list[index], list[target]] = [list[target], list[index]]
}

function removeActivity(index: number) {
  const code = activities.value[index].nodeCode
  activities.value.splice(index, 1)
  branches.value = branches.value.filter(
    (branch) => branch.fromNodeCode !== code && branch.toNodeCode !== code,
  )
}

function addBranch() {
  branches.value.push({
    fromNodeCode: activities.value[0]?.nodeCode ?? '',
    toNodeCode: activities.value[1]?.nodeCode ?? '',
    conditionType: 'AMOUNT_BRANCH',
    conditionExpr: '{"field":"totalAmount","op":"gt","value":5000}',
    priority: branches.value.length,
  })
}

function removeBranch(index: number) {
  branches.value.splice(index, 1)
}

function validateLocal(): boolean {
  if (!activities.value.length) {
    ElMessage.warning('至少配置一个节点')
    return false
  }
  const codes = new Set<string>()
  for (const activity of activities.value) {
    if (!activity.nodeCode || !activity.name) {
      ElMessage.warning('节点编码与名称不能为空')
      return false
    }
    if (codes.has(activity.nodeCode)) {
      ElMessage.warning(`节点编码 ${activity.nodeCode} 重复`)
      return false
    }
    codes.add(activity.nodeCode)
    if (activity.nodeType === 'NODE' && !activity.nodeId) {
      ElMessage.warning(`节点 ${activity.nodeCode} 未选择节点库`)
      return false
    }
  }
  if (!startNodeCode.value || !codes.has(startNodeCode.value)) {
    ElMessage.warning('请选择有效的开始节点')
    return false
  }
  for (const branch of branches.value) {
    if (!branch.fromNodeCode || !branch.toNodeCode) {
      ElMessage.warning('分支的来源与目标不能为空')
      return false
    }
  }
  return true
}

async function save() {
  if (!validateLocal()) {
    return
  }
  saving.value = true
  try {
    await saveVersion(versionId, asPayload())
    ElMessage.success('已保存')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function publish() {
  if (!validateLocal()) {
    return
  }
  try {
    await ElMessageBox.confirm('发布后该版本只读，确定发布吗？', '发布流程', {
      type: 'warning',
      confirmButtonText: '发布',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  publishing.value = true
  try {
    await saveVersion(versionId, asPayload())
    await publishVersion(versionId)
    ElMessage.success('已发布')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    publishing.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page-card" v-loading="loading">
    <div class="table-toolbar">
      <el-button @click="router.push('/workflows')">返回流程管理</el-button>
      <el-tag :type="editable ? 'success' : 'info'">v{{ versionNo }} · {{ status }}</el-tag>
      <div class="spacer" />
      <template v-if="editable && auth.hasPerm('workflow:update')">
        <el-button :loading="saving" @click="save">保存草稿</el-button>
        <el-button type="primary" :loading="publishing" @click="publish">发布</el-button>
      </template>
    </div>

    <el-alert
      v-if="!editable"
      type="info"
      :closable="false"
      title="该版本不是草稿，不能再修改；请新建一个草稿版本继续设计。"
      show-icon
    />

    <el-row :gutter="16">
      <el-col :xs="24" :lg="13">
        <el-card shadow="never" class="chain-card">
          <template #header>
            <div class="card-header">
              <span>审批链</span>
              <el-button
                v-if="editable"
                size="small"
                type="primary"
                :icon="Plus"
                @click="addNode"
              >
                加审批节点
              </el-button>
            </div>
          </template>

          <div class="chain">
            <div v-for="(activity, index) in activities" :key="index" class="chain-item">
              <div class="chain-index">{{ index + 1 }}</div>
              <div class="chain-body">
                <div class="chain-row">
                  <el-input v-model="activity.nodeCode" :disabled="!editable" placeholder="节点编码" class="code" />
                  <el-select v-model="activity.nodeType" :disabled="!editable" class="type">
                    <el-option label="提交" value="SUBMIT" />
                    <el-option label="审批" value="NODE" />
                    <el-option label="结束" value="END" />
                  </el-select>
                  <el-input v-model="activity.name" :disabled="!editable" placeholder="节点名称" class="name" />
                </div>
                <div v-if="activity.nodeType === 'NODE'" class="chain-row">
                  <el-select
                    v-model="activity.nodeId"
                    clearable
                    filterable
                    :disabled="!editable"
                    placeholder="选择节点库（办理人 / Agent 配置）"
                    class="node-select"
                  >
                    <el-option
                      v-for="node in nodeOptions"
                      :key="node.id"
                      :label="`${node.name}（${node.executorType === 'AGENT' ? 'Agent' : '人工'}）`"
                      :value="node.id"
                    />
                  </el-select>
                </div>
                <div v-if="editable" class="chain-actions">
                  <el-button link :icon="ArrowUp" :disabled="index === 0" @click="move(index, -1)">上移</el-button>
                  <el-button link :icon="ArrowDown" :disabled="index === activities.length - 1" @click="move(index, 1)">
                    下移
                  </el-button>
                  <el-button link type="danger" :icon="Delete" @click="removeActivity(index)">删除</el-button>
                </div>
              </div>
            </div>
            <p v-if="!activities.length" class="empty">还没有节点，先添加提交、审批与结束节点。</p>
          </div>

          <div v-if="editable" class="chain-footer">
            <span class="muted">开始节点</span>
            <el-select v-model="startNodeCode" placeholder="选择开始节点" class="start-select">
              <el-option v-for="code in nodeCodes" :key="code" :label="code" :value="code" />
            </el-select>
          </div>
        </el-card>

        <el-card shadow="never" class="branch-card">
          <template #header>
            <div class="card-header">
              <span>条件分支（可选）</span>
              <el-button v-if="editable" size="small" :icon="Plus" @click="addBranch">加分支</el-button>
            </div>
          </template>
          <p class="muted">
            节点一旦配置分支，就由分支决定出口，不再自动生成到下一节点的默认流转；请确保每个分支都有明确目标。
          </p>
          <el-table :data="branches" border size="small">
            <el-table-column label="来源" min-width="110">
              <template #default="{ row }">
                <el-select v-model="row.fromNodeCode" :disabled="!editable" filterable>
                  <el-option v-for="code in nodeCodes" :key="code" :label="code" :value="code" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="目标" min-width="110">
              <template #default="{ row }">
                <el-select v-model="row.toNodeCode" :disabled="!editable" filterable>
                  <el-option v-for="code in nodeCodes" :key="code" :label="code" :value="code" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="条件" width="150">
              <template #default="{ row }">
                <el-select v-model="row.conditionType" :disabled="!editable">
                  <el-option v-for="type in conditionTypes" :key="type" :label="type" :value="type" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="表达式（JSON）" min-width="220">
              <template #default="{ row }">
                <el-input
                  v-model="row.conditionExpr"
                  :disabled="!editable || row.conditionType === 'ALWAYS'"
                  placeholder='{"field":"totalAmount","op":"gt","value":5000}'
                />
              </template>
            </el-table-column>
            <el-table-column v-if="editable" label="操作" width="70" align="center">
              <template #default="{ $index }">
                <el-button link type="danger" @click="removeBranch($index)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="11">
        <el-card shadow="never" class="preview-card">
          <template #header>
            <div class="card-header">
              <span>流程预览</span>
              <span class="muted">只读 · 按当前节点与分支生成</span>
            </div>
          </template>
          <FlowPreview
            :activities="activities"
            :transitions="allTransitions"
            :start-node-code="startNodeCode"
          />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  font-weight: 600;
}

.chain-card,
.branch-card,
.preview-card {
  margin-bottom: 16px;
}

.chain {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.chain-item {
  display: flex;
  gap: 10px;
}

.chain-index {
  width: 24px;
  height: 24px;
  flex: none;
  border-radius: 50%;
  background: #eef3fb;
  color: #4a6fa5;
  font-size: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-top: 8px;
}

.chain-body {
  flex: 1;
  border: 1px solid var(--app-border);
  border-radius: 8px;
  padding: 10px;
  background: #fff;
}

.chain-row {
  display: flex;
  gap: 8px;
  margin-bottom: 8px;
}

.chain-row:last-child {
  margin-bottom: 0;
}

.code {
  flex: 1.1;
}

.type {
  width: 100px;
  flex: none;
}

.name {
  flex: 1.3;
}

.node-select {
  width: 100%;
}

.chain-actions {
  display: flex;
  gap: 4px;
  margin-top: 8px;
}

.chain-footer {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
}

.start-select {
  width: 180px;
}

.empty {
  margin: 8px 0;
  color: #909399;
  font-size: 12px;
}
</style>
