<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppModal from '@/components/ui/AppModal.vue'
import EmptyState from '@/components/ui/EmptyState.vue'
import ProgressBar from '@/components/ui/ProgressBar.vue'
import SkeletonBlock from '@/components/ui/SkeletonBlock.vue'
import StatTile from '@/components/ui/StatTile.vue'
import DownloadRow from '@/components/download/DownloadRow.vue'
import ClassifyModal from '@/components/download/ClassifyModal.vue'
import { useDownloadStore } from '@/stores/downloads'
import { useUiStore } from '@/stores/ui'
import { describeError } from '@/api'
import type { DownloadTask, ImportResult } from '@/api/types'
import { formatPercent, formatRelative, formatSpeed } from '@/utils/format'
import { downloadCompleted } from '@/utils/status'

const downloads = useDownloadStore()
const ui = useUiStore()

const deleteTarget = ref<DownloadTask | null>(null)
const classifyTarget = ref<DownloadTask | null>(null)
const deleting = ref(false)

const sections = computed<
  { key: string; title: string; items: DownloadTask[]; hint?: string }[]
>(() => [
  {
    key: 'unclassified',
    title: '未归类',
    items: downloads.unclassified,
    hint: '这些任务已经下完，但没归到任何番剧下，所以文件一集都没进番剧库。归类之后会立刻登记。',
  },
  { key: 'active', title: '正在下载', items: downloads.active },
  { key: 'paused', title: '已暂停', items: downloads.paused.filter((t) => !downloadCompleted(t.state)) },
  // 未归类的已下完任务放在上面单独一组，这里排除掉，免得同一条在两处出现
  { key: 'finished', title: '已完成', items: downloads.finished.filter((t) => t.animeId) },
])

const hasAny = computed(() => downloads.tasks.length > 0)
const showSkeleton = computed(() => downloads.loading && !hasAny.value)

const lastUpdatedText = computed(() =>
  downloads.lastUpdated ? formatRelative(downloads.lastUpdated) : '尚未同步',
)

onMounted(() => downloads.startPolling())
onUnmounted(() => downloads.stopPolling())

/**
 * 同步结果必须分「真的入库了」和「什么都没登记」两种口径来报。
 * 以前这里不管后端做了什么，一律显示「已同步到剧集表」——
 * 任务没关联番剧时后端一集都没入库，用户却得到一条成功提示。
 */
async function onSync(task: DownloadTask) {
  try {
    const result = await downloads.sync(task.torrentHash)
    if (result.skipped) ui.toast.warn('没有入库', result.message)
    else ui.toast.success('已入库', result.message)
  } catch (error) {
    ui.toast.error('同步失败', describeError(error))
  }
}

function openClassify(task: DownloadTask) {
  classifyTarget.value = task
}

function onClassified(result: ImportResult) {
  classifyTarget.value = null
  if (result.skipped) ui.toast.warn('已归类，但还没入库', result.message)
  else ui.toast.success('已归类并入库', result.message)
}

async function confirmDelete(deleteFiles: boolean) {
  const task = deleteTarget.value
  if (!task) return
  deleting.value = true
  try {
    await downloads.remove(task.torrentHash, deleteFiles)
    ui.toast.success(deleteFiles ? '任务与文件已删除' : '任务已从列表移除')
    deleteTarget.value = null
  } catch (error) {
    // 失败时弹窗**不关**（下面只在成功分支里置 null），那个出口就摆在旁边。
    // 不提一句的话，用户碰到 qBittorrent 连不上只会一遍遍点同一个按钮
    ui.toast.error('删除失败', `${describeError(error)}如果 qBittorrent 一时连不上，可用下面的「只从列表移除」。`)
  } finally {
    deleting.value = false
  }
}

/**
 * 只清本地记录，完全不碰 qBittorrent。
 *
 * 刻意做成一个要用户自己点的独立动作，而不是「删除失败就自动退化成它」——
 * 那样任务会从页面上消失，用户以为删掉了，qBittorrent 里其实还在，
 * 正是这次要修的那个谎。代价（文件仍在磁盘上、本地记录没了）必须由用户当面认下。
 */
