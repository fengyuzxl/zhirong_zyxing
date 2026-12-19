<script setup>
import { onMounted, ref } from 'vue'

defineProps({ title: { type: String, required: true }, loading: Boolean })
defineEmits(['refresh'])
const heading = ref(null)

onMounted(() => {
  heading.value?.scrollIntoView({ block: 'start' })
  heading.value?.focus({ preventScroll: true })
})
</script>

<template>
  <div ref="heading" tabindex="-1" class="follow-up-heading">
    <h2>{{ title }}</h2>
    <div class="follow-up-actions">
      <button class="secondary" :disabled="loading" @click="$emit('refresh')">刷新数据</button>
      <RouterLink to="/" class="secondary follow-up-return">返回工作台</RouterLink>
    </div>
  </div>
</template>

<style scoped>
.follow-up-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  scroll-margin-top: 88px;
}
.follow-up-heading h2 { margin: 0; }
.follow-up-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.follow-up-actions :is(button, a) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  min-height: 40px;
  margin: 0;
  padding: 8px 14px;
  font-size: 14px;
  line-height: 1.3;
  text-decoration: none;
}
</style>
