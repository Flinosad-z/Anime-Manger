<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { animeApi, describeError } from '@/api'
import type { Anime, AnimePayload, AnimeStatus } from '@/api/types'
import { ANIME_STATUS_TEXT } from '@/utils/format'
import { useUiStore } from '@/stores/ui'

/** 手动添加 / 编辑番剧 */
const props = defineProps<{ open: boolean; anime?: Anime | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved', anime: Anime): void }>()

const ui = useUiStore()
const saving = ref(false)

const STATUSES: AnimeStatus[] = ['WATCHING', 'PLANNED', 'COMPLETED', 'PAUSED', 'DROPPED']
const WEEKDAYS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

const form = reactive<AnimePayload>({
  title: '',
  originalTitle: '',
  coverUrl: '',
  summary: '',
  totalEpisodes: 0,
  airDate: '',
  airWeekday: null,
  status: 'WATCHING',
  rating: null,
  tags: '',
})

function reset() {
  const source = props.anime
  form.title = source?.title ?? ''
  form.originalTitle = source?.originalTitle ?? ''
  form.coverUrl = source?.coverUrl ?? ''
  form.summary = source?.summary ?? ''
  form.totalEpisodes = source?.totalEpisodes ?? 0
  form.airDate = source?.airDate ?? ''
  form.airWeekday = source?.airWeekday ?? null
  form.status = source?.status ?? 'WATCHING'
  form.rating = source?.rating ?? null
  form.tags = source?.tags ?? ''
}

watch(() => props.open, (open) => open && reset(), { immediate: true })

async function submit() {
  if (!form.title.trim()) {
    ui.toast.warn('请填写番剧名称')
    return
  }
  saving.value = true
  try {
    const payload: AnimePayload = {
      ...form,
      title: form.title.trim(),
      totalEpisodes: Number(form.totalEpisodes) || 0,
      rating: form.rating === null || form.rating === undefined ? null : Number(form.rating),
      airDate: form.airDate || null,
    }
    const saved = props.anime
      ? await animeApi.update(props.anime.id, payload)
      : await animeApi.create(payload)
    ui.toast.success(props.anime ? '已保存修改' : '已添加到番剧库', saved.title)
    emit('saved', saved)
    emit('close')
  } catch (error) {
    ui.toast.error('保存失败', describeError(error))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <AppModal
    :open="props.open"
    :title="props.anime ? '编辑番剧' : '手动添加番剧'"
    :subtitle="props.anime ? props.anime.title : '补上 mikan 与 Bangumi 都没有的条目'"
    width="560px"
    @close="emit('close')"
  >
    <div class="form-grid">
      <div class="field span-2">
        <label class="field-label" for="f-title">中文名 *</label>
        <input id="f-title" v-model="form.title" class="input" placeholder="例如：葬送的芙莉莲" />
      </div>

      <div class="field span-2">
        <label class="field-label" for="f-original">原名 / 日文名</label>
        <input id="f-original" v-model="form.originalTitle" class="input" placeholder="葬送のフリーレン" />
      </div>

      <div class="field span-2">
        <label class="field-label" for="f-cover">封面地址</label>
        <input id="f-cover" v-model="form.coverUrl" class="input" placeholder="https://…（留空则使用排版式封面）" />
      </div>

      <div class="field">
        <label class="field-label" for="f-total">总集数</label>
        <input id="f-total" v-model.number="form.totalEpisodes" class="input num" type="number" min="0" />
      </div>

      <div class="field">
        <label class="field-label" for="f-rating">评分</label>
        <input
          id="f-rating"
          v-model.number="form.rating"
          class="input num"
          type="number"
          min="0"
          max="10"
          step="0.1"
          placeholder="0 ~ 10"
        />
      </div>

      <div class="field">
        <label class="field-label" for="f-air">放送开始</label>
        <input id="f-air" v-model="form.airDate" class="input" type="date" />
      </div>

      <div class="field">
        <label class="field-label" for="f-weekday">放送星期</label>
        <select id="f-weekday" v-model.number="form.airWeekday" class="select">
          <option :value="null">未指定</option>
          <option v-for="(label, index) in WEEKDAYS" :key="label" :value="index + 1">{{ label }}</option>
        </select>
      </div>

      <div class="field span-2">
        <label class="field-label" for="f-status">观看状态</label>
        <div class="status-row">
          <button
            v-for="item in STATUSES"
            :key="item"
            class="chip"
            :class="{ active: form.status === item }"
            type="button"
            @click="form.status = item"
          >
            {{ ANIME_STATUS_TEXT[item] }}
          </button>
        </div>
      </div>

      <div class="field span-2">
        <label class="field-label" for="f-tags">标签</label>
        <input id="f-tags" v-model="form.tags" class="input" placeholder="奇幻,冒险（逗号分隔）" />
      </div>

      <div class="field span-2">
        <label class="field-label" for="f-summary">简介</label>
        <textarea id="f-summary" v-model="form.summary" class="textarea" placeholder="一段话说明这部番讲了什么" />
      </div>
    </div>

    <template #footer>
      <button class="btn" type="button" @click="emit('close')">取消</button>
      <button class="btn btn-primary" type="button" :disabled="saving" @click="submit">
        <AppIcon name="check" :size="15" />
        {{ saving ? '保存中…' : '保存' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--sp-4);
}

.span-2 {
  grid-column: span 2;
}

.status-row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--sp-1);
}

.chip {
  height: 30px;
  padding: 0 var(--sp-3);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border);
  color: var(--text-secondary);
  font-size: var(--fs-base);
  transition: all var(--dur-fast) var(--ease-out);
}

.chip:hover {
  border-color: var(--border-hover);
  color: var(--text-primary);
}

.chip.active {
  background: var(--primary-soft);
  border-color: var(--primary-line);
  color: #ff8aa8;
}

@media (max-width: 560px) {
  .form-grid {
    grid-template-columns: 1fr;
  }

  .span-2 {
    grid-column: span 1;
  }
}
</style>
