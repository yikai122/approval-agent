import { request } from './http'
import type { OrderCreatePayload, OrderHeaderView, PageResult } from '@/types'

export function createOrder(payload: OrderCreatePayload) {
  return request<number>({ url: '/orders', method: 'post', data: payload })
}

export function fetchMyOrders(params: { page: number; size: number; status?: string; orderType?: string }) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders', method: 'get', params })
}

export function fetchTodoOrders(params: { page: number; size: number }) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders/todo', method: 'get', params })
}

export function fetchOrder(id: number) {
  return request<OrderHeaderView>({ url: `/orders/${id}`, method: 'get' })
}

export function approveOrder(id: number, comment?: string) {
  return request<void>({ url: `/orders/${id}/approve`, method: 'post', data: { comment } })
}

export function rejectOrder(id: number, comment: string) {
  return request<void>({ url: `/orders/${id}/reject`, method: 'post', data: { comment } })
}

export function withdrawOrder(id: number) {
  return request<void>({ url: `/orders/${id}/withdraw`, method: 'post' })
}
