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
        meta: { title: '采购申请单', permission: 'order:view' },
      },
      {
        path: 'orders/expense',
        name: 'orders-expense',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'documents', orderType: 'EXPENSE_REIMBURSEMENT' },
        meta: { title: '费用报销单', permission: 'order:view' },
      },
      {
        path: 'orders/purchase/new',
        name: 'order-purchase-new',
        component: () => import('@/views/OrderEditView.vue'),
        meta: { title: '新增采购申请单', permission: 'order:create' },
      },
      {
        path: 'orders/expense/new',
        name: 'order-expense-new',
        component: () => import('@/views/OrderEditView.vue'),
        meta: { title: '新增费用报销单', permission: 'order:create' },
      },
      {
        path: 'approvals/todo',
        name: 'approvals-todo',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'todo' },
        meta: { title: '待办', permission: 'order:view' },
      },
      {
        path: 'approvals/done',
        name: 'approvals-done',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'done' },
        meta: { title: '已办', permission: 'order:view' },
      },
      {
        path: 'approvals/cc',
        name: 'approvals-cc',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'cc' },
        meta: { title: '抄送', permission: 'order:view' },
      },
      {
        path: 'approvals/initiated',
        name: 'approvals-initiated',
        component: () => import('@/views/OrderListView.vue'),
        props: { mode: 'initiated' },
        meta: { title: '已发起', permission: 'order:view' },
      },
      {
        path: 'orders/:id',
        name: 'order-detail',
        component: () => import('@/views/OrderDetailView.vue'),
        meta: { title: '单据详情', permission: 'order:view' },
      },
      {
        path: 'reference',
        name: 'reference',
        component: () => import('@/views/ReferenceListView.vue'),
        meta: { title: '参考数据', permission: 'order:view' },
      },
      {
        path: 'workflows',
        name: 'workflows',
        component: () => import('@/views/WorkflowListView.vue'),
        meta: { title: '流程定义', permission: 'workflow:list' },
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
  if (auth.hasPerm('order:view')) {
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

  if (to.meta.permission && !auth.hasPerm(to.meta.permission)) {
    return firstAccessibleRoute()
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · 审批 Agent` : '审批 Agent'
})

export default router
