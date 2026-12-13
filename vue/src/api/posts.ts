import { request } from './http'
import type { PageResult, PostPayload, PostView } from '@/types'

export function fetchPosts(params: { page: number; size: number; keyword?: string }) {
  return request<PageResult<PostView>>({ url: '/system/posts', method: 'get', params })
}

export function fetchPostOptions() {
  return request<PostView[]>({ url: '/system/posts/options', method: 'get' })
}

export function createPost(payload: PostPayload) {
  return request<number>({ url: '/system/posts', method: 'post', data: payload })
}

export function updatePost(id: number, payload: PostPayload) {
  return request<void>({ url: `/system/posts/${id}`, method: 'put', data: payload })
}

export function deletePost(id: number) {
  return request<void>({ url: `/system/posts/${id}`, method: 'delete' })
}
