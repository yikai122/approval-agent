import { request } from './http'
import type { DepartmentPayload, DepartmentView } from '@/types'

export function fetchDepartments() {
  return request<DepartmentView[]>({ url: '/system/departments', method: 'get' })
}

export function createDepartment(payload: DepartmentPayload) {
  return request<number>({ url: '/system/departments', method: 'post', data: payload })
}

export function updateDepartment(id: number, payload: DepartmentPayload) {
  return request<void>({ url: `/system/departments/${id}`, method: 'put', data: payload })
}

export function deleteDepartment(id: number) {
  return request<void>({ url: `/system/departments/${id}`, method: 'delete' })
}
