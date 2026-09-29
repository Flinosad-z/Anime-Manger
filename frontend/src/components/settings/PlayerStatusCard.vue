<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import type { PlayStatus } from '@/api/types'

/** PotPlayer 探测结果。失败时把后端的报错原文显示出来，便于排查路径问题。 */
defineProps<{ player: PlayStatus | null; error: string }>()
</script>

<template>
  <div class="player-card">
    <span class="player-icon" :class="{ ok: player?.available }">
      <AppIcon name="play-circle" :size="20" />
    </span>
    <div class="player-info">
      <p class="player-state">
        {{
          player?.available
            ? 'PotPlayer 可用'
            : error
              ? '无法确认播放器状态'
              : '未检测到 PotPlayer'
        }}
      </p>
      <p class="player-path">
        {{ player?.playerPath || error || '后端会自动探测安装路径，也可在配置里显式指定' }}
      </p>
    </div>
  </div>
</template>

<style scoped>
.player-card {
  display: flex;
  align-items: center;
  gap: var(--sp-4);
  padding: var(--sp-4) var(--sp-5);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.player-icon {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border);
  color: var(--text-muted);
  flex: none;
}

.player-icon.ok {
  border-color: rgba(45, 212, 191, 0.35);
  background: var(--accent-soft);
  color: var(--accent);
}

.player-state {
  font-size: var(--fs-md);
  font-weight: 500;
}

.player-path {
  margin-top: 2px;
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  word-break: break-all;
}
</style>
