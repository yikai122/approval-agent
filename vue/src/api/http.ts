import axios, { type AxiosRequestConfig } from 'axios'
import type { ApiEnvelope, CsrfInfo } from '@/types'

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api'

export class ApiError extends Error {
  readonly code: number
  readonly status: number

  constructor(message: string, code: number, status: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

let csrfToken = ''
let csrfHeader = 'X-XSRF-TOKEN'
let unauthorizedHandler: (() => void) | null = null

export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

const instance = axios.create({
  baseURL,
  withCredentials: true,
  timeout: 20000,
})

async function loadCsrf(): Promise<void> {
  const { data } = await axios.get<ApiEnvelope<CsrfInfo>>(`${baseURL}/auth/csrf`, {
    withCredentials: true,
  })
  if (data.code === 0 && data.data) {
    csrfToken = data.data.token
    csrfHeader = data.data.headerName
  }
}

export function resetCsrf(): void {
  csrfToken = ''
}

instance.interceptors.request.use(async (config) => {
  const method = (config.method ?? 'get').toUpperCase()
  const safe = ['GET', 'HEAD', 'OPTIONS'].includes(method)
  if (!safe) {
    if (!csrfToken) {
      await loadCsrf()
    }
    config.headers.set(csrfHeader, csrfToken)
  }
  return config
})

instance.interceptors.response.use(
  (response) => response,
  async (error) => {
    const status = error.response?.status ?? 0
    const config = error.config as (AxiosRequestConfig & { __csrfRetried?: boolean }) | undefined
    const url: string = config?.url ?? ''

    // CSRF 过期：刷新后重试一次
    if (status === 403 && config && !config.__csrfRetried && !url.includes('/auth/login')) {
      config.__csrfRetried = true
      resetCsrf()
      await loadCsrf()
      return instance.request(config)
    }

    if (status === 401 && !url.includes('/auth/login')) {
      unauthorizedHandler?.()
    }

    const body = error.response?.data as ApiEnvelope<unknown> | undefined
    const message = body?.message || error.message || '网络异常'
    throw new ApiError(message, body?.code ?? status, status)
  },
)

export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await instance.request<ApiEnvelope<T>>(config)
  const body = response.data
  if (body.code !== 0) {
    throw new ApiError(body.message, body.code, response.status)
  }
  return body.data
}

export async function ensureCsrf(): Promise<void> {
  if (!csrfToken) {
    await loadCsrf()
  }
}

/** 下载只读导出文件（审计/登录日志 CSV）。 */
export async function download(path: string, params: Record<string, unknown> = {}): Promise<Blob> {
  const response = await instance.get(path, { params, responseType: 'blob' })
  return response.data as Blob
}
