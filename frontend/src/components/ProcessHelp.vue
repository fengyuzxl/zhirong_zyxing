<script setup>
import { computed, onMounted, onUnmounted, ref } from "vue";
import { CircleHelp } from "lucide-vue-next";
import ProcessDialog from "./ProcessDialog.vue";

const items = [
  { key: "requirements", label: "办理须知" },
  { key: "records", label: "关联记录" },
  { key: "guide", label: "操作与数据说明" },
];
const menu = ref(false);
const article = ref(null);
const position = ref(null);
const style = computed(() => position.value
  ? { left: position.value.x + "px", top: position.value.y + "px", right: "auto", bottom: "auto" }
  : {});
const host = ref(null)
const trigger = ref(null)
function outside(e) {
  if (!host.value?.contains(e.target)) menu.value = false
}
function reset() { position.value = null; drag = null; moved = false }
onMounted(() => {
  window.addEventListener('resize',reset)
  document.addEventListener('focusin',outside)
  document.addEventListener('pointerdown',outside)
})
onUnmounted(() => {
  window.removeEventListener('resize',reset)
  document.removeEventListener('focusin',outside)
  document.removeEventListener('pointerdown',outside)
})
let drag;
let moved = false;

function start(event) {
  if (event.button !== 0 || innerWidth <= 760) return;
  const bounds = event.currentTarget.getBoundingClientRect();
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY, bounds };
  moved = false;
  event.currentTarget.setPointerCapture(event.pointerId);
}

function move(event) {
  if (drag?.id !== event.pointerId) return;
  const dx = event.clientX - drag.x;
  const dy = event.clientY - drag.y;
  if (!moved && Math.hypot(dx, dy) < 6) return;
  moved = true;
  menu.value = false;
  position.value = {
    x: Math.max(8, Math.min(innerWidth - drag.bounds.width - 8, drag.bounds.left + dx)),
    y: Math.max(8, Math.min(innerHeight - drag.bounds.height - (innerWidth <= 760 ? 88 : 8), drag.bounds.top + dy)),
  };
}

function toggle(event) {
  if (!moved || event.detail === 0) menu.value = !menu.value;
  moved = false;
}
</script>

<template>
  <div
    ref="host" class="floating-process-help"
    :class="{ 'menu-from-left': position && position.x < 200, 'menu-below': position && position.y < 210 }"
    :style="style"
    @keydown.esc="menu = false; trigger?.focus()"
  >
    <button
      type="button"
      ref="trigger" class="help-trigger"
      aria-label="办理帮助"
      :aria-expanded="menu"
      aria-controls="process-help-menu"
      title="办理帮助"
      @pointerdown="start"
      @pointermove="move"
      @pointerup="drag = null"
      @pointercancel="drag = null; moved = false"
      @click="toggle"
    ><CircleHelp :size="22" aria-hidden="true"/></button>
    <nav v-if="menu" id="process-help-menu" class="help-menu" aria-label="办理帮助目录">
      <button v-for="item in items" :key="item.key" type="button" @click="trigger?.focus(); article = item; menu = false">
        {{ item.label }}
      </button>
    </nav>
  </div>
  <ProcessDialog :open="Boolean(article)" :title="article?.label" @close="article = null">
    <slot v-if="article" :name="article.key" />
    <template #actions><button type="button" class="secondary" @click="article = null">关闭</button></template>
  </ProcessDialog>
</template>

<style scoped>
.floating-process-help { position: fixed; right: 18px; bottom: 106px; z-index: 24; }
.help-trigger {
  display: grid;
  place-items: center;
  box-sizing: border-box;
  width: 46px;
  height: 46px;
  padding: 0;
  border: 1px solid #b8d0ef;
  border-radius: 50%;
  background: #fff;
  color: #20538f;
  box-shadow: 0 4px 14px #17395e25;
  font: inherit;
  font-size: 24px;
  font-weight: 700;
  line-height: 1;
  cursor: grab;
  touch-action: none;
  user-select: none;
}
.help-trigger:active { cursor: grabbing; }
.help-menu {
  position: absolute;
  right: 0;
  bottom: calc(100% + 7px);
  display: grid;
  width: 172px;
  padding: 5px;
  border: 1px solid #d5e3f3;
  border-radius: 9px;
  background: white;
  box-shadow: 0 6px 18px #15395d26;
}
.menu-from-left .help-menu { left: 0; right: auto; }
.menu-below .help-menu { top: calc(100% + 7px); bottom: auto; }
.help-menu button { border: 0; border-radius: 6px; background: transparent; color: #21486f; padding: 10px; font: inherit; text-align: left; cursor: pointer; }
.help-menu button:hover, .help-menu button:focus-visible { background: #eaf3ff; }
@media (max-width: 540px) { .floating-process-help { right: 9px; bottom: 75px; } }
</style>
