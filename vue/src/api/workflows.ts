import { request } from './http'
import type { WorkflowDetail, WorkflowSummary } from '@/types'

export function fetchWorkflows() {
  return request<WorkflowSummary[]>({ url: '/workflows', method: 'get' })
}

export function fetchWorkflow(id: number) {
  return request<WorkflowDetail>({ url: `/workflows/${id}`, method: 'get' })
}

export function disableWorkflow(id: number) {
  return request<void>({ url: `/workflows/${id}/disable`, method: 'post' })
}
