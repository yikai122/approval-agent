import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { fetchMe, fetchMenus, login as apiLogin, logout as apiLogout } from '@/api/auth'
import { resetCsrf } from '@/api/http'
import type { CurrentUser, LoginResult, PermissionNode } from '@/types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<CurrentUser | null>(null)
  const menus = ref<PermissionNode[]>([])
  const ready = ref(false)
  /** 管理员重置密码后，后端要求先改密才能访问业务接口 */
  const passwordChangeRequired = ref(false)

  const isAuthenticated = computed(() => user.value !== null)

  function flattenMenuPaths(nodes: PermissionNode[]): string[] {
    return nodes.flatMap((node) => [
      ...(node.routePath ? [node.routePath] : []),
      ...(node.children ? flattenMenuPaths(node.children) : []),
    ])
  }

  const menuPaths = computed(() => new Set(flattenMenuPaths(menus.value)))

  function hasMenu(path: string): boolean {
    // 菜单尚未加载时按“可见”兜底，避免刷新瞬间菜单全部消失
    if (menus.value.length === 0) {
      return true
    }
    return menuPaths.value.has(path)
  }

  function hasPerm(code: string): boolean {
    return user.value?.permissions?.includes(code) ?? false
  }

  function hasAnyPerm(codes: string[]): boolean {
    return codes.some((code) => hasPerm(code))
  }

  async function loadMe(): Promise<void> {
    if (ready.value) {
      return
    }
    try {
      user.value = await fetchMe()
      await loadMenus()
    } catch {
      user.value = null
    } finally {
      ready.value = true
    }
  }

  async function refresh(): Promise<void> {
    try {
      user.value = await fetchMe()
      await loadMenus()
    } catch {
      user.value = null
    } finally {
      ready.value = true
    }
  }

  async function loadMenus(): Promise<void> {
    try {
      menus.value = await fetchMenus()
    } catch {
      menus.value = []
    }
  }

  async function login(username: string, password: string, captchaCode?: string): Promise<LoginResult> {
    const result = await apiLogin(username, password, captchaCode)
    user.value = result.user ?? null
    ready.value = true
    passwordChangeRequired.value = result.passwordChangeRequired === true
    if (user.value) {
      await loadMenus()
    }
    return result
  }

  function clearPasswordRequirement(): void {
    passwordChangeRequired.value = false
  }

  async function logout(): Promise<void> {
    try {
      await apiLogout()
    } finally {
      clear()
    }
  }

  function clear(): void {
    user.value = null
    menus.value = []
    ready.value = true
    passwordChangeRequired.value = false
    resetCsrf()
  }

  return {
    user,
    menus,
    ready,
    passwordChangeRequired,
    isAuthenticated,
    hasPerm,
    hasAnyPerm,
    hasMenu,
    loadMe,
    refresh,
    login,
    logout,
    clear,
    clearPasswordRequirement,
  }
})
