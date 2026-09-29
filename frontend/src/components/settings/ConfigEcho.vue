<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import type { SystemConfig } from '@/api/types'

/**
 * 配置只读回显。
 * 后端返回的是任意 JSON 对象，这里按「一级分组 → 键值」两层铺开，
 * 叶子是数组或标量时退化成单行，避免为了通用性写成递归树。
 */
const props = defineProps<{ config: SystemConfig | null; error: string }>()
const emit = defineEmits<{ (e: 'retry'): void }>()

const GROUP_LABEL: Record<string, string> = {
  mikan: 'mikan 资源站',
  qbittorrent: 'qBittorrent',
  player: '播放器',
  bangumi: 'Bangumi',
  subscription: '订阅任务',
  ai: 'AI 模型',
  spring: 'Spring',
}

const KEY_LABEL: Record<string, string> = {
  'primary-domain': '主域名',
  'fallback-domain': '备用域名',
  'rss-token': 'RSS Token',
  url: '地址',
  username: '用户名',
  password: '密码',
  category: '分类',
  'save-path': '默认保存目录',
  'potplayer-path': 'PotPlayer 路径',
  'extra-args': '额外参数',
  enabled: '启用',
  timeout: '超时',
  proxy: '代理',
  'user-agent': 'User-Agent',
  cron: '定时表达式',
  'base-url': 'Base URL',
  'api-key': 'API Key',
  model: '模型',
}

function groups(source: SystemConfig | null): Array<{ key: string; label: string; entries: Array<[string, unknown]> }> {
  if (!source) return []
  return Object.entries(source).map(([key, value]) => ({
    key,
    label: GROUP_LABEL[key] ?? key,
    entries:
      value && typeof value === 'object' && !Array.isArray(value)
        ? Object.entries(value as Record<string, unknown>)
        : ([['值', value]] as Array<[string, unknown]>),
  }))
}

function displayValue(value: unknown): string {
  if (value === null || value === undefined || value === '') return '未设置'
  if (typeof value === 'boolean') return value ? '是' : '否'
  if (typeof value === 'object') return JSON.stringify(value)
  return String(value)
}
</script>

<template>
  <div>
    <div v-if="!props.config && !props.error" class="config-loading">
      <SkeletonBlock :lines="4" height="14px" />
    </div>

    <EmptyState
      v-else-if="props.error && !props.config"
      compact
      title="没能读到配置"
      :description="props.error"
    >
      <button class="btn btn-primary" type="button" @click="emit('retry')">
        <AppIcon name="refresh" :size="15" />
        重试
      </button>
    </EmptyState>

    <EmptyState
      v-else-if="!groups(props.config).length"
      compact
      title="后端没有返回配置内容"
      description="接口正常响应，但内容为空。检查后端的 /api/system/config 实现。"
    />

    <div v-else class="config-grid">
      <article v-for="group in groups(props.config)" :key="group.key" class="config-card">
        <h3 class="config-group">{{ group.label }}</h3>
        <dl class="config-list">
          <div v-for="[entryKey, value] in group.entries" :key="entryKey" class="config-item">
            <dt>{{ KEY_LABEL[entryKey] ?? entryKey }}</dt>
            <dd class="num">{{ displayValue(value) }}</dd>
          </div>
        </dl>
      </article>
    </div>
  </div>
</template>

<style scoped>
.config-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: var(--sp-3);
}

.config-card {
  padding: var(--sp-4) var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.config-group {
  font-family: var(--font-display);
  font-size: var(--fs-md);
  font-weight: 600;
  margin-bottom: var(--sp-3);
}

.config-list {
  display: flex;
  flex-direction: column;
}

.config-item {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--sp-4);
  padding: 7px 0;
  border-top: 1px solid var(--border);
}

.config-item:first-child {
  border-top: none;
}

.config-item dt {
  flex: none;
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.config-item dd {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  text-align: right;
  word-break: break-all;
  min-width: 0;
}

.config-loading {
  padding: var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}
</style>
