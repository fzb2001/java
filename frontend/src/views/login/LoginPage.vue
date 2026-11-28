<template>
  <div class="auth-page">
    <div class="auth-card">
      <!-- 左侧品牌区：窄屏隐藏，避免表单被挤成一条 -->
      <section class="brand">
        <div class="brand-mark">
          <svg viewBox="0 0 32 32" width="26" height="26" aria-hidden="true">
            <path d="M16 5l8 11-8 11-8-11z" fill="currentColor" opacity="0.95" />
          </svg>
        </div>
        <h1>Mini Agent Runtime</h1>
        <p class="brand-sub">让模型自己决定查什么、查几次、什么时候收尾。</p>

        <ul class="brand-points">
          <li>
            <span class="dot"></span>
            <div>
              <strong>工具循环</strong>
              <p>每一步都能看到上一步的结果，由模型判断是否需要继续</p>
            </div>
          </li>
          <li>
            <span class="dot"></span>
            <div>
              <strong>执行轨迹</strong>
              <p>工具、入参、耗时、失败原因全部留痕，可回溯到每一步</p>
            </div>
          </li>
          <li>
            <span class="dot"></span>
            <div>
              <strong>多 Agent 协作</strong>
              <p>串行编排，各自持有独立上下文，结果按阶段串联</p>
            </div>
          </li>
        </ul>

        <p class="brand-foot">V3 · 用户体系</p>
      </section>

      <!-- 右侧表单区 -->
      <section class="form-panel">
        <div class="form-head">
          <div class="tabs">
            <button
              type="button"
              class="tab"
              :class="{ 'is-active': mode === 'login' }"
              @click="switchMode('login')"
            >
              登录
            </button>
            <button
              type="button"
              class="tab"
              :class="{ 'is-active': mode === 'register' }"
              @click="switchMode('register')"
            >
              注册
            </button>
          </div>
          <p class="form-hint">
            {{ mode === 'login' ? '使用你的账号继续对话' : '注册后自动登录，无需再次输入' }}
          </p>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          class="auth-form"
          @keyup.enter="submit"
        >
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              placeholder="3-32 位字母、数字、下划线或短横线"
              autocomplete="username"
              size="large"
            />
          </el-form-item>

          <el-form-item v-if="mode === 'register'" label="昵称（可选）" prop="nickname">
            <el-input v-model="form.nickname" placeholder="留空则使用用户名" size="large" />
          </el-form-item>

          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              placeholder="至少 6 位"
              :autocomplete="mode === 'login' ? 'current-password' : 'new-password'"
              size="large"
            />
          </el-form-item>

          <el-form-item v-if="mode === 'register'" label="确认密码" prop="confirmPassword">
            <el-input
              v-model="form.confirmPassword"
              type="password"
              show-password
              placeholder="再输入一次"
              autocomplete="new-password"
              size="large"
            />
          </el-form-item>

          <el-button
            type="primary"
            class="submit"
            size="large"
            :loading="submitting"
            @click="submit"
          >
            {{ mode === 'login' ? '登录' : '注册并登录' }}
          </el-button>
        </el-form>

        <p class="form-foot">
          <template v-if="mode === 'login'">
            还没有账号？
            <button type="button" class="link" @click="switchMode('register')">创建一个</button>
          </template>
          <template v-else>
            已经有账号？
            <button type="button" class="link" @click="switchMode('login')">去登录</button>
          </template>
        </p>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { takeAuthNotice } from '@/utils/token'

type Mode = 'login' | 'register'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const mode = ref<Mode>('login')
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  username: '',
  nickname: '',
  password: '',
  confirmPassword: ''
})

const rules = computed<FormRules>(() => ({
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    {
      pattern: /^[a-zA-Z0-9_-]{3,32}$/,
      message: '用户名需为 3-32 位字母、数字、下划线或短横线',
      trigger: 'blur'
    }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 64, message: '密码长度需为 6-64 位', trigger: 'blur' }
  ],
  confirmPassword:
    mode.value === 'register'
      ? [
          { required: true, message: '请再次输入密码', trigger: 'blur' },
          {
            validator: (_rule, value: string, callback: (error?: Error) => void) => {
              if (value !== form.password) {
                callback(new Error('两次输入的密码不一致'))
              } else {
                callback()
              }
            },
            trigger: 'blur'
          }
        ]
      : []
}))

function switchMode(next: Mode): void {
  if (mode.value === next) return
  mode.value = next
  formRef.value?.clearValidate()
}

/**
 * 从 401 跳转过来时展示原因
 * <p>
 * 典型场景：同一账号在另一台设备登录，这张令牌被顶掉。
 * 不提示的话用户只会看到「突然回到登录页」，会当成 bug。
 */
