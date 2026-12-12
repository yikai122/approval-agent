import { request } from './http'
import type { ApprovalCreatePayload, ApprovalView, PageResult } from '@/types'

export function createApproval(payload: ApprovalCreatePayload) {
  return request<number>({ url: '/approvals', method: 'post', data: payload })
}

export function fetchMyApprovals(params: {
  page: number
  size: number
  status?: string
}) {
  return request<PageResult<ApprovalView>>({ url: '/approvals', method: 'get', params })
}

export function fetchTodoApprovals(params: { page: number; size: number }) {
  return request<PageResult<ApprovalView>>({ url: '/approvals/todo', method: 'get', params })
}

export function fetchApproval(id: number) {
  return request<ApprovalView>({ url: `/approvals/${id}`, method: 'get' })
}

export function approveApproval(id: number, comment?: string) {
  return request<void>({ url: `/approvals/${id}/approve`, method: 'post', data: { comment } })
}

export function rejectApproval(id: number, comment: string) {
  return request<void>({ url: `/approvals/${id}/reject`, method: 'post', data: { comment } })
}

export function withdrawApproval(id: number) {
  return request<void>({ url: `/approvals/${id}/withdraw`, method: 'post' })
}
