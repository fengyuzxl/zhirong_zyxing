<script setup>
import ProcessDialog from './ProcessDialog.vue'

defineProps({ open: Boolean, title: String, sections: Array, busy: Boolean })
defineEmits(['close'])
</script>

<template>
  <ProcessDialog :open="open" :title="title" :busy="busy" @close="$emit('close')">
    <div class="follow-up-detail-sections">
      <section v-for="section in sections" :key="section.title">
        <h3 v-if="section.title">{{ section.title }}</h3>
        <dl>
          <template v-for="[label, value] in section.fields" :key="label">
            <dt>{{ label }}</dt>
            <dd>{{ value ?? '—' }}</dd>
          </template>
        </dl>
      </section>
    </div>
    <slot />
    <template #actions>
      <button type="button" class="secondary" :disabled="busy" @click="$emit('close')">关闭</button>
      <slot name="actions" />
    </template>
  </ProcessDialog>
</template>

<style scoped>
.follow-up-detail-sections { display: grid; gap: 14px; }
.follow-up-detail-sections section { min-width: 0; }
.follow-up-detail-sections h3 { margin: 0 0 6px; font-size: 15px; }
.follow-up-detail-sections dl {
  display: grid;
  grid-template-columns: minmax(96px, 28%) minmax(0, 1fr);
  margin: 0;
  overflow: hidden;
  border: 1px solid #e1e9f3;
  border-radius: 8px;
}
.follow-up-detail-sections dt,
.follow-up-detail-sections dd { margin: 0; padding: 7px 10px; border-bottom: 1px solid #edf2f8; }
.follow-up-detail-sections dt { color: #45617b; background: #f5f8fc; }
.follow-up-detail-sections dd { overflow-wrap: anywhere; }
.follow-up-detail-sections :is(dt,dd):nth-last-child(-n+2) { border-bottom: 0; }
</style>
