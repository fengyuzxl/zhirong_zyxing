<script setup>
import { onBeforeUnmount, ref, watch } from "vue";

const props = defineProps({ open: Boolean, title: String, busy: Boolean });
const emit = defineEmits(["close"]);
const dialog = ref(null);
let trigger;

function close() {
  if (!props.busy) emit("close");
}

function restoreFocus() {
  if (trigger?.isConnected) trigger.focus({ preventScroll: true });
  trigger = null;
}

watch(() => props.open, (open) => {
  if (open) {
    trigger = document.activeElement;
    dialog.value.showModal();
  } else if (dialog.value.open) {
    dialog.value.close();
    restoreFocus();
  }
}, { flush: "post" });

onBeforeUnmount(() => {
  if (dialog.value?.open) dialog.value.close();
  restoreFocus();
});
</script>

<template>
  <dialog ref="dialog" class="process-dialog" :aria-label="title" @cancel.prevent="close">
    <div class="dialog-heading">
      <h2>{{ title }}</h2>
      <button type="button" class="dialog-close" aria-label="关闭" :disabled="busy" @click="close">×</button>
    </div>
    <div class="dialog-body"><slot /></div>
    <div class="dialog-actions"><slot name="actions" /></div>
  </dialog>
</template>

<style scoped>
.process-dialog {
  width: min(600px, calc(100vw - 28px));
  max-width: none;
  max-height: calc(100dvh - 28px);
  margin: auto;
  padding: 0;
  border: 1px solid #dce5f0;
  border-radius: 14px;
  background: #fff;
  color: #173552;
  text-align: left;
  box-shadow: 0 22px 70px #13274454;
}

.process-dialog[open] { display: flex; flex-direction: column; }
.process-dialog::backdrop { background: #11264080; }
.dialog-heading,
.dialog-actions { display: flex; align-items: center; gap: 10px; padding: 14px 22px; }
.dialog-heading { justify-content: space-between; border-bottom: 1px solid #e5edf6; }
.dialog-heading h2 { margin: 0; font-size: 20px; }
.dialog-body { padding: 16px 22px; overflow-y: auto; overscroll-behavior: contain; }
.dialog-actions { justify-content: flex-end; flex-wrap: wrap; border-top: 1px solid #e5edf6; background: #f8fafd; }
.dialog-actions :slotted(button) { min-height: 40px; margin: 0; }
.dialog-close { padding: 4px 9px; border: 0; border-radius: 6px; background: #edf3fb; color: #254e78; cursor: pointer; font-size: 22px; line-height: 1; }
.dialog-close:disabled { opacity: .55; cursor: wait; }
@media (max-width: 540px) {
  .dialog-heading, .dialog-body, .dialog-actions { padding-inline: 14px; }
}
</style>
