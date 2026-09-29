<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { animeApi, describeError } from '@/api'
import { useDownloadStore } from '@/stores/downloads'
import { useUiStore } from '@/stores/ui'
import { guessAnimeTitles } from '@/utils/torrentName'
import type { Anime, DownloadTask, ImportResult } from '@/api/types'

/**
 * 归类弹窗：把「下完了但没归属」的任务归到一部番剧下。
 *
 * 提交下载时可以选「暂不关联（稍后在下载页处理）」，这个弹窗就是那个「稍后」。
 * 整季合集尤其常见：番剧还没建，先把包下下来，回头再决定归到哪一部 ——
 * 所以这里必须能当场新建，否则用户得先跳到番剧库建好再回来，等于没解决问题。
 */
const props = defineProps<{ open: boolean; task: DownloadTask | null }>()
const emit = defineEmits<{
  (e: 'close'): void
  (e: 'classified', result: ImportResult): void
}>()

const downloads = useDownloadStore()
const ui = useUiStore()

type Mode = 'existing' | 'new'

const mode = ref<Mode>('existing')
const animes = ref<Anime[]>([])
const keyword = ref('')
const selectedId = ref<number | null>(null)
const newTitle = ref('')
const newOriginalTitle = ref('')
const newSummary = ref('')
const loading = ref(false)
const submitting = ref(false)

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return animes.value
  return animes.value.filter(
    (a) =>
      a.title.toLowerCase().includes(kw) ||
      (a.originalTitle ?? '').toLowerCase().includes(kw),
  )
})

const canSubmit = computed(() => {
  if (!props.task) return false
  return mode.value === 'existing' ? selectedId.value !== null : newTitle.value.trim().length > 0
})

watch(
  () => props.open,
  async (open) => {
    if (!open || !props.task) return
    keyword.value = ''
    selectedId.value = null
    newSummary.value = ''
    const guess = guessAnimeTitles(props.task.name)
    newTitle.value = guess.title
    newOriginalTitle.value = guess.originalTitle
    mode.value = 'new'

    loading.value = true
    try {
      const page = await animeApi.list({ page: 1, size: 200 })
      animes.value = page.list
      // 库里已经有同名番剧时，默认走「选已有」，免得同一个番剧被建两次
      const hit = guess.title
        ? page.list.find((a) => a.title === guess.title)
        : undefined
      if (hit) {
        mode.value = 'existing'
        selectedId.value = hit.id
      }
    } catch (error) {
      animes.value = []
      ui.toast.error('读取番剧列表失败', describeError(error))
    } finally {
      loading.value = false
    }
  },
)

async function submit() {
  const task = props.task
  if (!task || !canSubmit.value) return
  submitting.value = true
  try {
    let animeId = selectedId.value
    if (mode.value === 'new') {
      const created = await animeApi.create({
        title: newTitle.value.trim(),
        originalTitle: newOriginalTitle.value.trim() || null,
        summary: newSummary.value.trim() || null,
      })
      animeId = created.id
    }
    if (animeId === null) return
    const result = await downloads.classify(task.torrentHash, animeId)
    emit('classified', result)
  } catch (error) {
    ui.toast.error('归类失败', describeError(error))
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AppModal
    :open="props.open"
    title="归类到番剧"
    :subtitle="props.task?.name"
    width="560px"
    :mask-closable="false"
    @close="emit('close')"
  >
    <div v-if="props.task" class="classify-body">
      <p class="lead">
        这个任务还没归到任何番剧，所以它的文件一集都没进番剧库。
        归到一部番剧下之后，下载好的文件会立刻登记成剧集。
      </p>

      <!-- 已入库过的任务允许改归属，但必须把后果说在前面 -->
      <p v-if="props.task.imported" class="warn-box">
        <AppIcon name="info" :size="14" />
        这个任务此前已经入库过。改归属只会改掉这条下载记录的归属，
        <strong>已经登记过的剧集不会跟着搬过去</strong>，需要的话得手动调整。
      </p>

      <div class="mode-switch" role="tablist">
        <button
          class="mode-btn"
          type="button"
          :class="{ active: mode === 'existing' }"
          role="tab"
          :aria-selected="mode === 'existing'"
          @click="mode = 'existing'"
        >
          选已有番剧
        </button>
        <button
          class="mode-btn"
          type="button"
          :class="{ active: mode === 'new' }"
          role="tab"
          :aria-selected="mode === 'new'"
          @click="mode = 'new'"
        >
          新建番剧
        </button>
      </div>

      <template v-if="mode === 'existing'">
        <div class="field">
          <label class="field-label" for="c-search">搜索</label>
          <input id="c-search" v-model="keyword" class="input" placeholder="按标题筛选" />
        </div>
        <div class="field">
          <label class="field-label" for="c-anime">番剧</label>
          <select
            id="c-anime"
            v-model.number="selectedId"
            class="select"
            :disabled="loading || !filtered.length"
          >
            <option :value="null">
              {{ loading ? '加载中…' : filtered.length ? '请选择' : '没有匹配的番剧' }}
            </option>
            <option v-for="item in filtered" :key="item.id" :value="item.id">
              {{ item.title }}
            </option>
          </select>
        </div>
      </template>

      <template v-else>
        <div class="field">
          <label class="field-label" for="c-title">番剧名称</label>
          <input
            id="c-title"
            v-model="newTitle"
            class="input"
            placeholder="从种子名猜的，可以改"
          />
          <span class="field-hint">名称已按种子名预填，按实际情况改一下即可</span>
        </div>
        <div class="field">
          <label class="field-label" for="c-original">原名 / 日文名</label>
          <input id="c-original" v-model="newOriginalTitle" class="input" placeholder="可留空" />
        </div>
        <div class="field">
          <label class="field-label" for="c-summary">简介</label>
          <textarea id="c-summary" v-model="newSummary" class="input" rows="2" placeholder="可留空" />
        </div>
      </template>

      <p class="footnote">
        归类后会立刻尝试入库。如果任务还没下载完，会在下完之后自动入库。
      </p>
    </div>

    <template #footer>
      <button class="btn" type="button" @click="emit('close')">取消</button>
      <button
        class="btn btn-primary"
        type="button"
        :disabled="submitting || !canSubmit"
        @click="submit"
      >
        <AppIcon name="check" :size="15" />
        {{ submitting ? '处理中…' : '归类并入库' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.classify-body {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.lead {
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

.warn-box {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-2);
  padding: var(--sp-3);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--text-secondary);
  background: var(--gold-soft);
  border: 1px solid rgba(245, 184, 65, 0.35);
  border-radius: var(--radius-sm);
}

.mode-switch {
  display: inline-flex;
  padding: 2px;
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.mode-btn {
  padding: 6px 14px;
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  background: none;
  border: none;
  border-radius: calc(var(--radius) - 2px);
  cursor: pointer;
}

.mode-btn.active {
  color: var(--text-primary);
  background: var(--bg-surface);
  box-shadow: var(--shadow);
}

.footnote {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}
</style>
