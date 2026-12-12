import { request } from './http'
import type { PageResult, Permission, RolePayload, RoleView } from '@/types'

export function fetchRoles(params: { page: number; size: number; keyword?: string }) {
  return request<PageResult<RoleView>>({
    url: '/system/roles',
    method: 'get',
    params,
  })
}

export function fetchRoleOptions() {
  return request<RoleView[]>({ url: '/system/roles/options', method: 'get' })
}

export function fetchPermissions() {
  return request<Permission[]>({ url: '/system/permissions', method: 'get' })
}

export function createRole(payload: RolePayload) {
  return request<number>({ url: '/system/roles', method: 'post', data: payload })
}

export function updateRole(id: number, payload: RolePayload) {
  return request<void>({ url: `/system/roles/${id}`, method: 'put', data: payload })
}

export function deleteRole(id: number) {
  return request<void>({ url: `/system/roles/${id}`, method: 'delete' })
}
