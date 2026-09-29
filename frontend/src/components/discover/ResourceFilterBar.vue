<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'
import type { ResourceSort } from '@/api/types'

/** 资源筛选器：分辨率 / 语言 / 字幕组 / 排序 */
const props = defineProps<{
  resolution: string
  language: string
  subgroup: string
  sort: ResourceSort | ''
  subgroups: string[]
  activeCount: number
}>()

const emit = defineEmits<{
  (e: 'update:resolution', value: string): void
  (e: 'update:language', value: string): void
  (e: 'update:subgroup', value: string): void
  (e: 'update:sort', value: ResourceSort | ''): void
  (e: 'reset'): void
}>()

const RESOLUTIONS = ['2160p', '1440p', '1080p', '720p']
const LANGUAGES = ['简体', '繁体', '简繁', '简日', '日语']
const SORTS: Array<{ value: ResourceSort; label: string }> = [
  { value: 'date', label: '发布时间' },
  { value: 'size', label: '文件体积' },
  { value: 'seeders', label: '做种人数' },
]
</script>

<template>
  <div class="filter-line">
    <div class="filter-group">
      <span class="filter-key">分辨率</span>
      <button
        class="filter-chip"
        :class="{ on: props.resolution === '' }"
        type="button"
        @click="emit('update:resolution', '')"
      >
        不限
      </button>
      <button
        v-for="item in RESOLUTIONS"
        :key="item"
        class="filter-chip num"
        :class="{ on: props.resolution === item }"
        type="button"
        @click="emit('update:resolution', item)"
      >
        {{ item }}
      </button>
    </div>

    <div class="filter-group">
      <span class="filter-key">语言</span>
      <button
        class="filter-chip"
        :class="{ on: props.language === '' }"
        type="button"
        @click="emit('update:language', '')"
      >
        不限
      </button>
      <button
        v-for="item in LANGUAGES"
        :key="item"
        class="filter-chip"
        :class="{ on: props.language === item }"
        type="button"
        @click="emit('update:language', item)"
      >
        {{ item }}
      </button>
    </div>

    <div class="filter-group grow-group">
      <span class="filter-key">字幕组</span>
      <select
        class="select subgroup-select"
        :value="props.subgroup"
        @change="emit('update:subgroup', ($event.target as HTMLSelectElement).value)"
      >
        <option value="">全部字幕组</option>
        <option v-for="item in props.subgroups" :key="item" :value="item">{{ item }}</option>
      </select>

      <span class="filter-key">排序</span>
      <select
        class="select sort-select"
        :value="props.sort"
        @change="emit('update:sort', ($event.target as HTMLSelectElement).value as ResourceSort)"
      >
        <option value="">默认（mikan 顺序）</option>
        <option v-for="item in SORTS" :key="item.value" :value="item.value">{{ item.label }}</option>
      </select>

      <button
        v-if="props.activeCount > 0"
        class="btn btn-sm btn-ghost reset-btn"
        type="button"
        @click="emit('reset')"
      >
        <AppIcon name="close" :size="13" />
        清空 {{ props.activeCount }} 个筛选
      </button>
    </div>
  </div>
</template>

<style scoped>
.filter-line {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-4);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.filter-group {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  flex-wrap: wrap;
}

.grow-group {
  padding-top: var(--sp-3);
  border-top: 1px solid var(--border);
}

.filter-key {
  flex: none;
  width: 48px;
  font-size: var(--fs-sm);
  color: var(--text-muted);
}

.filter-chip {
  height: 26px;
  padding: 0 var(--sp-3);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: var(--fs-sm);
  transition: all var(--dur-fast) var(--ease-out);
}

.filter-chip:hover {
  border-color: var(--border-hover);
  color: var(--text-primary);
}

.filter-chip.on {
  background: var(--primary-soft);
  border-color: var(--primary-line);
  color: #ff8aa8;
}

.subgroup-select {
  width: 190px;
}

.sort-select {
  width: 176px;
}

.reset-btn {
  margin-left: auto;
}
</style>
