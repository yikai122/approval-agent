<script setup lang="ts">
import { computed, nextTick, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Key, Lock } from '@element-plus/icons-vue'
import QRCode from 'qrcode'
import { disableMfa, enableMfa, setupMfa } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'
import type { MfaSetup } from '@/types'

const auth = useAuthStore()

const setupVisible = ref(false)
const disableVisible = ref(false)
const saving = ref(false)
const setup = ref<MfaSetup | null>(null)
const canvasRef = ref<HTMLCanvasElement | null>(null)
const codeRef = ref<FormInstance>()
const codeForm = reactive({ code: '' })
const disableForm = reactive({ password: '', code: '' })
const disableRules: FormRules = {
  password: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  code: [
    { required: true, message: '请输入动态验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '6 位数字', trigger: 'blur' },
  ],
}
const codeRules: FormRules = {
  code: [
    { required: true, message: '请输入动态验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '6 位数字', trigger: 'blur' },
  ],
}

const mfaEnabled = computed(() => auth.user?.mfaEnabled ?? false)

async function openSetup() {
  saving.value = true
  try {
    setup.value = await setupMfa()
    codeForm.code = ''
    setupVisible.value = true
    await nextTick()
    if (canvasRef.value && setup.value) {
      await QRCode.toCanvas(canvasRef.value, setup.value.otpauthUri, {
        width: 200,
        margin: 1,
      })
    }
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function confirmEnable() {
  if (!codeRef.value) {
    return
  }
  const valid = await codeRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    await enableMfa(codeForm.code)
    await auth.refresh()
    setupVisible.value = false
    ElMessage.success('已开启双因素认证')
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

function openDisable() {
  disableForm.password = ''
  disableForm.code = ''
  disableVisible.value = true
}

async function confirmDisable() {
  saving.value = true
  try {
    await disableMfa(disableForm.password, disableForm.code)
    await auth.refresh()
    disableVisible.value = false
    ElMessage.success('已关闭双因素认证')
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    saving.value = false
  }
}

async function copySecret() {
  if (!setup.value) {
    return
  }
  try {
    await navigator.clipboard.writeText(setup.value.secret)
    ElMessage.success('密钥已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选择文本')
  }
}
</script>

<template>
  <div class="account">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>账号信息</span>
        </div>
      </template>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
        <el-descriptions-item label="昵称">{{ auth.user?.nickname || '-' }}</el-descriptions-item>
        <el-descriptions-item label="角色">
          <el-tag v-for="role in auth.user?.roles" :key="role" size="small" class="tag">{{ role }}</el-tag>
          <span v-if="!auth.user?.roles?.length" class="muted">无</span>
        </el-descriptions-item>
        <el-descriptions-item label="权限数">{{ auth.user?.permissions.length ?? 0 }}</el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>双因素认证（TOTP）</span>
          <el-tag :type="mfaEnabled ? 'success' : 'info'" size="small">
            {{ mfaEnabled ? '已开启' : '未开启' }}
          </el-tag>
        </div>
      </template>
      <p class="muted">
        开启后登录需要额外输入身份验证器（如 Google Authenticator、Microsoft Authenticator）中的 6 位动态码。
        管理员账号必须开启。
      </p>
      <el-button v-if="!mfaEnabled" type="primary" :icon="Key" :loading="saving" @click="openSetup">
        开启双因素认证
      </el-button>
      <el-button v-else type="danger" plain :icon="Lock" @click="openDisable">关闭双因素认证</el-button>
    </el-card>

    <el-dialog v-model="setupVisible" title="开启双因素认证" width="460px" destroy-on-close>
      <div class="setup-body">
        <p class="muted">用身份验证器扫描二维码；无法扫码时手动输入下方密钥。</p>
        <canvas ref="canvasRef" class="qr" />
        <div class="secret-row">
          <code>{{ setup?.secret }}</code>
          <el-button link type="primary" @click="copySecret">复制</el-button>
        </div>
        <el-form ref="codeRef" :model="codeForm" :rules="codeRules" label-width="88px">
          <el-form-item label="动态验证码" prop="code">
            <el-input v-model="codeForm.code" maxlength="6" placeholder="000000" />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="setupVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="confirmEnable">确认开启</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="disableVisible" title="关闭双因素认证" width="420px" destroy-on-close>
      <el-form :model="disableForm" :rules="disableRules" label-width="88px">
        <el-form-item label="当前密码" prop="password">
          <el-input v-model="disableForm.password" type="password" show-password />
        </el-form-item>
        <el-form-item label="动态验证码" prop="code">
          <el-input v-model="disableForm.code" maxlength="6" placeholder="000000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="disableVisible = false">取消</el-button>
          <el-button type="danger" :loading="saving" @click="confirmDisable">确认关闭</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.account {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  font-weight: 600;
}

.tag {
  margin-right: 6px;
}

.setup-body {
  text-align: center;
}

.qr {
  margin: 8px 0 12px;
}

.secret-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-bottom: 16px;
  word-break: break-all;
}

.secret-row code {
  background: #f4f6f9;
  padding: 6px 10px;
  border-radius: 6px;
  font-size: 13px;
}
</style>
