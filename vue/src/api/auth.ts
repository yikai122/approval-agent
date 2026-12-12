import { request } from './http'
import type { CaptchaView, CsrfInfo, CurrentUser, LoginResult, MfaSetup, SessionView } from '@/types'

export function login(username: string, password: string, captchaCode?: string) {
  return request<LoginResult>({
    url: '/auth/login',
    method: 'post',
    data: { username, password, captchaCode },
  })
}

export function verifyMfa(code: string) {
  return request<LoginResult>({
    url: '/auth/login/mfa',
    method: 'post',
    data: { code },
  })
}

export function fetchMe() {
  return request<CurrentUser>({ url: '/auth/me', method: 'get' })
}

export function logout() {
  return request<void>({ url: '/auth/logout', method: 'post' })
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

export function setupMfa() {
  return request<MfaSetup>({ url: '/auth/mfa/setup', method: 'post' })
}

export function enableMfa(code: string) {
  return request<void>({ url: '/auth/mfa/enable', method: 'post', data: { code } })
}

export function disableMfa(password: string, code: string) {
  return request<void>({
    url: '/auth/mfa/disable',
    method: 'post',
    data: { password, code },
  })
}
