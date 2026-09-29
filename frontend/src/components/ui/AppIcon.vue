<script setup lang="ts">
/**
 * 内联图标集（24×24 线性图标，stroke 跟随 currentColor）。
 * 不用组件库，图标全部自绘，保证与深色霓虹主题的线重一致。
 */
const ICONS: Record<string, string> = {
  library:
    '<rect x="3" y="4.5" width="18" height="15" rx="2"/><path d="M7.5 4.5v15M16.5 4.5v15M3 9h4.5M3 15h4.5M16.5 9H21M16.5 15H21"/>',
  discover:
    '<circle cx="12" cy="12" r="9"/><path d="m15.6 8.4-2.3 5.3-5.3 2.3 2.3-5.3z"/>',
  download: '<path d="M12 3v12"/><path d="m7 11 5 5 5-5"/><path d="M4 20h16"/>',
  rss: '<circle cx="5" cy="19" r="1.4" fill="currentColor" stroke="none"/><path d="M4 11a9 9 0 0 1 9 9"/><path d="M4 5a15 15 0 0 1 15 15"/>',
  sparkle:
    '<path d="M11 3.4 12.7 8.3 17.6 10 12.7 11.7 11 16.6 9.3 11.7 4.4 10 9.3 8.3z"/><path d="m18.2 15.4.6 1.8 1.8.6-1.8.6-.6 1.8-.6-1.8-1.8-.6 1.8-.6z"/>',
  settings:
    '<circle cx="12" cy="12" r="3.2"/><path d="M19.5 13.4a7.7 7.7 0 0 0 0-2.8l1.6-1.2-1.8-3.1-1.9.7a7.8 7.8 0 0 0-2.4-1.4L14.6 3.6h-3.6L10.6 5.6a7.8 7.8 0 0 0-2.4 1.4l-1.9-.7L4.5 8.4l1.6 1.2a7.7 7.7 0 0 0 0 2.8l-1.6 1.2 1.8 3.1 1.9-.7a7.8 7.8 0 0 0 2.4 1.4l.4 2h3.6l.4-2a7.8 7.8 0 0 0 2.4-1.4l1.9.7 1.8-3.1z"/>',
  search: '<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4.5 4.5"/>',
  close: '<path d="m6 6 12 12M18 6 6 18"/>',
  'chevron-down': '<path d="m6 9.5 6 6 6-6"/>',
  'chevron-right': '<path d="m9.5 6 6 6-6 6"/>',
  'chevron-left': '<path d="m14.5 6-6 6 6 6"/>',
  'arrow-left': '<path d="M19 12H5"/><path d="m11 6-6 6 6 6"/>',
  check: '<path d="m4.5 12.5 5 5 10-11"/>',
  play: '<path d="M8 5.2v13.6L19 12z"/>',
  'play-circle': '<circle cx="12" cy="12" r="9"/><path d="M10 8.4v7.2l6-3.6z"/>',
  pause: '<path d="M9.5 5v14M14.5 5v14"/>',
  stop: '<rect x="6.5" y="6.5" width="11" height="11" rx="1.5"/>',
  trash:
    '<path d="M4 7h16"/><path d="M9.5 7V4.5h5V7"/><path d="m6.5 7 .9 12.5h9.2L17.5 7"/>',
  refresh: '<path d="M20 12a8 8 0 1 1-2.4-5.7"/><path d="M20 4v4.5h-4.5"/>',
  folder: '<path d="M3 7.5A2 2 0 0 1 5 5.5h3.8l2 2.5H19a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  minus: '<path d="M5 12h14"/>',
  external:
    '<path d="M14 4h6v6"/><path d="m20 4-8.5 8.5"/><path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5"/>',
  alert: '<path d="M12 4.5 21 19.5H3z"/><path d="M12 10v4"/><circle cx="12" cy="17" r=".9" fill="currentColor" stroke="none"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5.5"/><circle cx="12" cy="8" r=".9" fill="currentColor" stroke="none"/>',
  'check-circle': '<circle cx="12" cy="12" r="9"/><path d="m8 12.2 2.8 2.8L16 9.5"/>',
  'x-circle': '<circle cx="12" cy="12" r="9"/><path d="m9.3 9.3 5.4 5.4M14.7 9.3l-5.4 5.4"/>',
  'alert-circle': '<circle cx="12" cy="12" r="9"/><path d="M12 7.5V13"/><circle cx="12" cy="16.2" r=".9" fill="currentColor" stroke="none"/>',
  star: '<path d="m12 3.8 2.6 5.3 5.9.8-4.3 4.1 1 5.8-5.2-2.8-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z"/>',
  send: '<path d="M20.5 3.5 3.8 10.2l6.6 2.5 2.4 6.6z"/><path d="m10.4 12.7 4.6-4.6"/>',
  film: '<rect x="3" y="5.5" width="18" height="13" rx="2"/><path d="M8 5.5v13M16 5.5v13"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7v5.2l3.3 2"/>',
  drive:
    '<path d="M3 13 5.6 5.5h12.8L21 13v4.5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><path d="M3 13h18"/><circle cx="7" cy="16.3" r=".9" fill="currentColor" stroke="none"/><circle cx="17" cy="16.3" r=".9" fill="currentColor" stroke="none"/>',
  database:
    '<ellipse cx="12" cy="6.5" rx="8" ry="3"/><path d="M4 6.5v11c0 1.7 3.6 3 8 3s8-1.3 8-3v-11"/><path d="M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"/>',
  key: '<circle cx="7.5" cy="12" r="3.5"/><path d="M11 12h9.5"/><path d="M17.5 12v3M20 12v2"/>',
  image: '<rect x="3" y="4.5" width="18" height="15" rx="2"/><circle cx="8.5" cy="9.5" r="1.6"/><path d="m4 17 5-4.5 4 3.5 3-2.6 4 3.6"/>',
  filter: '<path d="M4 6.5h16M7 12h10M10 17.5h4"/>',
  sliders: '<path d="M5 8h14M5 16h14"/><circle cx="10" cy="8" r="2"/><circle cx="15" cy="16" r="2"/>',
  list: '<path d="M4 7h16M4 12h16M4 17h10"/>',
  grid: '<rect x="4" y="4" width="7" height="7" rx="1.5"/><rect x="13" y="4" width="7" height="7" rx="1.5"/><rect x="4" y="13" width="7" height="7" rx="1.5"/><rect x="13" y="13" width="7" height="7" rx="1.5"/>',
  copy: '<rect x="8.5" y="8.5" width="11" height="11" rx="2"/><path d="M15.5 5.5h-9a2 2 0 0 0-2 2v9"/>',
  zap: '<path d="M13.2 3 5.5 13.4h5.3L10.8 21l7.7-10.4h-5.3z"/>',
  bolt: '<path d="M13.2 3 5.5 13.4h5.3L10.8 21l7.7-10.4h-5.3z"/>',
  'panel-left': '<rect x="3" y="4.5" width="18" height="15" rx="2"/><path d="M9.5 4.5v15"/>',
  signal: '<path d="M5 18v-3M9.7 18v-6M14.3 18v-9M19 18V6"/>',
  boltOff: '<path d="M4 4l16 16"/>',
  brain:
    '<path d="M9.5 4.5A3 3 0 0 0 6.6 8a3 3 0 0 0-1.1 5.6A3 3 0 0 0 8 18.6a2.6 2.6 0 0 0 4-1.2V7a2.6 2.6 0 0 0-2.5-2.5z"/><path d="M14.5 4.5A3 3 0 0 1 17.4 8a3 3 0 0 1 1.1 5.6A3 3 0 0 1 16 18.6a2.6 2.6 0 0 1-4-1.2"/>',
  chat: '<path d="M20 12.5c0 3.6-3.6 6.5-8 6.5a10 10 0 0 1-2.4-.3L5 21l1.2-3.5A6 6 0 0 1 4 12.5C4 8.9 7.6 6 12 6s8 2.9 8 6.5z"/>',
  eye: '<path d="M2.8 12S6.5 6 12 6s9.2 6 9.2 6-3.7 6-9.2 6-9.2-6-9.2-6z"/><circle cx="12" cy="12" r="2.6"/>',
  hourglass: '<path d="M7 4h10M7 20h10"/><path d="M8 4c0 4 8 4 8 8s-8 4-8 8"/>',
  link: '<path d="M10 14a4 4 0 0 1 0-5.7l2.8-2.8a4 4 0 0 1 5.7 5.7l-1.4 1.4"/><path d="M14 10a4 4 0 0 1 0 5.7l-2.8 2.8a4 4 0 0 1-5.7-5.7l1.4-1.4"/>',
  'more-vertical': '<circle cx="12" cy="6" r="1.4" fill="currentColor" stroke="none"/><circle cx="12" cy="12" r="1.4" fill="currentColor" stroke="none"/><circle cx="12" cy="18" r="1.4" fill="currentColor" stroke="none"/>',
  wifi: '<path d="M2.5 9a14 14 0 0 1 19 0"/><path d="M6 12.5a9 9 0 0 1 12 0"/><path d="M9.2 16a4.5 4.5 0 0 1 5.6 0"/><circle cx="12" cy="19" r="1" fill="currentColor" stroke="none"/>',
}

const props = withDefaults(
  defineProps<{
    name: string
    size?: number | string
    strokeWidth?: number
  }>(),
  { size: 18, strokeWidth: 1.7 },
)

const markup = (): string => ICONS[props.name] ?? ICONS.info
</script>

<template>
  <svg
    class="app-icon"
    :width="props.size"
    :height="props.size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    :stroke-width="props.strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
    v-html="markup()"
  />
</template>

<style scoped>
.app-icon {
  flex: none;
  display: block;
}
</style>