async function confirmForget() {
  const task = deleteTarget.value
  if (!task) return
  deleting.value = true
  try {
    await downloads.forget(task.torrentHash)
    ui.toast.success('已从列表移除', 'qBittorrent 里的任务和磁盘上的文件都没有被改动。')
    deleteTarget.value = null
  } catch (error) {
    ui.toast.error('移除失败', describeError(error))
  } finally {
    deleting.value = false
  }
}
</script>

<template>
  <div class="page">
    <header class="page-head">
      <div>
        <h1 class="page-title">下载管理</h1>
        <p class="page-sub">
          每 3 秒自动同步一次 qBittorrent
          <span class="dot-sep">·</span>
          上次更新 {{ lastUpdatedText }}
        </p>
      </div>
      <div class="row">
        <button class="btn" type="button" :disabled="downloads.loading" @click="downloads.refresh(false)">
          <AppIcon name="refresh" :size="15" />
          {{ downloads.loading ? '同步中…' : '立即刷新' }}
        </button>
      </div>
    </header>

    <!-- 概览 -->
    <section class="overview">
      <div class="overview-stats">
        <StatTile label="进行中" :value="downloads.active.length" unit="个" tone="primary" />
        <StatTile
          label="当前速度"
          :value="formatSpeed(downloads.totalSpeed)"
          :hint="downloads.totalSpeed ? '合计下载速度' : '当前没有传输'"
        />
        <StatTile label="已完成" :value="downloads.finished.length" unit="个" tone="accent" />
      </div>
      <div class="overview-bar">
        <div class="row-between">
          <span class="bar-label">整体进度</span>
          <span class="bar-value num">{{ formatPercent(downloads.overallProgress, 1) }}</span>
        </div>
        <ProgressBar :value="downloads.overallProgress" :height="6" label="全部任务整体进度" />
      </div>
    </section>

    <!-- 骨架 -->
    <div v-if="showSkeleton" class="task-panel">
      <div v-for="i in 3" :key="i" class="task-skeleton">
        <SkeletonBlock height="22px" width="88px" />
        <SkeletonBlock height="15px" width="64%" />
        <SkeletonBlock height="5px" />
      </div>
    </div>

    <!-- 出错 -->
    <EmptyState
      v-else-if="downloads.error && !hasAny"
      title="没能连上 qBittorrent"
      :description="downloads.error"
    >
      <button class="btn btn-primary" type="button" @click="downloads.refresh(false)">
        <AppIcon name="refresh" :size="15" />
        重试
      </button>
    </EmptyState>

    <!-- 空状态 -->
    <EmptyState
      v-else-if="!hasAny"
      title="没有正在进行的下载"
      description="去「发现资源」搜一部番，挑一条合适的资源提交给 qBittorrent，进度会实时出现在这里。"
    >
      <RouterLink class="btn btn-primary" :to="{ name: 'discover' }">
        <AppIcon name="discover" :size="15" />
        去发现资源
      </RouterLink>
    </EmptyState>

    <!-- 分组列表 -->
    <template v-else>
      <section v-for="section in sections" :key="section.key" class="task-group">
        <template v-if="section.items.length">
          <div class="section-title">
            {{ section.title }}
            <span class="group-count num">{{ section.items.length }}</span>
          </div>
          <p v-if="section.hint" class="section-hint">{{ section.hint }}</p>
          <div class="task-panel">
            <DownloadRow
              v-for="task in section.items"
              :key="task.torrentHash"
              :task="task"
              @sync="onSync"
              @classify="openClassify"
              @remove="deleteTarget = $event"
            />
          </div>
        </template>
      </section>
    </template>

    <!-- 归类：把没归属的任务指到一部番剧下 -->
    <ClassifyModal
      :open="Boolean(classifyTarget)"
      :task="classifyTarget"
      @close="classifyTarget = null"
      @classified="onClassified"
    />

    <!-- 删除确认：三种不同后果的动作，按「动不动 qBittorrent」分开写清楚 -->
    <AppModal
      :open="Boolean(deleteTarget)"
      title="删除下载任务"
      :subtitle="deleteTarget?.name"
      width="460px"
      :mask-closable="false"
      @close="deleteTarget = null"
    >
      <p class="delete-hint">
        从 qBittorrent 移除这个任务。如果选择同时删除文件，已下载的视频会从磁盘上消失，且无法恢复。
      </p>
      <p v-if="deleteTarget?.contentPath" class="delete-path">
        {{ deleteTarget.contentPath }}
      </p>

      <!--
        第三个出口，和上面两个动作的后果完全不同，所以刻意不跟它们挤在同一排主按钮里：
        「删除」是去动 qBittorrent，「只从列表移除」是放弃 qBittorrent、只收拾自己的记录。
        做成排在一起的三个按钮，用户会以为它们只是删得干不干净的区别。
      -->
      <div class="delete-escape">
        <button class="escape-btn" type="button" :disabled="deleting" @click="confirmForget">
          <AppIcon name="list" :size="13" />
          只从列表移除
        </button>
        <span class="escape-hint">
          给 qBittorrent 连不上时用的：只会清掉这里的记录，
          <strong>不碰 qBittorrent</strong>，磁盘上的文件也原样保留。
        </span>
      </div>

      <template #footer>
        <button class="btn btn-ghost" type="button" @click="deleteTarget = null">取消</button>
        <button class="btn" type="button" :disabled="deleting" @click="confirmDelete(false)">
          仅移除任务
        </button>
        <button class="btn btn-danger" type="button" :disabled="deleting" @click="confirmDelete(true)">
          <AppIcon name="trash" :size="15" />
          同时删除文件
        </button>
      </template>
    </AppModal>
  </div>
