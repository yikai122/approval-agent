<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Avatar, Lock, OfficeBuilding, Share, SwitchButton, Tickets, User } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const menus = computed(() =>
  [
    { path: '/orders/purchase', title: '采购申请', icon: Tickets, permission: 'order:view' },
    { path: '/orders/expense', title: '费用报销', icon: Tickets, permission: 'order:view' },
    { path: '/orders/todo', title: '待我审批', icon: Tickets, permission: 'order:view' },
    { path: '/workflows', title: '流程模板', icon: Share, permission: 'workflow:list' },
    { path: '/departments', title: '部门管理', icon: OfficeBuilding, permission: 'system:dept:list' },
    { path: '/users', title: '用户管理', icon: User, permission: 'system:user:list' },
    { path: '/roles', title: '角色管理', icon: Avatar, permission: 'system:role:list' },
    { path: '/account', title: '账号安全', icon: Lock, permission: '' },
  ].filter((item) => !item.permission || auth.hasPerm(item.permission)),
)

const displayName = computed(() => auth.user?.nickname || auth.user?.username || '')

async function handleLogout() {
  try {
    await ElMessageBox.confirm('确定退出登录吗？', '提示', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  await auth.logout()
  void router.replace('/login')
}

async function handleCommand(command: string) {
  if (command === 'logout') {
    await handleLogout()
  } else if (command === 'account') {
    void router.push('/account')
  }
}
</script>

<template>
  <el-container class="layout">
    <el-aside width="220px" class="aside">
      <div class="logo-row">
        <div class="logo">审</div>
        <span>审批 Agent</span>
      </div>
      <el-menu :default-active="route.path" router class="menu" background-color="transparent">
        <el-menu-item v-for="item in menus" :key="item.path" :index="item.path">
          <el-icon><component :is="item.icon" /></el-icon>
          <span>{{ item.title }}</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="header-title">{{ route.meta.title }}</div>
        <el-dropdown trigger="click" @command="handleCommand">
          <span class="user-chip">
            <el-avatar :size="30">{{ displayName.slice(0, 1) }}</el-avatar>
            <span class="user-name">{{ displayName }}</span>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="account" :icon="Lock">账号安全</el-dropdown-item>
              <el-dropdown-item command="logout" divided :icon="SwitchButton">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>

      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout {
  height: 100%;
}

.aside {
  background: var(--app-sidebar);
  color: #e5eaf3;
  display: flex;
  flex-direction: column;
}

.logo-row {
  height: 60px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 20px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.logo {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: #2f6bff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
}

.menu {
  border-right: none;
  padding: 8px 12px;
}

.menu :deep(.el-menu-item) {
  color: #b9c2d0;
  border-radius: 8px;
  margin-bottom: 4px;
}

.menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: rgba(47, 107, 255, 0.28);
}

.menu :deep(.el-menu-item:hover) {
  background: rgba(255, 255, 255, 0.08);
}

.header {
  height: 60px;
  background: #fff;
  border-bottom: 1px solid var(--app-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
}

.header-title {
  font-size: 16px;
  font-weight: 600;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  outline: none;
}

.user-name {
  font-size: 14px;
  color: var(--app-text);
}

.main {
  padding: 20px 24px;
  background: var(--app-bg);
  overflow-y: auto;
}
</style>
