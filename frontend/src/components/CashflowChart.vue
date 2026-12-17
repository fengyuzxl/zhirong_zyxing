<script setup>
import {computed} from 'vue'
const props=defineProps({items:{type:Array,default:()=>[]}})
const maximum=computed(()=>Math.max(1,...props.items.flatMap(r=>[+r.income||0,+r.expense||0,Math.abs(+r.netCashFlow||0)])))
const width=computed(()=>Math.max(720,props.items.length*80+90))
const height=n=>Math.abs(Number(n)||0)/maximum.value*112
const y=n=>Number(n)>=0?145-height(n):145
const amount=n=>new Intl.NumberFormat('zh-CN',{maximumFractionDigits:2}).format(Number(n||0))
const tick=n=>Math.abs(n)>=10000?(n/10000).toFixed(1)+'万':Math.round(n)
</script>
<template><article class="panel corrected-cashflow"><h2>经营现金流：历史记录与预测</h2><p>收入、支出为正向金额；净现金流可为负。零值不画假高度，预测以浅色虚线区分；历史记录可能包含模拟数据。</p><div class="flow-legend"><span><i class="legend income"></i>收入</span><span><i class="legend expense"></i>支出</span><span><i class="legend net"></i>净现金流</span></div><div class="cashflow-svg-scroll"><svg :viewBox="`0 0 ${width} 280`" :width="width" :style="{width:width+'px'}" height="280" role="img" aria-label="收入、支出与正负净现金流柱状图"><g v-for="v in [-1,0,1]" :key="v"><line x1="60" :x2="width-12" :y1="145-v*112" :y2="145-v*112" :stroke="v===0?'#64748b':'#e2e8f0'" :stroke-dasharray="v===0?'':'3 4'"/><text x="52" :y="149-v*112" text-anchor="end" font-size="10" fill="#64748b">{{tick(v*maximum)}}</text></g><g v-for="(r,i) in items" :key="r.month" :transform="`translate(${78+i*80},0)`"><rect v-for="(key,k) in ['income','expense','netCashFlow']" :key="key" :x="k*22" :y="y(r[key])" width="17" :height="height(r[key])" :fill="['#4889d8','#e6a456',Number(r.netCashFlow)>=0?'#32a584':'#d45e72'][k]" :opacity="r.type==='FORECAST'?.55:1" :stroke="r.type==='FORECAST'?'#607b9c':'none'" :stroke-dasharray="r.type==='FORECAST'?'3 2':undefined"><title>{{r.month}} · {{({income:'收入',expense:'支出',netCashFlow:'净现金流'})[key]}} {{amount(r[key])}} 元</title></rect><text x="24" y="273" text-anchor="middle" font-size="10" fill="#455e7d">{{r.month}} {{r.type==='FORECAST'?'预测':r.partial?'本月未完结':r.missing?'无记录':'历史'}}</text></g></svg></div><p v-if="!items.some(x=>x.type==='FORECAST')" class="interaction-feedback">历史样本不足，暂不画预测柱；不会用人工增长率补齐。</p></article></template>
