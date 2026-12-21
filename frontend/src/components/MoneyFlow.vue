<script setup>
import { computed } from 'vue'
const props = defineProps({ rows: Array, overview: Object })
const income = computed(() => Number(props.overview.income || 0))
const expense = computed(() => Number(props.overview.expense || 0))
const money = n => '¥' + n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
const groups = computed(() => {
  const labels = { SALES:'销售回款', EQUITY_IN:'股权到账', FINANCING_IN:'融资放款' }
  const sums = {}
  for (const r of props.rows) {
    if (r.status !== 'CONFIRMED' || r.direction !== 'IN') continue
    const key = labels[r.categoryCode] || '其他收入'
    sums[key] = (sums[key] || 0) + Number(r.amount)
  }
  const rest = income.value - Object.values(sums).reduce((a,b)=>a+b,0)
  if (rest < -0.005) return [{name:'全部收入',value:income.value}]
  if (rest > 0.005) sums['未展开收入'] = rest
  return Object.entries(sums).map(([name,value])=>({name,value})).sort((a,b)=>b.value-a.value)
})
const base = computed(()=>Math.max(income.value,expense.value))
function lines(list, left) {
  const items = list.filter(item=>item.value>0.005)
  const gap = items.length > 4 ? 32 : 37
  let y = 91
  return items.map(({name,value},i)=>{
    const width = value / base.value * 126
    const offset = (i-(items.length-1)/2)*gap
    const paths = Array.from({length:Math.ceil(width/3)},(_,j)=>{
      const mid = y + (j + .5) * width / Math.ceil(width/3)
      const edge = mid+offset
      return left ? 'M158 '+edge+' C315 '+edge+' 335 '+mid+' 500 '+mid
                  : 'M500 '+mid+' C660 '+mid+' 685 '+edge+' 842 '+edge
    })
    const cy = y + width/2 + offset
    y += width
    return {name,value,paths,cy,color:left?['#164ff2','#488afa','#6997bd','#727f9c','#576678'][i]:name==='累计支出'?'#70839f':'#164ff2',x:left?12:860}
  })
}
const branches = computed(()=>{
  const net = income.value-expense.value
  return [...lines([...groups.value,{name:'净流出缺口',value:-net}],true),
    ...lines([{name:'累计支出',value:expense.value},{name:'累计净流入',value:net}],false)]
})
</script>
<template>
  <article id="flow" class="panel">
    <h2>资金流向</h2>
    <p>按已确认流水汇总，线束宽度代表金额占比。{{ groups.some(g=>g.name==='未展开收入')?'未展开收入为当前流水列表之外的金额。':'' }}</p>
    <svg v-if="base>0" viewBox="0 -8 1020 328" role="img" :aria-label="branches.map(b=>b.name+money(b.value)).join('，')">
      <g v-for="b in branches" :key="b.name">
        <path v-for="d in b.paths" :key="d" :d="d" fill="none" :stroke="b.color" stroke-width="1.5"/>
        <text :x="b.x" :y="b.cy-4">{{b.name}}</text>
        <text class="sum" :x="b.x" :y="b.cy+17">{{money(b.value)}}</text>
      </g>
      <path d="M500 91V217" stroke="#123ba7" stroke-width="5"/>
      <text x="500" y="47" text-anchor="middle">累计收入</text>
      <text x="500" y="71" class="sum" text-anchor="middle">{{money(income)}}</text>
    </svg>
    <p v-else>暂无已确认的收支流水</p>
  </article>
</template>
<style scoped>
#flow{scroll-margin-top:84px}
svg{display:block;width:100%;max-height:300px;fill:#465572;font-size:14px}
.sum{font:600 17px Manrope,sans-serif;fill:#102347}
p{color:#52627a;margin:6px 0;font-size:13px}
</style>
