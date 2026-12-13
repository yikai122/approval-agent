import { request } from './http'
import type { CaptchaView, CsrfInfo, CurrentUser, LoginResult, PermissionNode, SessionView } from '@/types'

export function login(username: string, password: string, captchaCode?: string) {
  return request<LoginResult>({
    url: '/auth/login',
    method: 'post',
    data: { username, password, captchaCode },
  })
}

export function fetchMe() {
  return request<CurrentUser>({ url: '/auth/me', method: 'get' })
}

export function fetchMenus() {
  return request<PermissionNode[]>({ url: '/auth/menus', method: 'get' })
}

export function logout() {
  return request<void>({ url: '/auth/logout', method: 'post' })
}

/** 自助改密：必须携带当前密码；成功后其它会话失效。 */
export function changePassword(currentPassword: string, newPassword: string) {
  return request<void>({
    url: '/auth/password',
    method: 'put',
    data: { currentPassword, newPassword },
  })
}

export function fetchCsrfInfo() {
  return request<CsrfInfo>({ url: '/auth/csrf', method: 'get' })
}

export function fetchCaptcha() {
  return request<CaptchaView>({ url: '/auth/captcha', method: 'get' })
}

export function fetchSessions() {
  return request<SessionView[]>({ url: '/auth/sessions', method: 'get' })
}

export function kickSession(id: string) {
  return request<void>({ url: `/auth/sessions/${id}`, method: 'delete' })
}
