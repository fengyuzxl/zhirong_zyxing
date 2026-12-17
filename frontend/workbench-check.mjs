import assert from 'node:assert/strict'
import { createServer } from 'vite'
import { createSSRApp, h } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { ageDays, csvCell, loanSchedule } from './src/components/workbench.js'

assert.equal(csvCell('=SUM(A1)'), '"\'=SUM(A1)"')
assert.equal(csvCell('a"b,c'), '"a""b,c"')
assert.equal(ageDays('2026-10-01', new Date(2026,9,31)),30)
assert.equal(ageDays('invalid'),null)
assert.deepEqual(loanSchedule(-1,.06,12),[])
assert.deepEqual(loanSchedule(1000,.06,361),[])
for(const method of ['equal','capital']) {
  for(const rate of [0,.06]) {
    const plan=loanSchedule(100000,rate,12,method)
    assert.equal(plan.length,12)
    assert.equal(plan.at(-1).balance,0)
    assert.ok(Math.abs(plan.reduce((s,x)=>s+x.principal,0)-100000)<.1)
    if(method==='capital')assert.ok(plan[0].payment>=plan.at(-1).payment)
  }
}
globalThis.localStorage={getItem:()=>null}
const server=await createServer({configLoader:'runner',server:{middlewareMode:true},appType:'custom'})
try {
  const {default:Workbench}=await server.ssrLoadModule('/src/components/BusinessWorkbench.vue')
  const data={transactions:[{id:1,transactionNo:'DEMO-1',amount:100,sourceOrigin:'DEMO_SEED',direction:'IN'}],receivables:[{id:1,businessNo:'RP-1',businessType:'RECEIVABLE',totalAmount:100,settledAmount:0,dueDate:'2026-10-01',status:'OPEN'}],accounts:[],vouchers:[],anomalies:[],forecastItems:[],products:[],needs:[],apps:[],peerLoans:[],equityEvents:[],orders:[],channels:[],risks:[],reconDetails:[],voucherForm:{entries:[]}}
  const tabs={finance:['overview','basic','data','voucher','report','anomaly'],financing:['overview','needs','products','match','loan','equity','applications'],payment:['overview','orders','channels','reconciliation','risk']}
  let count=0
  for(const [module,items] of Object.entries(tabs))for(const tab of items){const html=await renderToString(createSSRApp({render:()=>h(Workbench,{module,tab,data})}));assert.ok(html.includes('业务操作工作台'),`${module}/${tab}`);assert.ok(!html.includes('undefined'),`${module}/${tab} undefined`);count++}
  console.log(`PASS: ${count} menu renders; repayment schedules, zero interest, invalid inputs, ageing and CSV injection checks`)
} finally {await server.close()}
