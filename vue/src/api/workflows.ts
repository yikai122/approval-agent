import { request } from './http'
import type {
  FlowPackagePayload,
  WorkflowDetail,
  WorkflowSummary,
  WorkflowVersionPayload,
  WorkflowVersionView,
} from '@/types'

export function fetchWorkflows() {
  return request<WorkflowSummary[]>({ url: '/workflows', method: 'get' })
}

export function fetchWorkflow(id: number) {
  return request<WorkflowDetail>({ url: `/workflows/${id}`, method: 'get' })
}

export function disableWorkflow(id: number) {
  return request<void>({ url: `/workflows/${id}/disable`, method: 'post' })
}

export function createWorkflow(payload: FlowPackagePayload) {
  return request<number>({ url: '/workflows', method: 'post', data: payload })
}

export function createVersion(flowId: number) {
  return request<number>({ url: `/workflows/${flowId}/versions`, method: 'post' })
}

export function fetchVersion(versionId: number) {
  return request<WorkflowVersionView>({ url: `/workflows/versions/${versionId}`, method: 'get' })
}

export function saveVersion(versionId: number, payload: WorkflowVersionPayload) {
  return request<void>({ url: `/workflows/versions/${versionId}`, method: 'put', data: payload })
}

export function publishVersion(versionId: number) {
  return request<void>({ url: `/workflows/versions/${versionId}/publish`, method: 'post' })
}
