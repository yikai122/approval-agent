import { request } from './http'
import type { RefBudgetView, RefInvoiceView, RefPolicyView, RefVendorView } from '@/types'

export function fetchVendors(keyword?: string) {
  return request<RefVendorView[]>({ url: '/reference/vendors', method: 'get', params: { keyword } })
}

export function fetchInvoices(vendorId: number) {
  return request<RefInvoiceView[]>({ url: '/reference/invoices', method: 'get', params: { vendorId } })
}

export function fetchBudget(deptId: number, periodCode: string) {
  return request<RefBudgetView | null>({
    url: '/reference/budgets',
    method: 'get',
    params: { deptId, periodCode },
  })
}

/** 预算下拉列表：两个过滤条件都可空。 */
export function fetchBudgets(params: { deptId?: number; periodCode?: string } = {}) {
  return request<RefBudgetView[]>({ url: '/reference/budget-list', method: 'get', params })
}

export function fetchPolicies(policyCode?: string) {
  return request<RefPolicyView[]>({
    url: '/reference/policies',
    method: 'get',
    params: { policyCode },
  })
}
