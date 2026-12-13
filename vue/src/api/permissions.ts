import { request } from './http'
import type { PermissionNode, PermissionPayload } from '@/types'

export function fetchPermissionTree() {
  return request<PermissionNode[]>({ url: '/system/permissions/tree', method: 'get' })
}

export function createPermission(payload: PermissionPayload) {
  return request<number>({ url: '/system/permissions', method: 'post', data: payload })
}

export function updatePermission(id: number, payload: PermissionPayload) {
  return request<void>({ url: `/system/permissions/${id}`, method: 'put', data: payload })
}

export function deletePermission(id: number) {
  return request<void>({ url: `/system/permissions/${id}`, method: 'delete' })
}
