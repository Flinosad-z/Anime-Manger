<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import ChatComposer from '@/components/chat/ChatComposer.vue'
import ChatMessageItem from '@/components/chat/ChatMessageItem.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import { useChatStore } from '@/stores/chat'
import { useUiStore } from '@/stores/ui'

const chat = useChatStore()
const ui = useUiStore()
const composer = ref<InstanceType<typeof ChatComposer> | null>(null)
const bottom = ref<HTMLElement | null>(null)

const CAPABILITIES = [
  { icon: 'search', title: '找资源', example: '帮我在 mikan 上搜一下芙莉莲的 1080p' },
  { icon: 'download', title: '下单', example: '把刚才那集提交下载' },
  { icon: 'play', title: '播放', example: '播放夏日重现第 18 集' },
  { icon: 'library', title: '查库存', example: '我现在有哪些番在看' },
]

const showSkeleton = computed(() => chat.historyLoading && chat.isEmpty)

async function scrollToBottom() {
  await nextTick()
  bottom.value?.scrollIntoView({ block: 'end', behavior: 'smooth' })
}

watch(
  () => [chat.messages.length, chat.messages[chat.messages.length - 1]?.content],
  scrollToBottom,
)

onMounted(async () => {
  await chat.loadHistory()
  await scrollToBottom()
  composer.value?.focus()
})

function send(text: string) {
  void chat.send(text)
}

async function clear() {
  const ok = await ui.confirm({
    title: '清空这段对话？',
    message: '后端会删除本次会话的历史记录，已经执行过的操作（下载、播放）不受影响。',
    confirmText: '清空对话',
    danger: true,
  })
  if (!ok) return
  await chat.clear()
  ui.toast.success('对话已清空')
}

function useExample(example: string) {
  void chat.send(example)
}
</script>

<template>
  <div class="chat-page">
    <header class="chat-head">
      <div>
        <h1 class="page-title">AI 助手</h1>
        <p class="page-sub">用一句话完成找番、下番、播放和查询，过程里的每一步都会显示出来</p>
      </div>
      <button class="btn" type="button" :disabled="chat.isEmpty" @click="clear">
        <AppIcon name="trash" :size="15" />
        清空对话
      </button>
    </header>

    <div class="chat-stream">
      <!-- 加载历史 -->
      <div v-if="showSkeleton" class="chat-skeletons">
        <SkeletonBlock height="52px" width="220px" />
        <SkeletonBlock height="70px" width="70%" />
        <SkeletonBlock height="52px" width="260px" />
      </div>

      <!-- 开场：说明能做什么，并给出可直接点的例子 -->
      <div v-else-if="chat.isEmpty" class="chat-intro">
        <div class="intro-mark">
          <svg viewBox="0 0 56 56" fill="none" aria-hidden="true">
            <rect x="1" y="1" width="54" height="54" rx="16" stroke="var(--border-hover)" />
            <circle cx="28" cy="28" r="12.5" fill="var(--primary)" />
            <circle cx="28" cy="28" r="5" fill="#0B0D12" />
            <circle cx="43" cy="14" r="4" fill="var(--accent)" />
          </svg>
        </div>

        <h2 class="intro-title">告诉它你想看什么</h2>
        <p class="intro-desc">
          助手能搜索资源、提交下载、查看进度、查番剧库、拉起播放，也能把没归类的合集归类入库 ——
          删除这类不可逆的动作会在对话里给一张卡片，要你点一下才会执行。它做事的过程会以步骤形式出现在回答里，
          你能看到它搜了什么、提交了什么。
        </p>

        <div class="intro-cards">
          <div v-for="item in CAPABILITIES" :key="item.title" class="intro-card">
            <span class="card-icon"><AppIcon :name="item.icon" :size="16" /></span>
            <p class="card-title">{{ item.title }}</p>
            <button class="card-example" type="button" @click="useExample(item.example)">
              {{ item.example }}
            </button>
          </div>
        </div>
      </div>

      <!-- 对话 -->
      <div v-else class="chat-messages">
        <ChatMessageItem
          v-for="message in chat.messages"
          :key="message.id"
          :message="message"
          @decide="chat.confirmPending"
        />
      </div>

      <div ref="bottom" class="chat-anchor" />
    </div>

    <ChatComposer ref="composer" :streaming="chat.streaming" @send="send" @stop="chat.abort()" />
  </div>
</template>

<style scoped>
.chat-page {
  display: flex;
  flex-direction: column;
  min-height: 100%;
  max-width: var(--content-max);
  margin: 0 auto;
  padding: var(--sp-6) var(--sp-6) 0;
}

.chat-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--sp-5);
  flex-wrap: wrap;
  padding-bottom: var(--sp-5);
  border-bottom: 1px solid var(--border);
}

.chat-stream {
  flex: 1;
  padding: var(--sp-6) 0 var(--sp-4);
}

.chat-messages {
  display: flex;
  flex-direction: column;
  gap: var(--sp-6);
  max-width: 820px;
  margin: 0 auto;
}

.chat-skeletons {
  display: flex;
  flex-direction: column;
  gap: var(--sp-5);
  max-width: 820px;
  margin: 0 auto;
}

/* ---------------- 开场 ---------------- */
.chat-intro {
  max-width: 720px;
  margin: 0 auto;
  padding-top: var(--sp-5);
  text-align: left;
}

.intro-mark svg {
  width: 56px;
  height: 56px;
}

.intro-title {
  margin-top: var(--sp-5);
  font-family: var(--font-display);
  font-size: var(--fs-2xl);
  font-weight: 600;
  letter-spacing: -0.02em;
}

.intro-desc {
  max-width: 62ch;
  margin-top: var(--sp-3);
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

.intro-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: var(--sp-3);
  margin-top: var(--sp-6);
}

.intro-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-4);
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  transition: border-color var(--dur-fast) var(--ease-out);
}

.intro-card:hover {
  border-color: var(--border-hover);
}

.card-icon {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: var(--radius-sm);
  background: var(--primary-soft);
  color: var(--primary);
}

.card-title {
  font-size: var(--fs-md);
  font-weight: 500;
}

.card-example {
  text-align: left;
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--text-muted);
  transition: color var(--dur-fast) var(--ease-out);
}

.card-example:hover {
  color: var(--accent);
}

.chat-anchor {
  height: 1px;
}

@media (max-width: 720px) {
  .chat-page {
    padding: var(--sp-5) var(--sp-4) 0;
  }
}
</style>
