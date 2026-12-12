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
  remark?: string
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
  remark?: string
  sortNo: number
  userCount: number
  createdAt?: string
}

export interface DepartmentPayload {
  code: string
  name: string
  managerId?: number
  remark?: string
  sortNo?: number
}

export interface ApprovalStepView {
  stepNo: number
  stepName: string
  approverId: number
  approverName: string
  status: string
  comment?: string
  decidedAt?: string
}

export interface ApprovalLineView {
  lineNo: number
  itemName: string
  description?: string
  quantity: number
  unitPrice: number
  amount: number
}

export interface ApprovalView {
  id: number
  requestNo: string
  title: string
  requestType: string
  content?: string
  amount?: number
  status: string
  documentStatus: string
  applicantId: number
  applicantName: string
  departmentId?: number
  departmentName?: string
  currentStep: number
  totalSteps: number
  currentApproverId?: number
  currentApproverName?: string
  submittedAt?: string
  finishedAt?: string
  canApprove: boolean
  canWithdraw: boolean
  lines: ApprovalLineView[]
  steps: ApprovalStepView[]
}

export interface ApprovalLinePayload {
  itemName: string
  description?: string
  quantity: number
  unitPrice: number
}

export interface ApprovalCreatePayload {
  title: string
  category?: string
  content?: string
  amount?: number
  invoiceNo?: string
  lines?: ApprovalLinePayload[]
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
  remark?: string
  permissionIds?: number[]
}
