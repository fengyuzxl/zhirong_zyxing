<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import FollowUpHeading from './FollowUpHeading.vue'
import FollowUpPagination from './FollowUpPagination.vue'

const props = defineProps({
  title: String,
  searchLabel: String,
  placeholder: String,
  loading: Boolean,
  error: String,
  empty: String,
  total: Number,
  totalPages: Number,
})
const emit = defineEmits(['refresh'])
const search = defineModel('search', { type: String, required: true })
const page = defineModel('page', { type: Number, required: true })
const pageSize = defineModel('pageSize', { type: Number, required: true })
const panel = ref(null)
const tableArea = ref(null)
let observer

function fitPanel() {
  if (!panel.value || !tableArea.value) return
  const top = panel.value.getBoundingClientRect().top + window.scrollY
  panel.value.style.setProperty('--follow-up-start', `${Math.ceil(top)}px`)
  const style = getComputedStyle(tableArea.value)
  const headerHeight = parseFloat(style.getPropertyValue('--follow-up-header-height'))
  const rowHeight = parseFloat(style.getPropertyValue('--follow-up-row-height'))
  pageSize.value = Math.max(1, Math.floor((tableArea.value.clientHeight - headerHeight) / rowHeight))
}

watch([page, search], () => {
  if (tableArea.value) tableArea.value.scrollTop = 0
})

onMounted(() => {
  fitPanel()
  window.addEventListener('resize', fitPanel)
  observer = new ResizeObserver(fitPanel)
  const header = panel.value.closest('main')?.querySelector(':scope > header')
  const sidebar = panel.value.closest('.layout')?.querySelector(':scope > aside')
  if (header) observer.observe(header)
  if (sidebar) observer.observe(sidebar)
  observer.observe(tableArea.value)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  window.removeEventListener('resize', fitPanel)
})
</script>

<template>
  <section ref="panel" class="panel follow-up-screen">
    <FollowUpHeading :title="props.title" :loading="loading" @refresh="emit('refresh')" />
    <label class="follow-up-search">
      {{ searchLabel }}
      <input v-model="search" type="search" :placeholder="placeholder" />
    </label>
    <div ref="tableArea" class="follow-up-table"
      :tabindex="total ? 0 : undefined" :aria-label="title + '列表'" :aria-busy="loading">
      <p v-if="loading" class="follow-up-state" role="status">正在读取…</p>
      <p v-else-if="error" class="follow-up-state form-error" role="alert">{{ error }}</p>
      <p v-else-if="!total" class="follow-up-state">{{ search ? '没有符合搜索条件的记录。' : empty }}</p>
      <slot v-else />
    </div>
    <FollowUpPagination v-model:page="page" :page-size="pageSize" :total="total" :total-pages="totalPages" />
  </section>
</template>
