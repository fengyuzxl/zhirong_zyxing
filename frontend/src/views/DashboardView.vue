<script setup>
import DataInventory from "../components/DataInventory.vue";
import { onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { api, session } from "../session";
import { processDefinitions } from "../processFlow";

const router = useRouter();
const health = ref("检测中…");
const enterprises = ref([]);
const mine = ref({});
const error = ref("");
const dashboardTab = ref("hall");
const dashboardTabs = [
  { key: "hall", label: "业务办理大厅", hint: "办理与继续办理" },
  { key: "overview", label: "平台概览", hint: "经营与账户概况" },
  { key: "data", label: "数据与来源", hint: "明细、流向与说明" },
];
const flowCatalog = Object.entries(processDefinitions).map(([key, value]) => ({
  key,
  ...value,
}));
const resumableProcess = ref(null);

function processStorageBase() {
  return `zhirong-process:${session.user?.enterpriseId || session.user?.enterpriseName}:${session.user?.userId || session.user?.id || session.user?.username}`;
}
function restoreProcess() {
  try {
    const active = JSON.parse(
      sessionStorage.getItem(processStorageBase() + ":active") || "null",
    );
    if (active && processDefinitions[active.kind])
      resumableProcess.value = {
        ...active,
        title: processDefinitions[active.kind].title,
        stepTitle:
          processDefinitions[active.kind].steps.find(
            (x) => x.key === active.step,
          )?.title || "开始办理",
      };
  } catch {
    resumableProcess.value = null;
  }
}
function openProcess(key) {
  let step = "source";
  try {
    const active = JSON.parse(
      sessionStorage.getItem(processStorageBase() + ":active") || "null",
    );
    if (
      active?.kind === key &&
      processDefinitions[key]?.steps.some((x) => x.key === active.step)
    )
      step = active.step;
  } catch {}
  router.push({ path: "/business-process/" + key, query: { step } });
}
function continueProcess() {
  if (resumableProcess.value) openProcess(resumableProcess.value.kind);
}

const dataSources = [
  {
    title: "模拟经营情景",
    text: "预置的订单、融资申请、股权投资和财务流水按收款、付款、放款、到账和对账规则连续生成，用于验证业务闭环；不代表外部企业的真实交易数据。",
  },
  {
    title: "公开统计参考",
    text: "国家统计局工业企业统计、中国人民银行社会融资规模报告、国家外汇管理局人民币汇率历史数据，仅用于宏观背景和模型参数，不写入企业账本。",
    url: "https://www.stats.gov.cn/zwfwck/sjfb/202601/t20260127_1962382.html",
    linkText: "查看国家统计局公开统计",
  },
  {
    title: "导入的授权数据",
    text: "CSV 导入记录保留导入来源，但内容是否为真实企业业务仍需核对原始文件及凭据；不能因完成导入就自动认证为真实。",
  },
];

function openFinanceTrace(source) {
  router.push({ path: "/finance", query: { tab: "data", source } });
}

onMounted(async () => {
  restoreProcess();
  try {
    const [healthData, enterpriseData, businessData] = await Promise.all([
      api("/api/health/database"),
      api("/api/system/enterprises"),
      api("/api/auth/my-business"),
    ]);
    health.value = healthData.database ? "数据库已连接" : "数据库异常";
    enterprises.value = enterpriseData;
    mine.value = businessData;
  } catch (e) {
    health.value = "服务异常";
    error.value = e.message;
  }
});
</script>

<template>
  <section class="dashboard">
    <p class="eyebrow">智融财脑 / 工作台</p>
    <h1>企业财务与融资管理平台</h1>
    <p class="intro">默认进入业务办理大厅；概览、数据明细与来源说明通过下方导航按需查看。</p>

    <nav class="dashboard-tabs" aria-label="工作台内容导航">
      <button v-for="tab in dashboardTabs" :key="tab.key" :class="{ active: dashboardTab === tab.key }" @click="dashboardTab = tab.key">
        <strong>{{ tab.label }}</strong><small>{{ tab.hint }}</small>
      </button>
    </nav>

    <section v-if="dashboardTab === 'hall'" class="dashboard-section">
      <article class="panel process-guide-panel">
        <div class="dashboard-panel-title"><div><h2>业务办理大厅</h2><p>围绕一笔业务逐步办理：每一步都有用途说明、经办角色、材料清单和完成条件。系统按实际单据状态放行下一步。</p></div><span>一笔业务 · 连续办理</span></div>
        <div v-if="resumableProcess" class="resume-process"><div><span>上次办理已保留</span><strong>{{ resumableProcess.title }} · {{ resumableProcess.stepTitle }}</strong><small>已选单据、填写内容和步骤位置均会恢复，无需重新选择业务。</small></div><button @click="continueProcess">继续办理</button></div>
        <div class="process-catalog"><article v-for="flow in flowCatalog" :key="flow.key"><h3>{{ flow.title }}</h3><p>{{ flow.summary }}</p><ol><li v-for="(step, i) in flow.steps" :key="step.key">{{ i + 1 }}. {{ step.title }}</li></ol><small>办理位置按当前账号保留；审批与确认入账需要对应权限，未完成步骤不能跳过。</small><button @click="openProcess(flow.key)">{{ resumableProcess?.kind === flow.key ? "继续当前办理" : "开始办理" }}</button></article></div>
        <p class="table-note">当前支付、股权认购使用本地模拟或虚拟资金。向导串联系统单据，不替代银行付款、真实到账核验或协议签署。</p>
      </article>
    </section>

    <section v-else-if="dashboardTab === 'overview'" class="dashboard-section">
      <div class="cards"><article><span>服务状态</span><strong>{{ health }}</strong><small>{{ error || "后端与 MySQL 已联通" }}</small></article><article><span>后端地址</span><strong>localhost:8090</strong><small>Spring Boot + Flyway + MySQL</small></article><article><span>当前企业</span><strong>{{ enterprises[0]?.enterpriseName || "加载中" }}</strong><small>数据按企业隔离</small></article></div>
      <article class="panel"><h2>我的业务办理情况</h2><div class="my-business"><div><span>财务流水</span><strong>{{ mine.cashCount || 0 }}</strong></div><div><span>记账凭证</span><strong>{{ mine.voucherCount || 0 }}</strong></div><div><span>融资需求</span><strong>{{ mine.financingNeedCount || 0 }}</strong></div><div><span>支付订单</span><strong>{{ mine.paymentOrderCount || 0 }}</strong></div></div></article>
      <article class="panel"><h2>企业数据</h2><ul><li v-for="item in enterprises" :key="item.id">{{ item.enterpriseCode }} · {{ item.enterpriseName }} · {{ item.status }}</li></ul></article>
    </section>

    <section v-else class="dashboard-section">
      <DataInventory />
      <article class="panel data-source-panel"><div class="dashboard-panel-title"><div><h2>数据来源与使用边界</h2><p>为保证汇报透明，系统在此明确展示数据产生方式与使用范围。</p></div><span>来源可说明</span></div><div class="data-source-grid"><article v-for="item in dataSources" :key="item.title"><h3>{{ item.title }}</h3><p>{{ item.text }}</p><a v-if="item.url" :href="item.url" target="_blank" rel="noreferrer">{{ item.linkText }}</a></article></div><p class="source-reference">公开参考链接已记录在项目文档 <code>docs/data-source-reference.md</code>；企业账本不会采集或冒充网络上的其他企业交易数据。</p></article>
      <article class="panel cross-trace-panel"><div><h2>跨流程资金追踪</h2><p>支付、融资放款和股权到账的资金变化均可按来源在“财务管理 → 收支与往来”中查询。</p></div><div class="trace-actions"><button @click="openFinanceTrace('PAYMENT')">查看支付支出流水</button><button @click="openFinanceTrace('FINANCING')">查看融资放款流水</button><button @click="openFinanceTrace('EQUITY')">查看股权到账流水</button></div></article>
    </section>
  </section>
</template>
