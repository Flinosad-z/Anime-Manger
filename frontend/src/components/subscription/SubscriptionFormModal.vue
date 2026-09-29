<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppModal from '@/components/ui/AppModal.vue'
import ToggleSwitch from '@/components/ui/ToggleSwitch.vue'
import { animeApi, describeError, subscriptionApi } from '@/api'
import type { Anime, Subscription, SubscriptionPayload } from '@/api/types'
import { useUiStore } from '@/stores/ui'

/** 新建 / 编辑订阅规则 */
const props = defineProps<{ open: boolean; subscription?: Subscription | null }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'saved'): void }>()

const ui = useUiStore()
const animes = ref<Anime[]>([])
const saving = ref(false)

const RESOLUTIONS = ['2160p', '1080p', '720p', '不限']
const LANGUAGES = ['简体', '繁体', '简繁', '简日', '不限']

/** 两个开关在表单里始终有值，收紧成必填，省掉下游的 undefined 判断 */
interface SubscriptionForm extends SubscriptionPayload {
  autoDownload: boolean
  enabled: boolean
}

const form = reactive<SubscriptionForm>({
  animeId: null,
  mikanBangumiId: null,
  subgroupId: null,
  keyword: '',
  resolutionPrefer: '1080p',
  languagePrefer: '简体',
  autoDownload: true,
  enabled: true,
})

const selectedAnime = computed(() => animes.value.find((a) => a.id === form.animeId) ?? null)

function reset() {
  const source = props.subscription
  form.animeId = source?.animeId ?? null
  form.mikanBangumiId = source?.mikanBangumiId ?? null
  form.subgroupId = source?.subgroupId ?? null
  form.keyword = source?.keyword ?? ''
  form.resolutionPrefer = source?.resolutionPrefer ?? '1080p'
  form.languagePrefer = source?.languagePrefer ?? '简体'
  form.autoDownload = source?.autoDownload ?? true
  form.enabled = source?.enabled ?? true
}

watch(
  () => props.open,
  async (open) => {
    if (!open) return
    reset()
    if (animes.value.length) return
    try {
      const page = await animeApi.list({ page: 1, size: 200 })
      animes.value = page.list
    } catch {
      animes.value = []
    }
  },
)

watch(
  () => form.animeId,
  (id) => {
    if (props.subscription) return
    const anime = animes.value.find((a) => a.id === id)
    if (anime?.mikanBangumiId) form.mikanBangumiId = anime.mikanBangumiId
  },
)

async function submit() {
  if (!form.animeId) {
    ui.toast.warn('请选择要追的番剧')
    return
  }
  saving.value = true
  try {
    const payload: SubscriptionPayload = {
      ...form,
      keyword: form.keyword?.trim() || null,
      resolutionPrefer: form.resolutionPrefer === '不限' ? null : form.resolutionPrefer,
      languagePrefer: form.languagePrefer === '不限' ? null : form.languagePrefer,
    }
    if (props.subscription) {
      await subscriptionApi.update(props.subscription.id, payload)
    } else {
      await subscriptionApi.create(payload)
    }
    ui.toast.success(props.subscription ? '订阅已更新' : '订阅已创建', selectedAnime.value?.title)
    emit('saved')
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
    :title="props.subscription ? '编辑订阅' : '新建订阅'"
    subtitle="后端会按计划检查新集，符合条件时自动交给 qBittorrent"
    width="560px"
    @close="emit('close')"
  >
    <div class="form-grid">
      <div class="field span-2">
        <label class="field-label" for="s-anime">追哪部番 *</label>
        <select id="s-anime" v-model.number="form.animeId" class="select">
          <option :value="null">请选择番剧库中的作品</option>
          <option v-for="item in animes" :key="item.id" :value="item.id">{{ item.title }}</option>
        </select>
        <span v-if="!animes.length" class="field-hint">番剧库还是空的，先去添加或下载一部番。</span>
      </div>

      <div class="field">
        <label class="field-label" for="s-mikan">mikan 番组 ID</label>
        <input id="s-mikan" v-model.number="form.mikanBangumiId" class="input num" type="number" placeholder="例如 3129" />
      </div>

      <div class="field">
        <label class="field-label" for="s-subgroup">字幕组 ID</label>
        <input id="s-subgroup" v-model.number="form.subgroupId" class="input num" type="number" placeholder="留空表示不限" />
      </div>

      <div class="field span-2">
        <label class="field-label" for="s-keyword">标题关键词</label>
        <input id="s-keyword" v-model="form.keyword" class="input" placeholder="例如：简日 / 喵萌 / 1080p" />
        <span class="field-hint">只有标题里包含这些词的资源才会被自动下载</span>
      </div>

      <div class="field">
        <label class="field-label" for="s-res">分辨率偏好</label>
        <select id="s-res" v-model="form.resolutionPrefer" class="select">
          <option v-for="item in RESOLUTIONS" :key="item" :value="item">{{ item }}</option>
        </select>
      </div>

      <div class="field">
        <label class="field-label" for="s-lang">语言偏好</label>
        <select id="s-lang" v-model="form.languagePrefer" class="select">
          <option v-for="item in LANGUAGES" :key="item" :value="item">{{ item }}</option>
        </select>
      </div>

      <div class="field span-2 switches">
        <ToggleSwitch v-model="form.enabled" label="启用这条订阅" />
        <ToggleSwitch v-model="form.autoDownload" label="发现新集后自动下载" :disabled="!form.enabled" />
      </div>
    </div>

    <template #footer>
      <button class="btn" type="button" @click="emit('close')">取消</button>
      <button class="btn btn-primary" type="button" :disabled="saving" @click="submit">
        <AppIcon name="check" :size="15" />
        {{ saving ? '保存中…' : '保存订阅' }}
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

.switches {
  flex-direction: row;
  gap: var(--sp-6);
  padding-top: var(--sp-2);
  border-top: 1px solid var(--border);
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
