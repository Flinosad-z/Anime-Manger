<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppModal from '@/components/ui/AppModal.vue'
import { animeApi, describeError, resourceApi } from '@/api'
import type { Anime, Resource } from '@/api/types'
import { useUiStore } from '@/stores/ui'
import { useDownloadStore } from '@/stores/downloads'

/** 提交下载：可选关联番剧，方便下载完成后自动登记到剧集表 */
const props = defineProps<{ open: boolean; resource: Resource | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'submitted', hash: string): void }>()

const ui = useUiStore()
const downloads = useDownloadStore()
const animes = ref<Anime[]>([])
const animeId = ref<number | null>(null)
const episodeNo = ref<number | null>(null)
const savePath = ref('')
const submitting = ref(false)

const canSubmit = computed(() => Boolean(props.resource))

watch(
  () => props.open,
  async (open) => {
    if (!open) return
    episodeNo.value = props.resource?.episodeNo ?? null
    animeId.value = null
    savePath.value = ''
    try {
      const page = await animeApi.list({ page: 1, size: 200 })
      animes.value = page.list
    } catch {
      animes.value = []
    }
  },
)

async function submit() {
  if (!props.resource) return
  submitting.value = true
  try {
    const result = await resourceApi.download({
      infoHash: props.resource.infoHash,
      animeId: animeId.value,
      episodeNo: episodeNo.value,
      savePath: savePath.value || null,
    })
    ui.toast.success(result.message || '已提交到 qBittorrent', props.resource.subgroup ?? undefined)
    // 拉一次任务列表，好让 store 知道「有新任务开始了」——轮询只在有任务在下载时才转，
    // 少了这一步，从发现页提交完，侧栏那个角标要等到下次打开下载页才会亮
    void downloads.refresh(true)
    emit('submitted', result.torrentHash)
    emit('close')
  } catch (error) {
    ui.toast.error('提交下载失败', describeError(error))
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AppModal
    :open="props.open"
    title="提交下载"
    subtitle="确认后会把种子交给 qBittorrent"
    width="520px"
    @close="emit('close')"
  >
    <div v-if="props.resource" class="submit-body">
      <div class="resource-brief">
        <span class="pill pill-primary">{{ props.resource.subgroup ?? '未知字幕组' }}</span>
        <p class="brief-title clamp-2">{{ props.resource.title }}</p>
        <div class="brief-meta num">
          <span>{{ props.resource.sizeText ?? '体积未知' }}</span>
          <span class="dot">·</span>
          <span>{{ props.resource.resolution ?? '分辨率未知' }}</span>
        </div>
      </div>

      <div class="field">
        <label class="field-label" for="d-anime">关联番剧</label>
        <select id="d-anime" v-model.number="animeId" class="select">
          <option :value="null">暂不关联（稍后在下载页处理）</option>
          <option v-for="item in animes" :key="item.id" :value="item.id">{{ item.title }}</option>
        </select>
        <span class="field-hint">关联后，下载完成会自动登记到该番剧的剧集列表</span>
      </div>

      <div class="field">
        <label class="field-label" for="d-ep">集数</label>
        <input
          id="d-ep"
          v-model.number="episodeNo"
          class="input num"
          type="number"
          step="0.5"
          placeholder="合集可留空"
        />
      </div>

      <div class="field">
        <label class="field-label" for="d-path">保存路径</label>
        <input id="d-path" v-model="savePath" class="input" placeholder="留空则使用后端配置的默认目录" />
      </div>
    </div>

    <template #footer>
      <button class="btn" type="button" @click="emit('close')">取消</button>
      <button class="btn btn-primary" type="button" :disabled="submitting || !canSubmit" @click="submit">
        <AppIcon name="download" :size="15" />
        {{ submitting ? '提交中…' : '开始下载' }}
      </button>
    </template>
  </AppModal>
</template>

<style scoped>
.submit-body {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.resource-brief {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-3);
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.brief-title {
  font-size: var(--fs-base);
  color: var(--text-primary);
  line-height: var(--lh-normal);
}

.brief-meta {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.dot {
  color: var(--border-strong);
}
</style>
