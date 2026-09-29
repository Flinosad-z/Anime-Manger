import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { getDemoMode, isAutoActivated, onDemoFallback, setDemoMode, type DemoMode } from '@/api'

export type ToastTone = 'info' | 'success' | 'error' | 'warn'

export interface Toast {
  id: number
  tone: ToastTone
  title: string
  detail?: string
}

export interface ConfirmOptions {
  title: string
  message?: string
  confirmText?: string
  cancelText?: string
  danger?: boolean
}

interface ConfirmState extends ConfirmOptions {
  open: boolean
}

let seq = 0

export const useUiStore = defineStore('ui', () => {
  /* ---------------- 侧栏 ---------------- */
  const railCollapsed = ref(readBool('smart-anime:rail-collapsed', false))

  function toggleRail() {
    railCollapsed.value = !railCollapsed.value
    try {
      localStorage.setItem('smart-anime:rail-collapsed', String(railCollapsed.value))
    } catch {
      /* 忽略 */
    }
  }

  /* ---------------- Toast ---------------- */
  const toasts = ref<Toast[]>([])

  function pushToast(tone: ToastTone, title: string, detail?: string, duration = 4200) {
    const id = ++seq
    toasts.value.push({ id, tone, title, detail })
    if (duration > 0) {
      window.setTimeout(() => dismissToast(id), duration)
    }
    return id
  }

  function dismissToast(id: number) {
    toasts.value = toasts.value.filter((t) => t.id !== id)
  }

  const toast = {
    info: (title: string, detail?: string) => pushToast('info', title, detail),
    success: (title: string, detail?: string) => pushToast('success', title, detail),
    error: (title: string, detail?: string) => pushToast('error', title, detail, 6500),
    warn: (title: string, detail?: string) => pushToast('warn', title, detail, 5600),
  }

  /* ---------------- 确认弹层（替代 window.confirm） ---------------- */
  const confirmState = ref<ConfirmState>({
    open: false,
    title: '',
    message: '',
    confirmText: '确认',
    cancelText: '取消',
    danger: false,
  })
  let confirmResolver: ((value: boolean) => void) | null = null

  function confirm(options: ConfirmOptions): Promise<boolean> {
    confirmState.value = {
      open: true,
      confirmText: '确认',
      cancelText: '取消',
      danger: false,
      ...options,
    }
    return new Promise<boolean>((resolve) => {
      confirmResolver = resolve
    })
  }

  function resolveConfirm(value: boolean) {
    confirmState.value.open = false
    confirmResolver?.(value)
    confirmResolver = null
  }

  /* ---------------- 演示模式 ---------------- */
  const demoMode = ref<DemoMode>(getDemoMode())
  const demoActivatedByFallback = ref(isAutoActivated())
  const demoBannerDismissed = ref(false)

  const demoActive = computed(
    () => demoMode.value === 'on' || (demoMode.value === 'auto' && demoActivatedByFallback.value),
  )

  function updateDemoMode(mode: DemoMode) {
    setDemoMode(mode)
    demoMode.value = mode
    demoActivatedByFallback.value = mode === 'on'
    demoBannerDismissed.value = false
  }

  onDemoFallback(() => {
    demoActivatedByFallback.value = true
    toast.warn('后端未连接，已切换到演示数据', '所有页面都使用内置示例数据，不影响预览界面')
  })

  return {
    railCollapsed,
    toggleRail,
    toasts,
    pushToast,
    dismissToast,
    toast,
    confirmState,
    confirm,
    resolveConfirm,
    demoMode,
    demoActive,
    demoBannerDismissed,
    updateDemoMode,
  }
})

function readBool(key: string, fallback: boolean): boolean {
  try {
    const raw = localStorage.getItem(key)
    return raw === null ? fallback : raw === 'true'
  } catch {
    return fallback
  }
}
