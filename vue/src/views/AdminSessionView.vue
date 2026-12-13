<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { fetchAdminSessions, kickAdminSession } from '@/api/sessions'
import { useAuthStore } from '@/stores/auth'
import type { AdminSessionView } from '@/types'

const auth = useAuthStore()
const loading = ref(false)
const rows = ref<AdminSessionView[]>([])

function asSession(row: unknown): AdminSessionView {
  return row as AdminSessionView
}

async function load() {
  loading.value = true
  try {
    rows.value = await fetchAdminSessions()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}

async function kick(row: AdminSessionView) {
  try {
    await ElMessageBox.confirm(`确定踢下线「${row.username}」的会话吗？`, '会话下线', { type: 'warning' })
  } catch {
    return
  }
  try {
    await kickAdminSession(row.id)
    ElMessage.success('已下线')
    await load()
  } catch (error) {
    ElMessage.error((error as Error).message)
    await load()
  }
}

function formatTime(value?: string): string {
  if (!value) {
    return '-'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '-' : date.toLocaleString('zh-CN')
}

onMounted(load)
</script>

<template>
  <div class="page-card">
    <div class="table-toolbar">
      <div class="spacer" />
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border>
      <el-table-column prop="username" label="用户" min-width="130" />
      <el-table-column prop="ip" label="IP" width="140" />
      <el-table-column prop="userAgent" label="客户端" min-width="220">
        <template #default="{ row }">
          <span :title="row.userAgent">{{ row.userAgent || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="登录时间" width="170">
        <template #default="{ row }">{{ formatTime(row.loginTime) }}</template>
      </el-table-column>
      <el-table-column label="过期时间" width="170">
        <template #default="{ row }">{{ formatTime(row.expiresTime) }}</template>
      </el-table-column>
      <el-table-column v-if="auth.hasPerm('system:session:kick')" label="操作" width="100" align="center">
        <template #default="{ row }">
          <el-button link type="danger" @click="kick(asSession(row))">踢下线</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>
