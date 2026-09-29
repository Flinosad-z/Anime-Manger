<script setup lang="ts">
import { computed, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import { aiFilterApi, describeError } from '@/api'
import type { AiFilterResult } from '@/api/types'
import { describeFilters, parseFilterTextLocally } from '@/utils/filterText'

/** 自然语言 → 筛选条件。后端不可用时自动降级为本地关键词解析。 */
const props = defineProps<{ keyword: string; subgroups: string[] }>()
const emit = defineEmits<{
  (e: 'apply', filters: AiFilterResult): void
  (e: 'close'): void
}>()

const EXAMPLES = ['要简体 1080p，优先喵萌字幕组', '只要体积最大的合集', '最新发布的繁体版本']

const text = ref('')
const parsing = ref(false)
const result = ref<AiFilterResult | null>(null)
const fallbackUsed = ref(false)
const errorText = ref('')

const recognized = computed(() =>
  describeFilters({
    resolution: result.value?.resolution,
    language: result.value?.language,
    subgroup: result.value?.subgroup,
    sort: result.value?.sort,
  }),
)

async function parse() {
  const input = text.value.trim()
  if (!input) {
    errorText.value = '先用一句话说明你想要什么'
    return
  }
  parsing.value = true
  errorText.value = ''
  try {
    // 把候选字幕组一起交给后端：模型自己编的字幕组名会落到精确匹配上，
    // 直接筛出 0 条；后端拿真实名称做归一后才能给出可用的条件
    result.value = await aiFilterApi.parse(input, {
      animeKeyword: props.keyword,
      subgroups: props.subgroups,
    })
    fallbackUsed.value = false
  } catch (error) {
    // 走到这里说明后端根本连不上（模型本身出错后端会自己降级，不会抛错）。
    // 仍然退回本地规则解析，让面板保持可用
    result.value = parseFilterTextLocally(input, props.subgroups)
    fallbackUsed.value = true
    errorText.value = describeError(error)
  } finally {
    parsing.value = false
  }
}

function apply() {
  if (!result.value) return
  emit('apply', { ...result.value, keyword: props.keyword })
}

function useExample(example: string) {
  text.value = example
  void parse()
}
</script>

<template>
  <aside class="ai-panel">
    <header class="ai-head">
      <span class="ai-mark"><AppIcon name="sparkle" :size="15" /></span>
      <div class="ai-head-text">
        <h2 class="ai-title">AI 筛选</h2>
        <p class="ai-sub">用一句话描述你要的资源</p>
      </div>
      <button class="btn btn-ghost btn-icon" type="button" title="收起面板" @click="emit('close')">
        <AppIcon name="close" :size="15" />
      </button>
    </header>

    <div class="ai-body">
      <textarea
        v-model="text"
        class="textarea ai-input"
        rows="3"
        placeholder="例如：要简体 1080p，优先喵萌字幕组，体积别太大"
        @keydown.ctrl.enter="parse"
      />

      <div class="ai-examples">
        <button
          v-for="example in EXAMPLES"
          :key="example"
          class="example"
          type="button"
          @click="useExample(example)"
        >
          {{ example }}
        </button>
      </div>

      <button class="btn btn-primary btn-block" type="button" :disabled="parsing" @click="parse">
        <AppIcon name="sparkle" :size="15" />
        {{ parsing ? '正在理解…' : '解析成筛选条件' }}
      </button>

      <div v-if="result" class="ai-result">
        <div class="section-title">识别结果</div>
        <ul v-if="recognized.length" class="result-list">
          <li v-for="item in recognized" :key="item" class="result-item">
            <AppIcon name="check" :size="13" />
            {{ item }}
          </li>
        </ul>
        <p v-else class="result-empty">没有识别出明确条件</p>

        <p v-if="result.explain" class="result-explain">{{ result.explain }}</p>

        <p v-if="fallbackUsed" class="result-fallback">
          后端服务连不上（{{ errorText }}），以上条件由本地规则解析得出。
        </p>

        <button class="btn btn-accent btn-block" type="button" @click="apply">
          <AppIcon name="filter" :size="15" />
          应用到筛选器
        </button>
      </div>

      <p v-else-if="errorText" class="ai-error">{{ errorText }}</p>
    </div>
  </aside>
</template>

<style scoped>
.ai-panel {
  flex: none;
  width: 300px;
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  overflow: hidden;
  align-self: flex-start;
  position: sticky;
  top: 0;
}

.ai-head {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  padding: var(--sp-4);
  border-bottom: 1px solid var(--border);
  background: linear-gradient(120deg, var(--primary-soft), transparent 70%);
}

.ai-mark {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: var(--radius-sm);
  background: var(--primary-soft);
  color: var(--primary);
  flex: none;
}

.ai-head-text {
  flex: 1;
  min-width: 0;
}

.ai-title {
  font-family: var(--font-display);
  font-size: var(--fs-md);
  font-weight: 600;
}

.ai-sub {
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.ai-body {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-4);
}

.ai-input {
  min-height: 78px;
  font-size: var(--fs-base);
}

.ai-examples {
  display: flex;
  flex-direction: column;
  gap: var(--sp-1);
}

.example {
  text-align: left;
  padding: 6px var(--sp-2);
  border-radius: var(--radius-sm);
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  border: 1px dashed var(--border);
  transition: all var(--dur-fast) var(--ease-out);
}

.example:hover {
  border-style: solid;
  border-color: var(--primary-line);
  color: var(--text-primary);
  background: var(--primary-soft);
}

.ai-result {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding-top: var(--sp-2);
  border-top: 1px solid var(--border);
}

.result-list {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.result-item {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-base);
  color: var(--text-primary);
}

.result-item :deep(.app-icon) {
  color: var(--accent);
}

.result-empty {
  font-size: var(--fs-base);
  color: var(--text-muted);
}

.result-explain {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
  line-height: var(--lh-normal);
}

.result-fallback {
  font-size: var(--fs-xs);
  color: var(--gold);
  line-height: var(--lh-normal);
}

.ai-error {
  font-size: var(--fs-sm);
  color: var(--danger);
}

@media (max-width: 1100px) {
  .ai-panel {
    width: 100%;
    position: static;
  }
}
</style>