onMounted(() => {
  const notice = takeAuthNotice()
  if (notice) {
    ElMessage.warning({ message: notice, duration: 5000 })
  }
})

async function submit(): Promise<void> {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    if (mode.value === 'login') {
      await auth.login({ username: form.username.trim(), password: form.password })
      ElMessage.success(`欢迎回来，${auth.displayName}`)
    } else {
      await auth.register({
        username: form.username.trim(),
        password: form.password,
        nickname: form.nickname.trim() || undefined
      })
      ElMessage.success('注册成功，已自动登录')
    }

    // 登录前想去哪就回哪；只接受站内路径，避免被构造成开放重定向
    const redirect = route.query.redirect
    const target = typeof redirect === 'string' && redirect.startsWith('/') ? redirect : '/'
    await router.replace(target)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败，请重试')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 32px 20px;
  background:
    radial-gradient(1100px 520px at 12% -8%, #e0e7ff 0%, rgba(224, 231, 255, 0) 62%),
    radial-gradient(900px 460px at 92% 108%, #ede9fe 0%, rgba(237, 233, 254, 0) 60%),
    var(--bg);
}

.auth-card {
  width: min(980px, 100%);
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 22px;
  overflow: hidden;
  box-shadow: var(--shadow-lg);
  min-height: 560px;
}

/* ---------- 品牌区 ---------- */
.brand {
  position: relative;
  padding: 44px 40px;
  color: #fff;
  background: linear-gradient(155deg, #4f46e5 0%, #6366f1 46%, #8b5cf6 100%);
  display: flex;
  flex-direction: column;
}

.brand::after {
  /* 一点纹理，避免大面积纯色显得平 */
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.16) 1px, transparent 1px);
  background-size: 22px 22px;
  opacity: 0.5;
  pointer-events: none;
}

.brand > * {
  position: relative;
  z-index: 1;
}

.brand-mark {
  width: 44px;
  height: 44px;
  border-radius: 13px;
  display: grid;
  place-items: center;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.28);
  margin-bottom: 22px;
}

.brand h1 {
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 0.2px;
}

.brand-sub {
  margin-top: 10px;
  font-size: 13.5px;
  line-height: 1.7;
  color: rgba(255, 255, 255, 0.82);
  max-width: 34ch;
}

.brand-points {
  list-style: none;
  margin: 34px 0 0;
  display: grid;
  gap: 18px;
}

.brand-points li {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.dot {
  width: 8px;
  height: 8px;
  margin-top: 6px;
  border-radius: 999px;
  background: #fff;
  box-shadow: 0 0 0 4px rgba(255, 255, 255, 0.16);
  flex: none;
}

.brand-points strong {
  font-size: 13.5px;
  font-weight: 600;
}

.brand-points p {
  margin-top: 4px;
  font-size: 12.5px;
  line-height: 1.6;
  color: rgba(255, 255, 255, 0.78);
}

.brand-foot {
  margin-top: auto;
  padding-top: 28px;
  font-size: 12px;
  letter-spacing: 0.6px;
  color: rgba(255, 255, 255, 0.62);
}

/* ---------- 表单区 ---------- */
.form-panel {
  padding: 44px 42px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.form-head {
  margin-bottom: 26px;
}

.tabs {
  display: inline-flex;
  padding: 4px;
  gap: 2px;
  background: #f1f3f9;
  border-radius: 12px;
}

.tab {
  border: none;
  background: transparent;
  padding: 8px 20px;
  border-radius: 9px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-2);
  cursor: pointer;
  transition: background 0.16s ease, color 0.16s ease, box-shadow 0.16s ease;
}

.tab.is-active {
  background: var(--surface);
  color: var(--text);
  box-shadow: var(--shadow-sm);
}

.form-hint {
  margin-top: 14px;
  font-size: 13px;
  color: var(--text-3);
}

.auth-form :deep(.el-form-item__label) {
  font-size: 13px;
  color: var(--text-2);
  padding-bottom: 6px;
}

.submit {
  width: 100%;
  margin-top: 6px;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.form-foot {
  margin-top: 22px;
  text-align: center;
  font-size: 13px;
  color: var(--text-3);
}

.link {
  border: none;
  background: none;
  padding: 0;
  color: var(--brand-1);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.link:hover {
  text-decoration: underline;
}

/* ---------- 窄屏：单列 ---------- */
@media (max-width: 900px) {
  .auth-card {
    grid-template-columns: 1fr;
    min-height: auto;
  }

  .brand {
    display: none;
  }

  .form-panel {
    padding: 36px 26px;
  }
}
</style>