</template>

<style scoped>
.overview {
  display: grid;
  grid-template-columns: 1fr 320px;
  gap: 0;
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  margin-bottom: var(--sp-6);
  overflow: hidden;
}

.overview-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
}

.overview-stats > :deep(.stat) + :deep(.stat) {
  border-left: 1px solid var(--border);
}

.overview-bar {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: var(--sp-3);
  padding: var(--sp-5);
  border-left: 1px solid var(--border);
  background: var(--bg-sunken);
}

.bar-label {
  font-size: var(--fs-sm);
  color: var(--text-secondary);
}

.bar-value {
  font-size: var(--fs-lg);
  font-weight: 600;
  color: var(--text-primary);
}

.task-group {
  margin-bottom: var(--sp-6);
}

.group-count {
  font-family: var(--font-sans);
  font-size: var(--fs-xs);
  color: var(--text-muted);
}

.section-hint {
  margin: -4px 0 var(--sp-3);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
  color: var(--text-muted);
}

.task-panel {
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.task-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-5);
  border-bottom: 1px solid var(--border);
}

.delete-hint {
  font-size: var(--fs-md);
  line-height: var(--lh-loose);
  color: var(--text-secondary);
}

.delete-path {
  margin-top: var(--sp-3);
  padding: var(--sp-2) var(--sp-3);
  background: var(--bg-sunken);
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  font-family: var(--font-mono);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  word-break: break-all;
}

/* 第三个出口：与上面两个动作分开放，免得看起来只是「删得干不干净」的区别 */
.delete-escape {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-3);
  margin-top: var(--sp-5);
  padding-top: var(--sp-4);
  border-top: 1px dashed var(--border);
}

.escape-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: none;
  height: 28px;
  padding: 0 var(--sp-3);
  background: transparent;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  color: var(--text-secondary);
  font-size: var(--fs-xs);
  cursor: pointer;
  transition: background 0.15s, color 0.15s, border-color 0.15s;
}

.escape-btn:hover:not(:disabled) {
  background: var(--bg-sunken);
  border-color: var(--border-strong);
  color: var(--text-primary);
}

.escape-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.escape-hint {
  font-size: var(--fs-xs);
  line-height: var(--lh-normal);
  color: var(--text-muted);
}

.escape-hint strong {
  color: var(--text-secondary);
  font-weight: 600;
}

.dot-sep {
  margin: 0 6px;
  color: var(--border-strong);
}

@media (max-width: 1000px) {
  .overview {
    grid-template-columns: 1fr;
  }

  .overview-bar {
    border-left: none;
    border-top: 1px solid var(--border);
  }
}

@media (max-width: 640px) {
  .overview-stats {
    grid-template-columns: 1fr;
  }

  .overview-stats > :deep(.stat) + :deep(.stat) {
    border-left: none;
    border-top: 1px solid var(--border);
  }
}
</style>
