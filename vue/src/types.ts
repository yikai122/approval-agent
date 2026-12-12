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

export interface UserPayload {
  username?: string
  password?: string
  nickname?: string
  email?: string
  phone?: string
  status?: number
  roleIds?: number[]
}

export interface RolePayload {
  code: string
  name: string
  remark?: string
  permissionIds?: number[]
}
