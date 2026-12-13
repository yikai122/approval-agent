import { download, request } from './http'
import type { AuditLogView, PageResult } from '@/types'

export interface AuditLogQuery {
  page: number
  size: number
  category?: string
  eventType?: string
  module?: string
  action?: string
  actorName?: string
  targetType?: string
  targetId?: string
  result?: string
  traceId?: string
  startTime?: string
  endTime?: string
}

export type AuditLogFilter = Omit<AuditLogQuery, 'page' | 'size'>

export function fetchAuditLogs(params: AuditLogQuery) {
  return request<PageResult<AuditLogView>>({
    url: '/audit/logs',
    method: 'get',
    params,
  })
}

export function exportAuditLogs(params: AuditLogFilter) {
  return download('/audit/logs/export', params)
}
