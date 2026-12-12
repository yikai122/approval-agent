import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { fetchMe, login as apiLogin, logout as apiLogout, verifyMfa as apiVerifyMfa } from '@/api/auth'
import { resetCsrf } from '@/api/http'
import type { CurrentUser, LoginResult } from '@/types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<CurrentUser | null>(null)
  const ready = ref(false)

  const isAuthenticated = computed(() => user.value !== null)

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
    } catch {
      user.value = null
    } finally {
      ready.value = true
    }
  }

  async function refresh(): Promise<void> {
    try {
      user.value = await fetchMe()
    } catch {
      user.value = null
    } finally {
      ready.value = true
    }
  }

  async function login(username: string, password: string, captchaCode?: string): Promise<LoginResult> {
    const result = await apiLogin(username, password, captchaCode)
    if (!result.mfaRequired) {
      user.value = result.user ?? null
      ready.value = true
    }
    return result
  }

  async function verifyMfa(code: string): Promise<LoginResult> {
    const result = await apiVerifyMfa(code)
    user.value = result.user ?? null
    ready.value = true
    return result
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
    ready.value = true
    resetCsrf()
  }

  return {
    user,
    ready,
    isAuthenticated,
    hasPerm,
    hasAnyPerm,
    loadMe,
    refresh,
    login,
    verifyMfa,
    logout,
    clear,
  }
})
