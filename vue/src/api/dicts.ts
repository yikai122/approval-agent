import { request } from './http'
import type {
  DictDataPayload,
  DictDataView,
  DictTypePayload,
  DictTypeView,
  PageResult,
} from '@/types'

export function fetchDictTypes(params: { page: number; size: number; keyword?: string }) {
  return request<PageResult<DictTypeView>>({ url: '/system/dicts/types', method: 'get', params })
}

export function fetchDictTypeOptions() {
  return request<DictTypeView[]>({ url: '/system/dicts/types/options', method: 'get' })
}

export function createDictType(payload: DictTypePayload) {
  return request<number>({ url: '/system/dicts/types', method: 'post', data: payload })
}

export function updateDictType(id: number, payload: DictTypePayload) {
  return request<void>({ url: `/system/dicts/types/${id}`, method: 'put', data: payload })
}

export function deleteDictType(id: number) {
  return request<void>({ url: `/system/dicts/types/${id}`, method: 'delete' })
}

export function fetchDictData(typeId: number) {
  return request<DictDataView[]>({ url: `/system/dicts/types/${typeId}/data`, method: 'get' })
}

export function createDictData(payload: DictDataPayload) {
  return request<number>({ url: '/system/dicts/data', method: 'post', data: payload })
}

export function updateDictData(id: number, payload: DictDataPayload) {
  return request<void>({ url: `/system/dicts/data/${id}`, method: 'put', data: payload })
}

export function deleteDictData(id: number) {
  return request<void>({ url: `/system/dicts/data/${id}`, method: 'delete' })
}
