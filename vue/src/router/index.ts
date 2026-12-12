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
    redirect: '/approvals',
    children: [
      {
        path: 'approvals',
        name: 'approvals-mine',
        component: () => import('@/views/ApprovalListView.vue'),
        props: { mode: 'mine' },
        meta: { title: '我的申请', permission: 'approval:view' },
      },
      {
        path: 'approvals/todo',
        name: 'approvals-todo',
        component: () => import('@/views/ApprovalListView.vue'),
        props: { mode: 'todo' },
        meta: { title: '待我审批', permission: 'approval:view' },
      },
      {
        path: 'approvals/:id',
        name: 'approval-detail',
        component: () => import('@/views/ApprovalDetailView.vue'),
        meta: { title: '审批详情', permission: 'approval:view' },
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
  if (auth.hasPerm('approval:view')) {
    return '/approvals'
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
