<script setup lang="ts">
/** 开关：用于订阅的「启用」「自动下载」。 */
const props = withDefaults(
  defineProps<{
    modelValue: boolean
    label?: string
    disabled?: boolean
  }>(),
  { label: '', disabled: false },
)

const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void }>()

function toggle() {
  if (props.disabled) return
  emit('update:modelValue', !props.modelValue)
}
</script>

<template>
  <button
    class="switch"
    :class="{ on: props.modelValue }"
    type="button"
    role="switch"
    :aria-checked="props.modelValue"
    :aria-label="props.label || undefined"
    :disabled="props.disabled"
    @click="toggle"
  >
    <span class="switch-track"><span class="switch-thumb" /></span>
    <span v-if="props.label" class="switch-label">{{ props.label }}</span>
  </button>
</template>

<style scoped>
.switch {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  color: var(--text-secondary);
  transition: color var(--dur-fast) var(--ease-out);
}

.switch:hover:not(:disabled) {
  color: var(--text-primary);
}

.switch:disabled {
  opacity: 0.5;
}

.switch-track {
  position: relative;
  width: 34px;
  height: 19px;
  border-radius: var(--radius-pill);
  background: #2b313d;
  border: 1px solid var(--border-hover);
  transition: background var(--dur) var(--ease-out), border-color var(--dur) var(--ease-out);
}

.switch-thumb {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 13px;
  height: 13px;
  border-radius: 50%;
  background: var(--text-muted);
  transition: transform var(--dur) var(--ease-spring), background var(--dur) var(--ease-out);
}

.switch.on .switch-track {
  background: var(--primary-soft);
  border-color: var(--primary-line);
}

.switch.on .switch-thumb {
  transform: translateX(15px);
  background: var(--primary);
}

.switch-label {
  font-size: var(--fs-sm);
}
</style>
