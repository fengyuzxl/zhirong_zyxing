<script setup>
import { computed, ref } from 'vue'
const props = defineProps({ items: { type: Array, default: () => [] }, compact: Boolean })
const series = [
  { key: 'income', label: '收入', color: '#007aff' },
  { key: 'expense', label: '支出', color: '#ef8514' },
  { key: 'netCashFlow', label: '净现金流', color: '#0a996a' }
]
const selected = ref('')
const visible = computed(() => series.filter(s => !selected.value || selected.value === s.key))
const values = computed(() => props.items.flatMap(row => visible.value.map(s => Number(row[s.key]) || 0)))
const maximum = computed(() => Math.max(1, ...values.value))
const minimum = computed(() => Math.min(0, ...values.value))
const scale = computed(() => 182 / (maximum.value - minimum.value))
const baseline = computed(() => 22 + maximum.value * scale.value)
const width = computed(() => Math.max(290, props.items.length * 88))
const amount = n => Number(n || 0).toLocaleString('zh-CN', {maximumFractionDigits:2})
const tick = n => Math.abs(n) >= 10000 ? +(n/10000).toFixed(1)+'万' : Math.round(n)
const period = row => row.type === 'FORECAST' ? '预测' : row.partial ? '本月未完结' : row.missing ? '无记录' : '历史'
const active = ref(null)
const detail = computed(() => props.items.find(row => row.month === active.value))
</script>
<template>
  <article class="panel corrected-cashflow" :class="{compact}">
    <h2 v-if="!compact">经营现金流</h2>
    <div class="series-picker" role="group" aria-label="选择现金流指标">
      <button :aria-pressed="!selected" @click="selected=''">全部</button>
      <button v-for="s in series" :key="s.key" :aria-pressed="selected===s.key" @click="selected=s.key">
        <i :style="{background:s.color}"/>{{s.label}}
      </button>
    </div>
    <div v-if="items.length" class="plot">
      <div class="axis">
        <span>{{tick(maximum)}}</span>
        <span v-if="baseline>44 && baseline<182" :style="{top:baseline+'px'}">0</span>
        <span>{{tick(minimum)}}</span>
      </div>
      <div class="months">
        <svg :width="width" height="252" role="group" aria-label="按月查看金额，单位元">
          <line v-for="y in [22,113,204]" :key="y" x1="0" :x2="width" :y1="y" :y2="y" stroke="#e2e2e8" stroke-dasharray="3 3"/>
          <line x1="0" :x2="width" :y1="baseline" :y2="baseline" stroke="#9797a3"/>
          <g v-for="(row,i) in items" :key="row.month" :transform="'translate('+ (i*88+44) +',0)'"
             tabindex="0" role="img" :aria-label="[row.month,period(row), ...visible.map(s=>s.label+amount(row[s.key])+'元')].join(' ')"
             @focus="active=row.month" @pointerenter="active=row.month" @click="active=row.month">
            <rect x="-42" width="84" height="250" rx="9" :fill="active===row.month?'#007aff0c':'transparent'"/>
            <rect v-for="(s,k) in visible" :key="s.key" :x="(k-(visible.length-1)/2)*21-8"
              :y="baseline-Math.max(0,+row[s.key]||0)*scale" width="16" rx="4"
              :height="Math.abs(+row[s.key]||0)*scale" :fill="row[s.key]<0?'#e04444':s.color"
              :opacity="row.type==='FORECAST'?.55:1" :stroke="row.type==='FORECAST'?'#555562':'none'" stroke-dasharray="3 2"/>
            <text text-anchor="middle" y="224">{{row.month}}</text>
            <text text-anchor="middle" y="241">{{period(row)}}</text>
          </g>
        </svg>
      </div>
    </div>
    <p v-else>暂无现金流记录</p>
    <div class="chart-details" aria-live="polite">
      <template v-if="detail"><b>{{detail.month}} · {{period(detail)}}</b>
        <span v-for="s in visible" :key="s.key">{{s.label}} {{amount(detail[s.key])}} 元</span>
      </template>
      <template v-else-if="items.length">选择月份查看金额（元）</template>
    </div>
    <details><summary>统计口径与预测说明</summary>
      <p>收入、支出按正值显示，负净现金流位于零线下方。虚线柱表示预测，历史记录可能包含模拟数据。</p>
      <p v-if="!compact && !items.some(x=>x.type==='FORECAST')">当前没有可展示的预测数据。</p>
    </details>
  </article>
</template>
<style scoped>
.series-picker,.chart-details {display:flex;align-items:center;gap:6px;flex-wrap:wrap;margin:14px 0}
.series-picker button {display:flex;align-items:center;gap:5px;font-size:13px;border:0;padding:8px;color:#4c4c56;background:#f5f5f7}
.series-picker button[aria-pressed=true] {color:#06c;background:#e6f2ff}
.series-picker i {width:9px;height:9px;border-radius:50%}
.plot {display:flex;font-size:11px;color:var(--muted);font-variant-numeric:tabular-nums}
.axis {flex:none;width:54px;position:relative}
.axis span {position:absolute;right:6px;transform:translateY(-50%)}
.axis span:first-child {top:22px}
.axis span:last-child {top:204px}
.months {overflow-x:auto;scrollbar-width:thin}
.months svg {display:block;fill:var(--muted);font-size:12px}
.months g {cursor:pointer;outline:none}
.months g:focus-visible rect:first-child {stroke:#007aff;stroke-width:2}
.chart-details,details {font-size:13px;color:var(--muted);line-height:1.6}
.chart-details {gap:6px 14px}
summary {cursor:pointer;color:var(--blue)}
</style>
