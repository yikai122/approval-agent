<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { changePassword, fetchSessions, kickSession } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'
import type { SessionView } from '@/types'

const auth = useAuthStore()

const sessions = ref<SessionView[]>([])
const sessionsLoading = ref(false)

const passwordFormRef = ref<FormInstance>()
const passwordSaving = ref(false)
const passwordForm = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})

const passwordRules: FormRules = {
  currentPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 12, max: 128, message: '密码长度需在 12-128 位之间', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback: (error?: Error) => void) => {
        if (value && value === passwordForm.currentPassword) {
          callback(new Error('新密码不能与当前密码相同'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback: (error?: Error) => void) => {
        if (value !== passwordForm.newPassword) {
          callback(new Error('两次输入的密码不一致'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
}

function formatTime(value?: number): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

function shortAgent(value?: string): string {
  if (!value) {
    return '未知设备'
  }
  return value.length > 60 ? `${value.slice(0, 60)}…` : value
}

function asSession(row: unknown): SessionView {
  return row as SessionView
}

async function submitPassword() {
  if (!passwordFormRef.value) {
    return
  }
  const valid = await passwordFormRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  passwordSaving.value = true
  try {
    await changePassword(passwordForm.currentPassword, passwordForm.newPassword)
    auth.clearPasswordRequirement()
    passwordForm.currentPassword = ''
    passwordForm.newPassword = ''
    passwordForm.confirmPassword = ''
    passwordFormRef.value.resetFields()
    ElMessage.success('密码已修改，其它设备上的会话已失效')
    await loadSessions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    passwordSaving.value = false
  }
}

async function loadSessions() {
  sessionsLoading.value = true
  try {
    sessions.value = await fetchSessions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    sessionsLoading.value = false
  }
}

async function removeSession(row: SessionView) {
  try {
    await ElMessageBox.confirm(
      row.current ? '退出当前会话后需要重新登录，确定继续吗？' : '确定让该会话立即下线吗？',
      '会话下线',
      { type: 'warning', confirmButtonText: '下线', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await kickSession(row.id)
    if (row.current) {
      ElMessage.success('当前会话已退出')
      window.location.href = '/login'
      return
    }
    ElMessage.success('会话已下线')
    await loadSessions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(() => {
  void loadSessions()
})
</script>

<template>
  <div class="account">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>账号信息</span>
        </div>
      </template>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
        <el-descriptions-item label="昵称">{{ auth.user?.nickname || '-' }}</el-descriptions-item>
        <el-descriptions-item label="角色">
          <el-tag v-for="role in auth.user?.roles" :key="role" size="small" class="tag">{{ role }}</el-tag>
          <span v-if="!auth.user?.roles?.length" class="muted">无</span>
        </el-descriptions-item>
        <el-descriptions-item label="权限数">{{ auth.user?.permissions.length ?? 0 }}</el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>修改密码</span>
        </div>
      </template>
      <el-alert
        v-if="auth.passwordChangeRequired"
        type="warning"
        :closable="false"
        show-icon
        title="管理员已重置你的密码，请先修改密码后再使用系统"
        class="tip"
      />
      <el-form
        ref="passwordFormRef"
        :model="passwordForm"
        :rules="passwordRules"
        label-width="96px"
        class="password-form"
      >
        <el-form-item label="当前密码" prop="currentPassword">
          <el-input
            v-model="passwordForm.currentPassword"
            type="password"
            show-password
            autocomplete="current-password"
          />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="passwordForm.newPassword"
            type="password"
            show-password
            autocomplete="new-password"
            placeholder="至少 12 位，不能包含用户名"
          />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input
            v-model="passwordForm.confirmPassword"
            type="password"
            show-password
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="passwordSaving" @click="submitPassword">保存新密码</el-button>
          <span class="muted inline-tip">修改成功后，其它设备上的会话会立即失效</span>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>在线会话</span>
          <el-button link type="primary" :icon="Refresh" :loading="sessionsLoading" @click="loadSessions">
            刷新
          </el-button>
        </div>
      </template>
      <p class="muted">
        当前账号最多保留 2 个同时在线会话。发现陌生设备时，尽快下线并修改密码。
      </p>
      <el-table v-loading="sessionsLoading" :data="sessions" border size="small">
        <el-table-column label="登录时间" width="170">
          <template #default="{ row }">{{ formatTime(row.loginAt) }}</template>
        </el-table-column>
        <el-table-column label="最近活跃" width="170">
          <template #default="{ row }">{{ formatTime(row.lastSeenAt) }}</template>
        </el-table-column>
        <el-table-column prop="ip" label="IP" width="140" />
        <el-table-column label="客户端" min-width="220">
          <template #default="{ row }">
            <span :title="row.userAgent">{{ shortAgent(row.userAgent) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.current" type="success" size="small">当前</el-tag>
            <el-tag v-else type="info" size="small">在线</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center">
          <template #default="{ row }">
            <el-button link type="danger" @click="removeSession(asSession(row))">
              {{ row.current ? '退出' : '下线' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<style scoped>
.account {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  font-weight: 600;
}

.tag {
  margin-right: 6px;
}

.tip {
  margin-bottom: 14px;
}

.password-form {
  max-width: 520px;
}

.inline-tip {
  margin-left: 12px;
  font-size: 12px;
}
</style>
