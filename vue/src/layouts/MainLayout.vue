<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Collection, Document, Lock, OfficeBuilding, Share, SwitchButton, Tickets } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

interface MenuItem {
  path: string
  title: string
  permission: string
  /** 对应后端资源树里的菜单路由；为空表示不参与动态菜单过滤 */
  menu?: string
}

const menus = computed(() => {
  const groups: Array<{ title: string; icon: unknown; children: MenuItem[] }> = [
    {
      title: '单据中心',
      icon: Document,
      children: [
        { path: '/orders/purchase', title: '采购申请单', permission: 'approval:order:view', menu: '/orders' },
        { path: '/orders/expense', title: '费用报销单', permission: 'approval:order:view', menu: '/orders' },
        { path: '/orders/all', title: '全部单据', permission: 'approval:order:view', menu: '/orders' },
      ],
    },
    {
      title: '审批中心',
      icon: Tickets,
      children: [
        { path: '/approvals/todo', title: '待办', permission: 'approval:order:view', menu: '/orders' },
        { path: '/approvals/done', title: '已办', permission: 'approval:order:view', menu: '/orders' },
        { path: '/approvals/cc', title: '抄送', permission: 'approval:order:view', menu: '/orders' },
        { path: '/approvals/initiated', title: '已发起', permission: 'approval:order:view', menu: '/orders' },
      ],
    },
    {
      title: '参考数据',
      icon: Collection,
      children: [{ path: '/reference', title: '供应商与制度', permission: 'approval:order:view' }],
    },
    {
      title: '审批配置',
      icon: Share,
      children: [
        { path: '/workflows', title: '流程管理', permission: 'workflow:list', menu: '/workflows' },
        { path: '/nodes', title: '节点管理', permission: 'workflow:node:list', menu: '/workflow-nodes' },
      ],
    },
    {
      title: '系统管理',
      icon: OfficeBuilding,
      children: [
        { path: '/departments', title: '部门管理', permission: 'system:dept:list', menu: '/system/depts' },
        { path: '/users', title: '用户管理', permission: 'system:user:list', menu: '/system/users' },
        { path: '/roles', title: '角色管理', permission: 'system:role:list', menu: '/system/roles' },
        { path: '/system/posts', title: '岗位管理', permission: 'system:post:list', menu: '/system/posts' },
        { path: '/system/dicts', title: '字典管理', permission: 'system:dict:list', menu: '/system/dicts' },
        { path: '/system/configs', title: '参数配置', permission: 'system:config:list', menu: '/system/configs' },
        { path: '/system/permissions', title: '菜单与权限', permission: 'system:permission:list', menu: '/system/permissions' },
        { path: '/system/login-logs', title: '登录日志', permission: 'system:loginlog:list', menu: '/system/login-logs' },
        { path: '/system/sessions', title: '在线会话', permission: 'system:session:list', menu: '/system/sessions' },
        { path: '/audit', title: '审计日志', permission: 'system:auditlog:list', menu: '/system/audit-logs' },
      ],
    },
  ]

  return groups
    .map((group) => ({
      ...group,
      children: group.children.filter(
        (item) => auth.hasPerm(item.permission) && (!item.menu || auth.hasMenu(item.menu)),
      ),
    }))
    .filter((group) => group.children.length > 0)
})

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
      <el-menu
        :default-active="route.path"
        :default-openeds="['单据中心', '审批中心', '参考数据', '审批配置', '系统管理']"
        router
        class="menu"
        background-color="transparent"
      >
        <el-sub-menu v-for="group in menus" :key="group.title" :index="group.title">
          <template #title>
            <el-icon><component :is="group.icon" /></el-icon>
            <span>{{ group.title }}</span>
          </template>
          <el-menu-item v-for="item in group.children" :key="item.path" :index="item.path">
            {{ item.title }}
          </el-menu-item>
        </el-sub-menu>
        <el-menu-item index="/account">
          <el-icon><Lock /></el-icon>
          <span>账号安全</span>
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

.menu :deep(.el-sub-menu__title) {
  color: #b9c2d0;
  border-radius: 8px;
  margin-bottom: 4px;
}

.menu :deep(.el-sub-menu__title:hover) {
  background: rgba(255, 255, 255, 0.08);
}

.menu :deep(.el-sub-menu.is-active > .el-sub-menu__title) {
  color: #fff;
}

.menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 44px !important;
  min-width: auto;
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
