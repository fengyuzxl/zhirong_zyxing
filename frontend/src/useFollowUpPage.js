import { computed, ref, watch } from 'vue'

export function useFollowUpPage(filteredRows, search) {
  const pageSize = ref(1)
  const page = ref(1)
  const total = computed(() => filteredRows.value.length)
  const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))
  const rows = computed(() => filteredRows.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value))

  watch(search, () => { page.value = 1 })
  watch(pageSize, (size, previousSize) => {
    page.value = Math.min(totalPages.value, Math.floor((page.value - 1) * previousSize / size) + 1)
  })
  watch(totalPages, pages => { page.value = Math.min(page.value, pages) })

  return { page, pageSize, total, totalPages, rows }
}
