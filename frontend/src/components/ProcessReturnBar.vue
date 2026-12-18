<script setup>
import { computed } from "vue";
import { useRoute, useRouter } from "vue-router";
import { session } from "../session";
import { financingReturn, processDefinitions } from "../processFlow";

const route = useRoute();
const router = useRouter();
const active = computed(() => {
  if (!["/finance", "/financing", "/payment"].includes(route.path)) return null;
  const { returnOrderId, returnStep } = route.query;
  if (route.path === "/payment" && typeof returnOrderId === "string" && /^\d+$/.test(returnOrderId)) {
    const step = processDefinitions.payment.steps.find(item => item.key === returnStep);
    return { kind: "payment", step: step?.key || "admin", orderId: returnOrderId };
  }
  const finance = route.path === "/financing" && financingReturn(route.query);
  if (finance) return { kind: route.query.returnKind, ...finance.query };
  try {
    const base = `zhirong-process:${session.user?.enterpriseId || session.user?.enterpriseName}:${session.user?.userId || session.user?.id || session.user?.username}`;
    const saved = JSON.parse(sessionStorage.getItem(base + ":active") || "null");
    return saved && Object.hasOwn(processDefinitions, saved.kind) ? saved : null;
  } catch {
    return null;
  }
});
function returnToProcess() {
  const { kind, step, orderId, applicationId } = active.value;
  router.push({ path: "/business-process/" + kind, query: { step, orderId, applicationId } });
}
</script>

<template>
  <div v-if="active" class="process-return-bar" role="status">
    <b>{{ processDefinitions[active.kind].title }}</b>
    <button class="secondary" @click="returnToProcess">返回办理</button>
  </div>
</template>

<style scoped>
.process-return-bar { position: sticky; top: 80px; z-index: 19; }
@media (max-width: 760px) {
  .process-return-bar { top: 63px; flex-direction: row; align-items: center; padding-block: 8px; }
}
</style>
