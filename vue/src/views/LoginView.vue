<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import { fetchCaptcha } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { CaptchaView } from '@/types'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const formRef = ref<FormInstance>()
const loading = ref(false)
const step = ref<'credentials' | 'mfa'>('credentials')
const mfaCode = ref('')

const form = reactive({
  username: '',
  password: '',
})

// 验证码：连续失败 2 次后出现，服务端也会强制校验
const failCount = ref(0)
const captcha = ref<CaptchaView | null>(null)
const captchaCode = ref('')
const captchaLoading = ref(false)
const captchaRequired = ref(false)

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

function redirectAfterLogin() {
  const target = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  void router.replace(target.startsWith('/') ? target : '/')
}

async function loadCaptcha() {
  captchaLoading.value = true
  try {
    captcha.value = await fetchCaptcha()
    captchaCode.value = ''
  } catch {
    captcha.value = null
  } finally {
    captchaLoading.value = false
  }
}

async function requireCaptcha() {
  if (!captchaRequired.value) {
    captchaRequired.value = true
  }
  await loadCaptcha()
}

function resetCaptcha() {
  failCount.value = 0
  captchaRequired.value = false
  captcha.value = null
  captchaCode.value = ''
}

async function submit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  if (captchaRequired.value && !captchaCode.value.trim()) {
    ElMessage.warning('请输入图形验证码')
    return
  }
  loading.value = true
  try {
    const result = await auth.login(form.username, form.password, captchaCode.value.trim() || undefined)
    resetCaptcha()
    if (result.mfaRequired) {
      step.value = 'mfa'
      ElMessage.info('该账号已开启双因素认证')
      return
    }
    redirectAfterLogin()
  } catch (error) {
    const code = error instanceof ApiError ? error.code : 0
    ElMessage.error((error as Error).message)
    failCount.value += 1
    // 4002 表示服务端要求验证码；本地连续失败 2 次也提前展示
    if (code === 4002 || failCount.value >= 2) {
      await requireCaptcha()
    } else if (captchaRequired.value) {
      await loadCaptcha()
    }
  } finally {
    loading.value = false
  }
}

async function submitMfa() {
  if (!/^\d{6}$/.test(mfaCode.value)) {
    ElMessage.warning('请输入 6 位数字动态验证码')
    return
  }
  loading.value = true
  try {
    await auth.verifyMfa(mfaCode.value)
    redirectAfterLogin()
  } catch (error) {
    ElMessage.error((error as Error).message)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <div class="logo">审</div>
        <div>
          <h1>审批 Agent</h1>
          <p class="muted">企业审批审核工作台</p>
        </div>
      </div>

      <el-form
        v-if="step === 'credentials'"
        ref="formRef"
        :model="form"
        :rules="rules"
        size="large"
        @submit.prevent="submit"
      >
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="用户名" :prefix-icon="User" autocomplete="username" />
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            :prefix-icon="Lock"
            show-password
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-form-item v-if="captchaRequired" class="captcha-item">
          <div class="captcha-row">
            <el-input
              v-model="captchaCode"
              maxlength="4"
              placeholder="验证码"
              autocomplete="off"
              @keyup.enter="submit"
            />
            <button
              type="button"
              class="captcha-image"
              :title="'看不清？点击刷新'"
              @click="loadCaptcha"
            >
              <img v-if="captcha && !captchaLoading" :src="captcha.image" alt="验证码" />
              <span v-else class="captcha-loading">加载中</span>
            </button>
          </div>
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="submit">登 录</el-button>
      </el-form>

      <el-form v-else size="large" @submit.prevent="submitMfa">
        <el-alert
          type="info"
          :closable="false"
          title="请输入身份验证器中的 6 位动态验证码"
          class="mfa-tip"
        />
        <el-input
          v-model="mfaCode"
          maxlength="6"
          placeholder="000000"
          class="mfa-input"
          @keyup.enter="submitMfa"
        />
        <el-button type="primary" class="submit" :loading="loading" @click="submitMfa">验 证</el-button>
        <el-button link class="back" @click="step = 'credentials'">返回使用密码登录</el-button>
      </el-form>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at 20% 20%, #e8eefb 0, #f4f6f9 45%, #eef2f7 100%);
  padding: 24px;
}

.login-card {
  width: 100%;
  max-width: 400px;
  background: #fff;
  border-radius: 14px;
  padding: 36px 32px 32px;
  box-shadow: 0 18px 50px rgba(31, 42, 61, 0.12);
}

.brand {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 28px;
}

.logo {
  width: 46px;
  height: 46px;
  border-radius: 12px;
  background: #2f6bff;
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand h1 {
  font-size: 20px;
  margin: 0 0 4px;
}

.brand p {
  margin: 0;
  font-size: 13px;
}

.submit {
  width: 100%;
  margin-top: 6px;
}

.captcha-item :deep(.el-form-item__content) {
  display: block;
}

.captcha-row {
  display: flex;
  gap: 10px;
  width: 100%;
}

.captcha-row .el-input {
  flex: 1;
}

.captcha-image {
  width: 120px;
  height: 40px;
  padding: 0;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #f5f7fb;
  cursor: pointer;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
}

.captcha-image img {
  width: 100%;
  height: 100%;
  display: block;
}

.captcha-loading {
  font-size: 12px;
  color: #909399;
}

.mfa-tip {
  margin-bottom: 16px;
}

.mfa-input {
  margin-bottom: 16px;
}

.mfa-input :deep(input) {
  text-align: center;
  letter-spacing: 0.4em;
  font-size: 20px;
}

.back {
  width: 100%;
  margin-top: 8px;
}
</style>
