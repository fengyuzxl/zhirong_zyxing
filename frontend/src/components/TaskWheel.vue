<script setup>
import { computed, ref } from 'vue'
const props = defineProps({ items:Array })
const tones=[['#1211bd','#214afa','#506cff'],['#2361f9','#5999ff','#86b8ff'],['#45b8fc','#82dafd','#b0ebff']]
const active=ref(null)
const total=computed(()=>props.items.every(i=>i.count != null) ? props.items.reduce((s,i)=>s+i.count,0) : null)
function point(r,a) {
  return [r*Math.sin(a*Math.PI/180),-r*Math.cos(a*Math.PI/180)].join(' ')
}
const blades=computed(()=>{
  if(!total.value) return []
  const result=[]
  let angle=-14
  for(const item of props.items){
    if(!item.count) continue
    const span=360*item.count/total.value
    const n=Math.min(70,Math.max(Math.ceil(span/18),item.count))
    const step=span/n
    for(let i=0;i<n;i++){
      const gap=Math.min(i ? .5 : 2.3,step*.28)
      const a=point(83,gap),b=point(145,gap+27)
      const c=point(145,step+27-Math.min(.65,step*.15)),d=point(83,step-Math.min(.65,step*.15))
      result.push({id:item.index,angle,path:'M'+a+' L'+b+' A145 145 0 0 1 '+c+' L'+d+' A83 83 0 0 0 '+a+'Z',facet:'M'+a+' L'+c+' L'+d+'Z'})
      angle+=step
    }
  }
  return result
})
</script>
<template>
  <div class="task-wheel">
    <svg viewBox="-160 -160 320 320" aria-hidden="true">
      <defs>
        <linearGradient v-for="(colors,i) in tones" :key="i" :id="'blade'+i" x1="0" x2=".7" y1="1" y2="0">
          <stop :stop-color="colors[0]"/><stop offset=".6" :stop-color="colors[1]"/><stop offset="1" :stop-color="colors[2]"/>
        </linearGradient>
      </defs>
      <circle v-if="!total" r="112" stroke="#dfebff" stroke-width="48" fill="none"/>
      <g v-for="(v,i) in blades" :key="i" :transform="'rotate('+v.angle+')'" :opacity="active && active.index!==v.id ? .22 : 1">
        <path :d="v.path" :fill="'url(#blade'+v.id+')'"/><path :d="v.facet" :fill="tones[v.id][0]" opacity=".28"/>
      </g>
    </svg>
    <div><strong>{{active?.count ?? total ?? '—'}}</strong>{{active?.label || (total===0?'暂无待办':'项待处理')}}</div>
  </div>
  <div class="follow-up-list">
    <RouterLink v-for="item in items" :key="item.field" :to="{path:item.path,query:{tab:item.tab,followUp:item.field}}"
      @mouseenter="active=item" @mouseleave="active=null" @focus="active=item" @blur="active=null">
      <i :style="{background:tones[item.index][1]}"/>{{ item.label }}
      <span>{{total ? (100*item.count/total).toFixed(1)+'%' : ''}}</span><b>{{item.count ?? '—'}}</b>
      <svg width="14" height="14" viewBox="0 0 14 14" fill="none" stroke="currentColor"><path d="M5 2l5 5-5 5"/></svg>
    </RouterLink>
  </div>
</template>
