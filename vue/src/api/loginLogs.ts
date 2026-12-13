import { download, request } from './http'
import type { LoginLogView, PageResult } from '@/types'

export interface LoginLogQuery {
  page: number
  size: number
  username?: string
  result?: string
  startTime?: string
  endTime?: string
}

export type LoginLogFilter = Omit<LoginLogQuery, 'page' | 'size'>

export function fetchLoginLogs(params: LoginLogQuery) {
  return request<PageResult<LoginLogView>>({ url: '/system/login-logs', method: 'get', params })
}

export function exportLoginLogs(params: LoginLogFilter) {
  return download('/system/login-logs/export', params)
}
