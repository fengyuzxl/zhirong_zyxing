<script setup>
defineProps({
  page: Number,
  pageSize: Number,
  total: Number,
  totalPages: Number,
})
defineEmits(['update:page'])
</script>

<template>
  <nav class="follow-up-pagination" aria-label="待跟进列表分页">
    <span aria-live="polite">
      {{ total ? (page - 1) * pageSize + 1 : 0 }}–{{ Math.min(page * pageSize, total) }} / 共 {{ total }} 条
    </span>
    <div>
      <button type="button" class="secondary" :disabled="page <= 1" @click="$emit('update:page', page - 1)">上一页</button>
      <span>第 {{ page }} / {{ totalPages }} 页</span>
      <button type="button" class="secondary" :disabled="page >= totalPages" @click="$emit('update:page', page + 1)">下一页</button>
    </div>
  </nav>
</template>

<style scoped>
.follow-up-pagination,
.follow-up-pagination div {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}
.follow-up-pagination { justify-content: space-between; margin-top: 12px; }
.follow-up-pagination button { margin: 0; }
</style>
