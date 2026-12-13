import { request } from './http'
import type { ConfigPayload, ConfigView, PageResult } from '@/types'

export function fetchConfigs(params: { page: number; size: number; keyword?: string }) {
  return request<PageResult<ConfigView>>({ url: '/system/configs', method: 'get', params })
}

export function createConfig(payload: ConfigPayload) {
  return request<number>({ url: '/system/configs', method: 'post', data: payload })
}

export function updateConfig(id: number, payload: ConfigPayload) {
  return request<void>({ url: `/system/configs/${id}`, method: 'put', data: payload })
}

export function deleteConfig(id: number) {
  return request<void>({ url: `/system/configs/${id}`, method: 'delete' })
}
