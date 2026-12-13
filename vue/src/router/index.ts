import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    permission?: string
    public?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: '登录' },
  },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    redirect: '/orders/purchase',
    children: [
      {
        path: 'orders/purchase',
        name: 'orders-purchase',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'documents', orderType: 'PURCHASE' },
        meta: { title: '采购申请单', permission: 'approval:order:view' },
      },
      {
        path: 'orders/expense',
        name: 'orders-expense',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'documents', orderType: 'EXPENSE_REIMBURSEMENT' },
        meta: { title: '费用报销单', permission: 'approval:order:view' },
      },
      {
        path: 'orders/purchase/new',
        name: 'order-purchase-new',
        component: () => import('@/views/OrderEditView.vue'),
        meta: { title: '新增采购申请单', permission: 'approval:order:create' },
      },
      {
        path: 'orders/expense/new',
        name: 'order-expense-new',
        component: () => import('@/views/OrderEditView.vue'),
        meta: { title: '新增费用报销单', permission: 'approval:order:create' },
      },
      {
        path: 'approvals/todo',
        name: 'approvals-todo',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'todo' },
        meta: { title: '待办', permission: 'approval:order:view' },
      },
      {
        path: 'approvals/done',
        name: 'approvals-done',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'done' },
        meta: { title: '已办', permission: 'approval:order:view' },
      },
      {
        path: 'approvals/cc',
        name: 'approvals-cc',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'cc' },
        meta: { title: '抄送', permission: 'approval:order:view' },
      },
      {
        path: 'approvals/initiated',
        name: 'approvals-initiated',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'initiated' },
        meta: { title: '已发起', permission: 'approval:order:view' },
      },
      {
        path: 'orders/all',
        name: 'orders-all',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'all' },
        meta: { title: '全部单据', permission: 'approval:order:view' },
      },
      {
        path: 'orders/:id',
        name: 'order-detail',
        component: () => import('@/views/OrderDetailView.vue'),
        meta: { title: '单据详情', permission: 'approval:order:view' },
      },
      {
        path: 'reference',
        name: 'reference',
        component: () => import('@/views/ReferenceListView.vue'),
        meta: { title: '参考数据', permission: 'approval:order:view' },
      },
      {
        path: 'workflows',
        name: 'workflows',
        component: () => import('@/views/WorkflowListView.vue'),
        meta: { title: '流程管理', permission: 'workflow:list' },
      },
      {
        path: 'workflows/versions/:versionId/design',
        name: 'workflow-design',
        component: () => import('@/views/WorkflowDesignView.vue'),
        meta: { title: '流程设计', permission: 'workflow:update' },
      },
      {
        path: 'nodes',
        name: 'nodes',
        component: () => import('@/views/NodeListView.vue'),
        meta: { title: '节点管理', permission: 'workflow:node:list' },
      },
      {
        path: 'departments',
        name: 'departments',
        component: () => import('@/views/DepartmentListView.vue'),
        meta: { title: '部门管理', permission: 'system:dept:list' },
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/views/UserListView.vue'),
        meta: { title: '用户管理', permission: 'system:user:list' },
      },
      {
        path: 'roles',
        name: 'roles',
        component: () => import('@/views/RoleListView.vue'),
        meta: { title: '角色管理', permission: 'system:role:list' },
      },
      {
        path: 'system/posts',
        name: 'posts',
        component: () => import('@/views/PostListView.vue'),
        meta: { title: '岗位管理', permission: 'system:post:list' },
      },
      {
        path: 'system/dicts',
        name: 'dicts',
        component: () => import('@/views/DictListView.vue'),
        meta: { title: '字典管理', permission: 'system:dict:list' },
      },
      {
        path: 'system/configs',
        name: 'configs',
        component: () => import('@/views/ConfigListView.vue'),
        meta: { title: '参数配置', permission: 'system:config:list' },
      },
      {
        path: 'system/permissions',
        name: 'permissions',
        component: () => import('@/views/PermissionListView.vue'),
        meta: { title: '菜单与权限', permission: 'system:permission:list' },
      },
      {
        path: 'system/login-logs',
        name: 'login-logs',
        component: () => import('@/views/LoginLogView.vue'),
        meta: { title: '登录日志', permission: 'system:loginlog:list' },
      },
      {
        path: 'system/sessions',
        name: 'admin-sessions',
        component: () => import('@/views/AdminSessionView.vue'),
        meta: { title: '在线会话', permission: 'system:session:list' },
      },
      {
        path: 'audit',
        name: 'audit',
        component: () => import('@/views/AuditLogView.vue'),
        meta: { title: '审计日志', permission: 'system:auditlog:list' },
      },
      {
        path: 'account',
        name: 'account',
        component: () => import('@/views/AccountView.vue'),
        meta: { title: '账号安全' },
      },
    ],
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

function firstAccessibleRoute(): string {
  const auth = useAuthStore()
  if (auth.hasPerm('approval:order:view')) {
    return '/orders/purchase'
  }
  if (auth.hasPerm('system:user:list')) {
    return '/users'
  }
  if (auth.hasPerm('system:role:list')) {
    return '/roles'
  }
  return '/account'
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.ready) {
    await auth.loadMe()
  }

  if (to.meta.public) {
    return auth.isAuthenticated ? '/' : true
  }

  if (!auth.isAuthenticated) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 管理员重置密码后，业务接口全部 403；先把用户引导到改密页，避免"死锁"体验
  if (auth.passwordChangeRequired && to.path !== '/account') {
    return { path: '/account', query: { force: '1' } }
  }

  if (to.meta.permission && !auth.hasPerm(to.meta.permission)) {
    return firstAccessibleRoute()
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · 审批 Agent` : '审批 Agent'
})

export default router
