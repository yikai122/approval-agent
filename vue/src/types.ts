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
  roles: string[]
  permissions: string[]
}

export interface LoginResult {
  passwordChangeRequired: boolean
  user?: CurrentUser
}

export interface UserView {
  id: number
  username: string
  nickname?: string
  employeeNo?: string
  email?: string
  phone?: string
  departmentId?: number
  departmentName?: string
  avatar?: string
  description?: string
  status: number
  mustChangePassword?: boolean
  roles: RoleBrief[]
  postIds?: number[]
  postNames?: string[]
  lastLoginAt?: string
  createdAt?: string
}

export interface RoleView {
  id: number
  code: string
  name: string
  status: number
  sort: number
  builtIn: boolean
  dataScope: string
  description?: string
  userCount: number
  deptIds: number[]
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
  parentId?: number
  code: string
  name: string
  managerId?: number
  managerName?: string
  status?: number
  description?: string
  order: number
  userCount: number
  createdAt?: string
}

export interface DepartmentPayload {
  code: string
  name: string
  parentId?: number
  managerId?: number
  status?: number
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
  unit?: string
  spec?: string
  categoryCode?: string
  materialCode?: string
  taxRate?: number
  amountExTax?: number
  taxAmount?: number
  discountAmount?: number
  assetFlag?: boolean
  expenseDate?: string
}

export interface OrderHeaderView {
  id: number
  orderNo: string
  title: string
  orderType: string
  reason?: string
  totalAmount?: number
  amountExTax?: number
  taxAmount?: number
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
  invoiceNo?: string
  invoiceDate?: string
  budgetId?: number
  costCenter?: string
  projectCode?: string
  paymentMethod?: string
  urgency?: string
  attachmentCount?: number
  relatedOrderNo?: string
  vendorId?: number
  vendorName?: string
  purchaseMode?: string
  expectArrivalDate?: string
  contractNo?: string
  paymentTerms?: string
  expenseCategory?: string
  expenseDate?: string
  payeeName?: string
  payeeAccount?: string
  reimbursementType?: string
  loanOffsetAmount?: number
  items: OrderItemView[]
  tasks: OrderTaskView[]
}

export interface OrderItemPayload {
  itemName: string
  description?: string
  quantity: number
  unitPrice: number
  unit?: string
  spec?: string
  categoryCode?: string
  materialCode?: string
  taxRate?: number
  discountAmount?: number
  assetFlag?: boolean
  expenseDate?: string
}

export interface OrderCreatePayload {
  title: string
  orderType: string
  reason?: string
  invoiceNo?: string
  invoiceDate?: string
  relatedOrderNo?: string
  costCenter?: string
  projectCode?: string
  paymentMethod?: string
  urgency?: string
  budgetId?: number
  vendorId?: number
  purchaseMode?: string
  expectArrivalDate?: string
  contractNo?: string
  paymentTerms?: string
  expenseCategory?: string
  expenseDate?: string
  payeeName?: string
  payeeAccount?: string
  reimbursementType?: string
  loanOffsetAmount?: number
  attachmentCount?: number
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
  employeeNo?: string
  email?: string
  phone?: string
  avatar?: string
  description?: string
  departmentId?: number
  status?: number
  roleIds?: number[]
  postIds?: number[]
}

export interface RolePayload {
  code: string
  name: string
  description?: string
  status?: number
  sort?: number
  dataScope?: string
  deptIds?: number[]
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

export interface NodeParticipantView {
  id: number
  ruleType: 'USER' | 'DEPT' | 'ROLE'
  sourceId?: number
  sourceName?: string
  deptScope: 'MANAGER' | 'ALL'
  allowSelfApproval: boolean
  priority: number
  status: number
}

export interface NodeLibraryView {
  id: number
  code: string
  name: string
  executorType: 'MANUAL' | 'AGENT'
  description?: string
  config: string
  status: number
  participants: NodeParticipantView[]
}

export interface NodeParticipantPayload {
  ruleType: 'USER' | 'DEPT' | 'ROLE'
  sourceId?: number
  deptScope: 'MANAGER' | 'ALL'
  allowSelfApproval: boolean
  priority?: number
}

export interface NodeLibraryPayload {
  code: string
  name: string
  executorType: 'MANUAL' | 'AGENT'
  description?: string
  config?: string
  status: number
  participants: NodeParticipantPayload[]
}

export interface FlowPackagePayload {
  code: string
  name: string
  orderType: 'PURCHASE' | 'EXPENSE_REIMBURSEMENT'
  description?: string
}

export interface WorkflowActivityPayload {
  nodeCode: string
  nodeType: 'SUBMIT' | 'END' | 'NODE'
  name: string
  order?: number
  nodeId?: number
  config?: string
}

export interface WorkflowTransitionPayload {
  fromNodeCode: string
  toNodeCode: string
  conditionType: string
  conditionExpr?: string
  priority?: number
}

export interface WorkflowVersionPayload {
  startNodeCode: string
  activities: WorkflowActivityPayload[]
  transitions: WorkflowTransitionPayload[]
}

export interface WorkflowVersionView {
  versionId: number
  flowId: number
  versionNo: number
  status: string
  startNodeCode: string
  activities: WorkflowActivityPayload[]
  transitions: WorkflowTransitionPayload[]
}

export interface AuditLogView {
  id: number
  createdTime: string
  category: string
  eventType: string
  module?: string
  action?: string
  actorId?: number
  actorName?: string
  targetType?: string
  targetId?: string
  result: string
  httpStatus?: number
  durationMs?: number
  ip?: string
  userAgent?: string
  requestMethod?: string
  requestUri?: string
  traceId?: string
  errorCode?: string
  errorMsg?: string
  detail?: string
  extra?: string
}

export interface PostView {
  id: number
  code: string
  name: string
  sort: number
  status: number
  description?: string
  createdAt?: string
}

export interface PostPayload {
  code: string
  name: string
  sort?: number
  status?: number
  description?: string
}

export interface DictTypeView {
  id: number
  dictType: string
  name: string
  status: number
  description?: string
  createdAt?: string
}

export interface DictTypePayload {
  dictType: string
  name: string
  status?: number
  description?: string
}

export interface DictDataView {
  id: number
  typeId: number
  label: string
  value: string
  sort: number
  status: number
  description?: string
}

export interface DictDataPayload {
  typeId: number
  label: string
  value: string
  sort?: number
  status?: number
  description?: string
}

export interface ConfigView {
  id: number
  configKey: string
  configValue?: string
  name: string
  status: number
  description?: string
  updatedAt?: string
}

export interface ConfigPayload {
  configKey: string
  configValue?: string
  name: string
  status?: number
  description?: string
}

export interface PermissionNode {
  id: number
  parentId?: number
  name: string
  type: string
  code?: string
  routePath?: string
  component?: string
  icon?: string
  visible?: boolean
  status?: number
  module?: string
  description?: string
  sort?: number
  children?: PermissionNode[]
}

export interface PermissionPayload {
  parentId?: number
  name: string
  type: string
  code?: string
  routePath?: string
  component?: string
  icon?: string
  visible?: boolean
  status?: number
  module?: string
  description?: string
  sort?: number
}

export interface LoginLogView {
  id: number
  username: string
  userId?: number
  ip?: string
  userAgent?: string
  result: string
  message?: string
  loginTime: string
}

export interface AdminSessionView {
  id: string
  userId: number
  username: string
  ip?: string
  userAgent?: string
  loginTime: string
  lastAccessTime?: string
  expiresTime: string
}
