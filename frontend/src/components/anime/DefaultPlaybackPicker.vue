<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import { playApi } from '@/api/play'
import type { PlaybackPreference } from '@/api/types'
import { PLAYBACK_PREFERENCES, preferenceLabelOf, preferenceShortOf } from '@/utils/playback'
import { describeError } from '@/api/request'
import { useUiStore } from '@/stores/ui'

/**
 * 番剧库页头的「默认播放方式」选择器（规格 7.5）。
 *
 * 这里改的只是「默认指向哪边」。判定规则本身在后端（规格 4.5），所以改完**不需要**重新拉
 * 番剧列表 —— 列表里没有播放字段，下一次取剧集会带上按新偏好算好的值。
 *
 * 当前档取不到时按 auto 显示并**如实说一句**：界面上显示的档必须与实际生效的是同一个，
 * 猜一个值会让人以为已经设好了。
 */
const ui = useUiStore()

const menuOpen = ref(false)
const loading = ref(false)
const saving = ref(false)
const preference = ref<PlaybackPreference>('auto')

const buttonText = computed(() => `默认：${preferenceShortOf(preference.value)}`)

onMounted(() => {
  void load()
})

async function load() {
  loading.value = true
  try {
    preference.value = (await playApi.preference()).preference
  } catch (error) {
    preference.value = 'auto'
    ui.toast.warn('读不到默认播放方式', describeError(error))
  } finally {
    loading.value = false
  }
}

async function choose(next: PlaybackPreference) {
  menuOpen.value = false
  if (next === preference.value || saving.value) return
  saving.value = true
  try {
    const saved = (await playApi.setPreference(next)).preference
    preference.value = saved
    const hint = PLAYBACK_PREFERENCES.find((p) => p.value === saved)?.hint ?? ''
    ui.toast.success(`默认播放方式已改为「${preferenceLabelOf(saved)}」`, hint)
  } catch (error) {
    // 失败时不改本地显示：界面上的档必须一直是后端真的存着的那个
    ui.toast.error('设置失败', describeError(error))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="default-picker">
    <button
      class="btn"
      type="button"
      :disabled="loading || saving"
      :aria-expanded="menuOpen"
      aria-label="设置默认播放方式"
      @click="menuOpen = !menuOpen"
    >
      <AppIcon name="play-circle" :size="15" />
      {{ buttonText }}
      <AppIcon name="chevron-down" :size="14" />
    </button>

    <div v-if="menuOpen" class="play-menu">
      <!-- 点空白处关掉：铺满的透明层，不挂 document 监听，组件卸载时没有残留 -->
      <div class="play-menu-backdrop" @click="menuOpen = false" />
      <ul class="play-menu-list" role="menu">
        <li v-for="option in PLAYBACK_PREFERENCES" :key="option.value">
          <button class="play-menu-item" type="button" role="menuitem" @click="choose(option.value)">
            <AppIcon name="play-circle" :size="15" />
            <span class="play-menu-label">
              {{ option.label }}
              <em class="play-menu-hint">{{ option.hint }}</em>
            </span>
            <AppIcon v-if="option.value === preference" name="check" :size="15" />
            <span v-else class="play-menu-gap" />
          </button>
        </li>
      </ul>
      <p class="play-menu-reason">
        这里改的是「默认指向哪边」。详情页那个按钮仍然可以按单集选另一边。
      </p>
    </div>
  </div>
</template>

<style scoped>
/* .play-menu* 的样式在全局 controls.css 里：与详情页的播放菜单共用同一套外观 */

.default-picker {
  position: relative;
  display: flex;
  align-items: center;
}

/* 页头这一排在屏幕右侧，菜单往左展开，否则会顶出视口 */
.default-picker .play-menu {
  left: auto;
  right: 0;
}
</style>
