import { request } from './http'
import type { AdminSessionView } from '@/types'

export function fetchAdminSessions() {
  return request<AdminSessionView[]>({ url: '/system/sessions', method: 'get' })
}

export function kickAdminSession(id: string) {
  return request<void>({ url: `/system/sessions/${id}`, method: 'delete' })
}
