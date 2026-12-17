<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { session } from '../session'
import { processDefinitions } from '../processFlow'
const route=useRoute(),router=useRouter()
const active=computed(()=>{if(!['/finance','/financing','/payment'].includes(route.path))return null;try{const base=`zhirong-process:${session.user?.enterpriseId||session.user?.enterpriseName}:${session.user?.userId||session.user?.id||session.user?.username}`;const s=JSON.parse(sessionStorage.getItem(base+':active')||'null');return s&&processDefinitions[s.kind]?s:null}catch{return null}})
</script>
<template><div v-if="active" class="process-return-bar" role="status"><div><b>正在办理：{{processDefinitions[active.kind].title}}</b><p>可在本模块核对资料或处理异常，办理位置已保留。完成后返回向导，系统将重新核对状态。</p></div><button class="secondary" @click="router.push({path:'/business-process/'+active.kind,query:{step:active.step}})">返回业务办理</button></div></template>
