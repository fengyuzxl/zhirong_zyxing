<script>
let locks=0,previousOverflow='';
function lockPage(){if(locks++===0){previousOverflow=document.documentElement.style.overflow;document.documentElement.style.overflow='hidden'}}
function unlockPage(){if(locks>0 && --locks===0)document.documentElement.style.overflow=previousOverflow}
</script>
<script setup>
import {ref,onMounted,onBeforeUnmount,watch,nextTick} from 'vue'
const props=defineProps({open:Boolean,title:{type:String,default:'业务详情'},subtitle:String})
const emit=defineEmits(['close'])
const modal=ref(null)
let locked=false,trigger=null
async function sync(){await nextTick();if(!modal.value)return;if(props.open && !modal.value.open){trigger=document.activeElement;modal.value.showModal();lockPage();locked=true}else if(!props.open && modal.value.open){modal.value.close();release()}}
function release(){if(locked){unlockPage();locked=false}if(trigger?.isConnected)trigger.focus({preventScroll:true})}
function close(){modal.value?.close();release();emit('close')}
function backdrop(event){if(event.target!==modal.value)return;const box=modal.value.getBoundingClientRect();if(event.clientX<box.left||event.clientX>box.right||event.clientY<box.top||event.clientY>box.bottom)close()}
onMounted(sync);watch(()=>props.open,sync);onBeforeUnmount(()=>{modal.value?.close();release()})
</script>
<template><Teleport to="body"><dialog ref="modal" class="business-detail-dialog" :aria-label="title" @cancel.prevent="close" @click="backdrop"><header><div><small>智融财脑 · 业务详情</small><h2>{{title}}</h2><p v-if="subtitle">{{subtitle}}</p></div><button type="button" class="detail-close" aria-label="关闭详情" autofocus @click="close">×</button></header><div class="business-detail-body"><slot /></div><footer><span>关闭后保留列表位置与筛选条件</span><button type="button" class="primary" @click="close">关闭详情</button></footer></dialog></Teleport></template>
<style scoped>
.business-detail-dialog{position:fixed;inset:0;margin:auto;padding:0;width:min(1000px,calc(100vw - 40px));max-width:none;max-height:88vh;border:0;border-radius:18px;background:#fff;color:#284361;box-shadow:0 24px 80px #152d5255;overflow:hidden;text-align:left}.business-detail-dialog[open]{display:flex;flex-direction:column}.business-detail-dialog::backdrop{background:#16253b99}.business-detail-dialog header{height:auto;min-height:116px;flex:none;display:flex;align-items:flex-start;justify-content:space-between;gap:18px;background:linear-gradient(120deg,#2b4879,#527ed2);color:white;padding:26px 30px}.business-detail-dialog header h2{color:white;margin:8px 0;font-size:24px;overflow-wrap:anywhere}.business-detail-dialog header p{color:#edf3ff;margin:8px 0;line-height:1.6}.business-detail-dialog header small{color:#dfeaff}.detail-close{border:1px solid #ffffff55;background:#ffffff15;color:white;border-radius:8px;font-size:26px;width:38px;min-width:38px;padding:0;line-height:36px;cursor:pointer}.business-detail-body{padding:24px 30px;overflow:auto;overscroll-behavior:contain;min-height:0;line-height:1.8}.business-detail-body :deep(dl){display:grid;grid-template-columns:160px minmax(0,1fr);gap:0;margin:0}.business-detail-body :deep(dt),.business-detail-body :deep(dd){padding:12px 14px;margin:0;border-bottom:1px solid #e6edf6;white-space:pre-wrap;overflow-wrap:anywhere}.business-detail-body :deep(dt){background:#f5f8fd;color:#687d98}.business-detail-body :deep(dd){color:#243f69}.business-detail-body :deep(table){min-width:650px;width:100%;table-layout:auto}.business-detail-body :deep(th),.business-detail-body :deep(td){padding:12px;white-space:normal;min-width:90px;vertical-align:top}.business-detail-body :deep(select){max-width:100%}.business-detail-dialog footer{flex:none;padding:16px 30px;border-top:1px solid #e3eaf5;display:flex;align-items:center;justify-content:space-between;gap:16px;background:#fafcff}.business-detail-dialog footer span{font-size:13px;color:#75849b}@media(max-width:600px){.business-detail-dialog{width:calc(100vw - 16px);max-height:94vh}.business-detail-dialog header,.business-detail-body,.business-detail-dialog footer{padding:18px}.business-detail-body :deep(dl){grid-template-columns:105px minmax(0,1fr)}.business-detail-dialog footer span{max-width:50%}}
</style>
