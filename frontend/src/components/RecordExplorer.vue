<script setup>
import DetailDialog from './DetailDialog.vue'
import { computed, ref, watch } from 'vue'
import { downloadCsv, money, origins } from './workbench'
const props = defineProps({ title: String, rows: { type: Array, default: () => [] }, columns: { type: Array, default: () => [] }, amountKey: String, dateKey: String, provenance: Boolean, note: String })
const emit = defineEmits(['select'])
const query = ref(''), status = ref(''), origin = ref(''), start = ref(''), end = ref(''), min = ref(''), max = ref(''), sort = ref(''), descending = ref(false), page = ref(1), size = ref(10), selected = ref(null), message = ref(''), facet = ref(''), facetValue = ref(''), group = ref('')
const decimal = new Intl.NumberFormat('zh-CN', {minimumFractionDigits:2, maximumFractionDigits:8})
function displayValue(row, key) {
  const value = row[key]
  if (key === 'sourceOrigin') return origins[value] || '未标注'
  if (value == null || value === '') return '—'
  if (key === 'direction') return value === 'IN' ? '收入' : value === 'OUT' ? '支出' : value
  if (key === props.amountKey && Number.isFinite(Number(value))) return decimal.format(value)
  if (key.endsWith('At') && typeof value === 'string') return value.replace(/^(\d{4}-\d{2}-\d{2})T/, '$1 ')
  return value
}
const facets = computed(() => props.columns.filter(c => ['direction','riskLevel','differenceType','businessType','channelName','accountName','institutionName','callbackVerified'].includes(c.key)))
const facetOptions = computed(() => [...new Set(props.rows.map(x=>String(x[facet.value]??'')).filter(Boolean))])
const statuses = computed(() => [...new Set(props.rows.map(x => x.status).filter(Boolean))])
const invalid = computed(() => start.value && end.value && start.value > end.value ? '起始日期不能晚于结束日期' : min.value !== '' && max.value !== '' && +min.value > +max.value ? '最低金额不能大于最高金额' : '')
const filtered = computed(() => {
  if (invalid.value) return []
  const q = query.value.trim().toLowerCase()
  return props.rows.filter(x => (!facetValue.value || String(x[facet.value]??'')===facetValue.value) && (!q || Object.values(x).some(v => String(v ?? '').toLowerCase().includes(q)) || props.columns.some(c => String(displayValue(x,c.key)).toLowerCase().includes(q))) && (!status.value || x.status === status.value) && (!origin.value || x.sourceOrigin === origin.value) && (!start.value || String(x[props.dateKey] || '').slice(0, 10) >= start.value) && (!end.value || (x[props.dateKey] && String(x[props.dateKey]).slice(0, 10) <= end.value)) && (min.value === '' || Number(x[props.amountKey]) >= +min.value) && (max.value === '' || Number(x[props.amountKey]) <= +max.value)).slice().sort((a,b) => {
    if (!sort.value) return 0
    const av = a[sort.value], bv = b[sort.value]
    const d = sort.value === props.amountKey ? Number(av || 0) - Number(bv || 0) : String(av ?? '').localeCompare(String(bv ?? ''), 'zh-CN', { numeric: true })
    return descending.value ? -d : d
  })
})
const pages = computed(() => Math.max(1, Math.ceil(filtered.value.length / size.value)))
const visible = computed(() => filtered.value.slice((page.value - 1) * size.value, page.value * size.value))
const sum = computed(() => filtered.value.reduce((s,x) => s + Number(x[props.amountKey] || 0), 0))
const groups = computed(() => {const buckets=new Map();if(!group.value)return [];for(const row of filtered.value){const key=String(row[group.value]??'未标注');const current=buckets.get(key)||{name:key,count:0,amount:0};current.count++;current.amount+=Number(row[props.amountKey]||0);buckets.set(key,current)}return [...buckets.values()].sort((a,b)=>b.count-a.count)})
watch([query,status,origin,start,end,min,max,sort,descending,size,facetValue], () => { page.value = 1 })
watch(facet,()=>{facetValue.value=''})
watch(() => props.rows, () => { page.value = Math.min(page.value, pages.value); selected.value = null })
watch(() => props.title, reset)
function reset() { query.value='';status.value='';origin.value='';start.value='';end.value='';min.value='';max.value='';sort.value='';descending.value=false;page.value=1;selected.value=null;facet.value='';facetValue.value='';group.value='';message.value='筛选已重置' }
function exportRows() { if (!filtered.value.length) { message.value='没有可导出的匹配记录';return } downloadCsv(`${props.title}_当前筛选.csv`, props.columns, filtered.value);message.value=`已导出 ${filtered.value.length} 条当前筛选记录；仅含页面已加载的数据` }
function detail(row) { selected.value=row;emit('select',row);message.value='已打开详情弹窗' }
</script>
<template>
  <article class="panel interaction-explorer">
    <div class="panel-title"><div><h2>{{ title }} · 筛选与核验</h2><p>{{ note || '按当前已加载记录筛选，导出结果不代表全量数据库。' }}</p></div><button class="secondary" type="button" @click="exportRows">导出筛选结果</button></div>
    <div class="interaction-fields">
      <label>关键字<input v-model="query" placeholder="搜索单号、名称或说明" /></label>
      <label v-if="statuses.length">状态<select v-model="status"><option value="">全部</option><option v-for="s in statuses" :key="s">{{s}}</option></select></label>
      <label v-if="provenance">数据来源<select v-model="origin"><option value="">全部来源</option><option v-for="(label,key) in origins" :key="key" :value="key">{{label}}</option></select></label>
      <label v-if="facets.length">业务条件<select v-model="facet"><option value="">不限制</option><option v-for="c in facets" :key="c.key" :value="c.key">{{c.label}}</option></select></label>
      <label v-if="facet">条件值<select v-model="facetValue"><option value="">全部</option><option v-for="v in facetOptions" :key="v">{{v}}</option></select></label>
      <template v-if="dateKey"><label>起始日期<input v-model="start" type="date" /></label><label>结束日期<input v-model="end" type="date" /></label></template>
      <template v-if="amountKey"><label>最低金额<input v-model="min" type="number" step="0.01" /></label><label>最高金额<input v-model="max" type="number" step="0.01" /></label></template>
      <label>排序字段<select v-model="sort"><option value="">默认顺序</option><option v-for="c in columns" :key="c.key" :value="c.key">{{c.label}}</option></select></label>
      <label v-if="facets.length">分组核对<select v-model="group"><option value="">不分组</option><option v-for="c in facets" :key="c.key" :value="c.key">{{c.label}}</option></select></label>
      <button type="button" class="secondary" @click="descending=!descending">{{descending?'降序 ↓':'升序 ↑'}}</button><button type="button" class="secondary" @click="reset">重置筛选</button>
    </div>
    <p v-if="invalid" role="alert" class="form-error">{{invalid}}</p>
    <p class="interaction-feedback" role="status" aria-live="polite">匹配 {{filtered.length}} / {{rows.length}} 条<template v-if="amountKey"> · 金额合计 {{money(sum)}}</template>。{{message}}</p>
    <div class="interaction-chips" v-if="group"><span v-for="g in groups" :key="g.name">{{g.name}} · {{g.count}} 条<template v-if="amountKey"> · {{money(g.amount)}}</template></span></div>
    <div class="interaction-table"><table><thead><tr><th v-for="c in columns" :key="c.key">{{c.label}}</th><th>核验</th></tr></thead><tbody><tr v-for="(r,i) in visible" :key="r.id || i"><td v-for="c in columns" :key="c.key">{{displayValue(r,c.key)}}</td><td><button type="button" class="text-button" @click="detail(r)">详情</button></td></tr><tr v-if="!visible.length"><td :colspan="columns.length+1">没有符合条件的记录，请调整筛选。</td></tr></tbody></table></div>
    <div class="interaction-pagination"><button class="secondary" :disabled="page<=1" @click="page--">上一页</button><span>第 {{page}} / {{pages}} 页</span><button class="secondary" :disabled="page>=pages" @click="page++">下一页</button><label>每页<select v-model="size"><option :value="10">10 条</option><option :value="25">25 条</option><option :value="50">50 条</option></select></label></div>
    <DetailDialog v-if="selected" :open="true" :title="title+' · 记录核验详情'" @close="selected=null"><dl><template v-for="c in columns" :key="c.key"><dt>{{c.label}}</dt><dd>{{displayValue(selected,c.key)}}</dd></template></dl><p v-if="selected.sourceReference"><b>来源依据：</b>{{selected.sourceReference}}</p><p>来源标识只描述采集方式；流程确认、导入和手工录入均不等于已验证为企业真实经营数据。</p></DetailDialog>
  </article>
</template>
