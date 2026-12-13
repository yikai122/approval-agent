import { request } from './http'
import type { NodeLibraryPayload, NodeLibraryView } from '@/types'

export function fetchNodes() {
  return request<NodeLibraryView[]>({ url: '/workflow-nodes', method: 'get' })
}

export function fetchNode(id: number) {
  return request<NodeLibraryView>({ url: `/workflow-nodes/${id}`, method: 'get' })
}

export function createNode(payload: NodeLibraryPayload) {
  return request<number>({ url: '/workflow-nodes', method: 'post', data: payload })
}

export function updateNode(id: number, payload: NodeLibraryPayload) {
  return request<void>({ url: `/workflow-nodes/${id}`, method: 'put', data: payload })
}

export function deleteNode(id: number) {
  return request<void>({ url: `/workflow-nodes/${id}`, method: 'delete' })
}
