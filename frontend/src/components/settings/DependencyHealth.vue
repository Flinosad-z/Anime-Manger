<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import StatusPill from '@/components/ui/StatusPill.vue'
import type { HealthItem } from '@/api/types'
import { HEALTH_TEXT, healthTone } from '@/utils/status'

/** 各依赖的连通性卡片。后端不可用时这里是最先给出线索的地方。 */
defineProps<{
  items: HealthItem[]
  loading: boolean
  error: string
}>()

const emit = defineEmits<{ (e: 'retry'): void }>()
</script>

<template>
  <div>
    <div v-if="loading && !items.length" class="health-grid">
      <div v-for="i in 6" :key="i" class="health-card">
        <SkeletonBlock height="22px" width="70px" />
        <SkeletonBlock height="14px" width="120px" />
      </div>
    </div>

    <EmptyState
      v-else-if="error && !items.length"
      compact
      title="没能读到连接状态"
      :description="error"
    >
      <button class="btn btn-primary" type="button" @click="emit('retry')">
        <AppIcon name="refresh" :size="15" />
        重试
      </button>
    </EmptyState>

    <EmptyState
      v-else-if="!items.length"
      compact
      title="后端没有返回任何依赖状态"
      description="接口正常响应，但内容为空。检查后端的 /api/system/health 实现。"
    />

    <div v-else class="health-grid">
      <article v-for="item in items" :key="item.key ?? item.name" class="health-card">
        <div class="health-head">
          <span class="health-name">{{ item.name }}</span>
          <StatusPill :label="HEALTH_TEXT[item.state] ?? item.state" :tone="healthTone(item.state)" dot />
        </div>
        <p class="health-detail" :title="item.detail ?? ''">{{ item.detail || '无附加信息' }}</p>
        <p v-if="item.latencyMs !== null && item.latencyMs !== undefined" class="health-latency num">
          响应 {{ item.latencyMs }} ms
        </p>
      </article>
    </div>
  </div>
</template>

<style scoped>
.health-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: var(--sp-3);
}

.health-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-4);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.health-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-3);
}

.health-name {
  font-size: var(--fs-md);
  font-weight: 500;
}

.health-detail {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  line-height: var(--lh-normal);
  word-break: break-all;
}

.health-latency {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}
</style>
