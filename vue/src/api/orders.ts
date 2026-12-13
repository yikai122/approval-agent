import { request } from './http'
import type { OrderCreatePayload, OrderHeaderView, PageResult } from '@/types'

export function createDraft(payload: OrderCreatePayload) {
  return request<number>({ url: '/orders/draft', method: 'post', data: payload })
}

export function updateDraft(id: number, payload: OrderCreatePayload) {
  return request<void>({ url: `/orders/${id}/draft`, method: 'put', data: payload })
}

export function submitOrder(id: number) {
  return request<void>({ url: `/orders/${id}/submit`, method: 'post' })
}

export function deleteOrder(id: number) {
  return request<void>({ url: `/orders/${id}`, method: 'delete' })
}

export function fetchOrders(params: {
  page: number
  size: number
  status?: string
  orderType?: string
}) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders', method: 'get', params })
}

export function fetchAllOrders(params: {
  page: number
  size: number
  status?: string
  orderType?: string
}) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders/all', method: 'get', params })
}

export function fetchInitiatedOrders(params: {
  page: number
  size: number
  status?: string
  orderType?: string
}) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders/initiated', method: 'get', params })
}

export function fetchTodoOrders(params: { page: number; size: number }) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders/todo', method: 'get', params })
}

export function fetchDoneOrders(params: { page: number; size: number }) {
  return request<PageResult<OrderHeaderView>>({ url: '/orders/done', method: 'get', params })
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
