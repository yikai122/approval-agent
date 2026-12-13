import { request } from './http'
import type { PageResult, UserPayload, UserView } from '@/types'

export function fetchUsers(params: { page: number; size: number; keyword?: string }) {
  return request<PageResult<UserView>>({
    url: '/system/users',
    method: 'get',
    params,
  })
}

export function fetchUser(id: number) {
  return request<UserView>({ url: `/system/users/${id}`, method: 'get' })
}

export function createUser(payload: UserPayload) {
  return request<number>({ url: '/system/users', method: 'post', data: payload })
}

export function updateUser(id: number, payload: UserPayload) {
  return request<void>({ url: `/system/users/${id}`, method: 'put', data: payload })
}

export function deleteUser(id: number) {
  return request<void>({ url: `/system/users/${id}`, method: 'delete' })
}

export function resetUserPassword(id: number, password: string) {
  return request<void>({
    url: `/system/users/${id}/password`,
    method: 'put',
    data: { password },
  })
}

export function unlockUser(id: number) {
  return request<void>({ url: `/system/users/${id}/unlock`, method: 'put' })
}
