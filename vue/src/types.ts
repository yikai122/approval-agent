export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface RoleBrief {
  id: number
  code: string
  name: string
}

export interface CurrentUser {
  id: number
  username: string
  nickname?: string
  mfaEnabled: boolean
  roles: string[]
  permissions: string[]
}

export interface LoginResult {
  mfaRequired: boolean
  user?: CurrentUser
}

export interface UserView {
  id: number
  username: string
  nickname?: string
  email?: string
  phone?: string
  departmentId?: number
  departmentName?: string
  status: number
  mfaEnabled: boolean
  roles: RoleBrief[]
  lastLoginAt?: string
  createdAt?: string
}

export interface RoleView {
  id: number
  code: string
  name: string
  description?: string
  userCount: number
  permissionIds: number[]
  createdAt?: string
}

export interface Permission {
  id: number
  code: string
  name: string
  type: string
}

export interface CsrfInfo {
  headerName: string
  token: string
}

export interface MfaSetup {
  secret: string
  otpauthUri: string
}

export interface CaptchaView {
  image: string
  expiresIn: number
}

export interface SessionView {
  id: string
  ip: string
  userAgent: string
  loginAt: number
  lastSeenAt: number
  current: boolean
}

export interface DepartmentView {
  id: number
  code: string
  name: string
  managerId?: number
  managerName?: string
  description?: string
  order: number
  userCount: number
  createdAt?: string
}

export interface DepartmentPayload {
  code: string
  name: string
  managerId?: number
  description?: string
  order?: number
}

export interface OrderTaskView {
  stepNo: number
  nodeName: string
  assigneeId: number
  assigneeName: string
  status: string
  comment?: string
  decidedAt?: string
}

export interface OrderItemView {
  seqNo: number
  itemName: string
  description?: string
  quantity: number
  unitPrice: number
  amount: number
}

export interface OrderHeaderView {
  id: number
  orderNo: string
  title: string
  orderType: string
  reason?: string
  totalAmount?: number
  status: string
  documentStatus: string
  applicantId: number
  applicantName: string
  deptId?: number
  deptName?: string
  currentStep: number
  totalSteps: number
  currentApproverId?: number
  currentApproverName?: string
  submittedAt?: string
  finishedAt?: string
  canApprove: boolean
  canWithdraw: boolean
  items: OrderItemView[]
  tasks: OrderTaskView[]
}

export interface OrderItemPayload {
  itemName: string
  description?: string
  quantity: number
  unitPrice: number
}

export interface OrderCreatePayload {
  title: string
  orderType: string
  reason?: string
  invoiceNo?: string
  items: OrderItemPayload[]
}

export interface WorkflowAssigneeView {
  ruleType: string
  ruleTypeText: string
  sourceId?: number
  sourceName?: string
}

export interface WorkflowNodeView {
  nodeCode: string
  nodeType: string
  name: string
  order: number
  assignees: WorkflowAssigneeView[]
}

export interface WorkflowTransitionView {
  fromNodeCode: string
  toNodeCode: string
  conditionType: string
  priority: number
}

export interface WorkflowSummary {
  id: number
  code: string
  name: string
  orderType: string
  status: number
  description?: string
  versionNo?: number
  publishedAt?: string
  nodeCount: number
}

export interface WorkflowDetail {
  id: number
  code: string
  name: string
  orderType: string
  status: number
  description?: string
  versionNo?: number
  versionStatus?: string
  publishedAt?: string
  nodes: WorkflowNodeView[]
  transitions: WorkflowTransitionView[]
}

export interface UserPayload {
  username?: string
  password?: string
  nickname?: string
  email?: string
  phone?: string
  departmentId?: number
  status?: number
  roleIds?: number[]
}

export interface RolePayload {
  code: string
  name: string
  description?: string
  permissionIds?: number[]
}

export interface RefVendorView {
  id: number
  vendorCode: string
  name: string
  normalizedName: string
  status: number
  isSynthetic: boolean
}

export interface RefInvoiceView {
  id: number
  invoiceNo: string
  vendorId: number
  amount: number
  currency: string
  invoiceDate: string
  status: string
}

export interface RefBudgetView {
  id: number
  deptId: number
  periodCode: string
  totalAmount: number
  usedAmount: number
  versionNo: number
  status: number
}

export interface RefPolicyView {
  id: number
  policyCode: string
  title: string
  versionNo: number
  effectiveFrom: string
  effectiveTo?: string
  status: number
  sourceName: string
}
