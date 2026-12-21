<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import DetailDialog from '../components/DetailDialog.vue'
import { api } from '../session'

const data = ref({ knowledgeBases: [], documents: [], prompts: [], recentCalls: [], pendingReviews: [], model: {} })
const active = ref('assistant')
const selectedDoc=ref(null)
const navigation=[{label:'凭证怎么填写？',path:'/finance?tab=voucher',question:'请解释凭证借贷、填制、提交和管理员复核步骤。'},{label:'应收账龄与催收',path:'/finance?tab=data',question:'如何查看应收账龄并安排回款跟进？'},{label:'融资申请审批在哪里？',path:'/financing?tab=applications',question:'融资申请提交后如何查看进度，管理员如何审核批准？'},{label:'支付对账差异怎么处理？',path:'/payment?tab=reconciliation',question:'请解释对账差异的原因、核验步骤和处理入口。'}]
function useDocument(doc){focusQuestion();selectedDoc.value=null;active.value='assistant';question.value='请依据《'+doc.documentName+'》说明适用业务、需要准备的资料、操作步骤及风险边界；若未检索到正文请明确说明。'}

const composer = ref(null)
async function focusQuestion() {
  await nextTick()
  composer.value?.focus({preventScroll:true})
  composer.value?.scrollIntoView({block:'center'})
}
const scene = ref('FINANCE_QA')
const question = ref('请结合当前企业数据，概括收入、支出、现金流与需要关注的风险。')
const resultPanel = ref(null)
const answer = ref(null)
const loading = ref(false)
const error = ref('')
const showDocument = ref(false)
const documentForm = ref({ documentName: '', heading: '', content: '' })
const providerConfig = ref({ apiKey: '', apiBase: 'https://api.deepseek.com', model: 'deepseek-chat', timeoutSeconds: 45, temperature: 0.2, enabled: false, credentialState: '未配置', configurationHint: '' })
const savingProvider = ref(false)
const isAdmin = computed(() => data.value.isAdmin)
const sceneOptions = [
  { code: 'FINANCE_QA', label: '财务问答', note: '收入、成本、现金流和异常问题' },
  { code: 'REPORT_INTERPRET', label: '报表解读', note: '指标变化、原因假设与风险建议' },
  { code: 'FINANCING_EXPLAIN', label: '融资助手', note: '匹配结果、材料清单与淘汰原因' },
  { code: 'PAYMENT_EXPLAIN', label: '支付风控', note: '订单、风险、路由与对账差异' }
]
const sceneLabel = computed(() => sceneOptions.find(item => item.code === scene.value)?.label || '财务问答')
async function refresh () {
  error.value = ''
  try { data.value = await api('/api/ai/overview'); if (data.value.isAdmin) { const config = await api('/api/ai/provider-config'); providerConfig.value = { ...providerConfig.value, ...config, apiKey: '' } } } catch (e) { error.value = e.message }
}
async function saveProvider () {
  if (!providerConfig.value.apiKey.trim() && !providerConfig.value.enabled) { error.value = '请输入 DeepSeek API 密钥后再保存'; return }
  savingProvider.value = true; error.value = ''
  try { const result = await api('/api/ai/provider-config', { method: 'PUT', body: JSON.stringify(providerConfig.value) }); providerConfig.value = { ...providerConfig.value, ...result, apiKey: '' }; data.value.model = result } catch (e) { error.value = e.message } finally { savingProvider.value = false }
}
async function ask () {
  if (loading.value || !question.value.trim()) return
  loading.value = true; error.value = ''; answer.value = null
  try { answer.value = await api('/api/ai/ask', { method: 'POST', body: JSON.stringify({ sceneCode: scene.value, question: question.value }) })
    await nextTick()
    if (active.value === 'assistant') resultPanel.value?.focus()
    await refresh() } catch (e) { error.value = e.message } finally { loading.value = false }
}
async function saveDocument () {
  try {
    await api('/api/ai/documents', { method: 'POST', body: JSON.stringify(documentForm.value) })
    documentForm.value = { documentName: '', heading: '', content: '' }; showDocument.value = false; await refresh()
  } catch (e) { error.value = e.message }
}
async function review (id, status) {
  try { await api(`/api/ai/reviews/${id}`, { method: 'POST', body: JSON.stringify({ status, reviewComment: status === 'ACCEPTED' ? '管理员确认可作为辅助参考' : '管理员驳回，需人工重新判断' }) }); await refresh() } catch (e) { error.value = e.message }
}
onMounted(refresh)
</script>

<template>
  <section class="module-page ai-page module-canvas">
    <header class="module-line ai-heading">
      <h1>AI 中心</h1>
      <button @click="active='governance'">{{data.model?.model || 'deepseek-chat'}} · {{ data.model?.enabled ? '已连接' : '模型待配置' }} ↗</button>
    </header>
    <p v-if="error" role="alert" class="form-error">{{ error }}</p>
    <div class="ai-tabs" role="group" aria-label="AI 能力中心视图"><button v-reveal-active :aria-pressed="active === item.key" v-for="item in [{key:'assistant',name:'业务辅助'},{key:'knowledge',name:'知识库与文档'},{key:'governance',name:'模型与安全'}]" :key="item.key" :class="{active:active===item.key}" @click="active=item.key">{{ item.name }}</button></div>


    <div v-if="active !== 'assistant'" class="ai-command-strip"><article><span>模型状态</span><strong>{{ data.model?.enabled ? '已连接' : '待配置' }}</strong><small>{{ data.model?.model || '默认演示模型' }}</small></article><article><span>知识资产</span><strong>{{ data.documents?.length || 0 }} 份</strong><small>{{ data.knowledgeBases?.reduce((sum,item)=>sum+Number(item.chunkCount||0),0) || 0 }} 个检索片段</small></article><article><span>人工复核</span><strong>{{ data.pendingReviews?.length || 0 }} 项</strong><small>高风险结论需管理员确认</small></article></div>
    <template v-if="active === 'assistant'">
      <div class="assistant-grid"><section class="scene-menu"><h2>业务场景</h2><div class="scene-pills" role="group" aria-label="业务场景"><button v-for="item in sceneOptions" :key="item.code" :aria-pressed="scene===item.code" :class="{active:scene===item.code}" @click="scene=item.code"><b>{{ item.label }}</b><small>{{ item.note }}</small></button></div></section><div class="prompt-work">
        <article class="ai-card question-card"><div class="card-title"><div><h2>{{sceneLabel}}</h2><p>模型仅获得本企业的汇总数据和检索到的知识库片段。</p></div></div>

          <textarea ref="composer" @keydown.ctrl.enter.prevent="ask" @keydown.meta.enter.prevent="ask" aria-label="业务问题" v-model="question" rows="6" placeholder="例如：本月现金流为什么下降？有哪些应收款需要重点跟进？" />
          <div class="assistant-actions"><span>Ctrl + Enter 发送 · 仅提供分析建议</span><button class="primary" :disabled="loading || !question.trim()" @click="ask">{{ loading ? '正在分析…' : '生成分析与引用' }}</button></div>
        </article>
        <article class="ai-card guide-card"><h2>快捷提问</h2><button @click="focusQuestion();question='请解读当前的收入、支出、现金流和应收应付情况。';scene='REPORT_INTERPRET'">解读经营与现金流</button><button @click="focusQuestion();question='当前融资产品匹配应重点准备哪些材料？';scene='FINANCING_EXPLAIN'">解释融资材料与匹配</button><button @click="focusQuestion();question='异常流水和凭证需要怎样复核？';scene='FINANCE_QA'">检查异常与复核规则</button></article></div>
      </div>
      <article v-if="answer" ref="resultPanel" tabindex="-1" aria-label="分析结果" class="ai-card answer-card"><div class="card-title"><div><h2>分析结果</h2><p>{{ answer.provider === 'DEEPSEEK' ? `由 ${answer.model} 生成` : '模型不可用时的规则化降级结果' }} · {{ answer.latencyMs }} ms</p></div><span :class="['status', answer.provider === 'DEEPSEEK' ? 'success' : 'warning']">{{ answer.provider === 'DEEPSEEK' ? '已生成' : '降级回答' }}</span></div><pre>{{ answer.answer }}</pre><div class="citation-box"><h3>证据与引用</h3><div v-for="item in answer.citations" :key="item.chunkId" class="citation"><b>《{{ item.documentName }}》</b><span>{{ item.heading }} · 第 {{ item.pageNo }} 页 · 相关度 {{ Math.round(item.score * 100) }}%</span><p>{{ item.excerpt }}</p></div></div><p v-if="answer.reviewRequired" class="review-note">{{ answer.notice }}</p></article>
      <article class="ai-card ai-links"><h2>业务问答</h2><p>选择问题可填入提问框，也可以直接打开对应的业务页面。</p><div v-for="item in navigation" :key="item.path"><button class="outline" @click="focusQuestion();question=item.question">{{item.label}}</button> <router-link :to="item.path">进入业务 →</router-link></div></article>
      <article class="ai-card safety-banner"><b>安全边界</b><span>系统会拒绝提示词注入和密钥索取；支付、融资审批、授信与放款类建议仅供参考，必须由管理员完成业务复核。</span></article>
    </template>

    <template v-else-if="active === 'knowledge'">
      <div class="toolbar"><div><h2>企业知识库</h2><p>文档经抽取、切分、索引后参与回答；数据按企业隔离。</p></div><button v-if="isAdmin" class="primary" :aria-expanded="showDocument" @click="showDocument=!showDocument">{{ showDocument ? '收起录入' : '录入文本并建立索引' }}</button></div>
      <article v-if="showDocument && isAdmin" class="ai-card document-form"><h2>文档解析（演示版）</h2><p>粘贴制度、产品说明或课程资料文本，系统会创建文档记录、切分片段并供检索引用。</p><div class="form-grid"><label class="field-caption"><span>文档名称</span><input aria-label="文档名称" v-model="documentForm.documentName" placeholder="文档名称，例如：付款审批制度.txt"></label><label class="field-caption"><span>章节标题</span><input aria-label="章节标题" v-model="documentForm.heading" placeholder="章节标题，例如：审批与授权"></label></div><textarea aria-label="文档正文" v-model="documentForm.content" rows="6" placeholder="粘贴要纳入知识库的正文内容"></textarea><button class="primary" @click="saveDocument">解析、切分并建立索引</button></article>
      <div class="metric-row"><article v-for="base in data.knowledgeBases" :key="base.id" class="metric-card"><span>{{ base.baseName }}</span><b>{{ base.documentCount }} 份文档</b><small>{{ base.chunkCount }} 个可检索片段 · {{ base.embeddingModel }}</small></article></div>
      <article class="ai-card"><h2>已索引文档</h2><table><thead><tr><th>文档</th><th>类型</th><th>状态</th><th>页数 / 片段</th><th>上传人</th><th>上传时间</th><th>业务使用</th></tr></thead><tbody><tr v-for="doc in data.documents" :key="doc.id"><td>{{ doc.documentName }}</td><td>{{ doc.documentType }}</td><td><span class="status success">{{ doc.status === 'READY' ? '可检索' : doc.status }}</span></td><td>{{ doc.pageCount }} 页 / {{ doc.chunkCount }} 段</td><td>{{ doc.uploadedBy }}</td><td>{{ String(doc.uploadedAt).replace('T',' ') }}</td><td><button class="text-button" @click="selectedDoc=doc">用途与使用</button><button class="text-button" @click="useDocument(doc)">依据文档提问</button></td></tr></tbody></table></article>
    </template>

    <template v-else>
      <div class="governance-grid"><article class="ai-card"><h2>模型路由与提示词</h2><div class="setting-row"><span>当前模型</span><b>{{ data.model?.model || 'deepseek-chat' }}</b></div><div class="setting-row"><span>温度 / 超时</span><b>{{ data.model?.temperature ?? 0.2 }} / {{ data.model?.timeoutSeconds ?? 45 }} 秒</b></div><div class="setting-row"><span>密钥状态</span><b>{{ data.model?.credentialState || '未配置' }}（仅服务端使用）</b></div><p>提示词按场景管理、版本化发布；真实模型调用会记录调用结果、时延和引用数量。</p><div v-if="isAdmin" class="provider-config"><h3>DeepSeek 模型配置</h3><p>密钥仅传入后端内存，不会回显、写入浏览器或业务数据库；重启后请重新配置，或在后端 .env 中设置 DEEPSEEK_API_KEY。</p><label class="field-caption"><span>DeepSeek API 密钥</span><input aria-label="DeepSeek API 密钥" v-model="providerConfig.apiKey" type="password" autocomplete="new-password" placeholder="输入 DeepSeek API 密钥"/></label><div class="form-grid"><label>接口地址<input v-model="providerConfig.apiBase" placeholder="https://api.deepseek.com"/></label><label>模型名称<input v-model="providerConfig.model" placeholder="deepseek-chat"/></label><label>温度（0–1）<input v-model.number="providerConfig.temperature" type="number" min="0" max="1" step="0.1"/></label><label>超时（秒）<input v-model.number="providerConfig.timeoutSeconds" type="number" min="10" max="120"/></label></div><button class="primary" :disabled="savingProvider" @click="saveProvider">{{ savingProvider ? '正在保存…' : '保存并启用 DeepSeek' }}</button></div><ul class="prompt-list"><li v-for="prompt in data.prompts" :key="prompt.id"><b>{{ prompt.templateName }}</b><span>{{ prompt.sceneCode }} · v{{ prompt.latestVersion }} · {{ prompt.versionStatus }}</span></li></ul></article>
        <article class="ai-card"><h2>调用审计</h2><table><thead><tr><th>场景</th><th>提供方</th><th>状态</th><th>引用</th><th>时延</th></tr></thead><tbody><tr v-for="log in data.recentCalls" :key="log.id"><td>{{ log.sceneCode }}</td><td>{{ log.providerCode }}</td><td>{{ log.resultStatus }}</td><td>{{ log.citationCount }}</td><td>{{ log.latencyMs ?? '-' }} ms</td></tr><tr v-if="!data.recentCalls?.length"><td colspan="5" class="empty">尚无调用记录</td></tr></tbody></table></article></div>
      <article v-if="isAdmin" class="ai-card review-card"><h2>高风险输出人工复核</h2><p>支付、融资审批、授信、放款等内容必须经管理员确认；助手本身不能改变规则评分或审批状态。</p><div v-for="item in data.pendingReviews" :key="item.id" class="review-item"><div><b>{{ item.reviewType }} · {{ item.riskLevel === 'HIGH' ? '高风险' : item.riskLevel }}</b><p>{{ item.originalOutput }}</p></div><div><button class="outline" @click="review(item.id,'REJECTED')">驳回</button><button class="primary" @click="review(item.id,'ACCEPTED')">确认可参考</button></div></div><p v-if="!data.pendingReviews?.length" class="empty">暂无待人工复核的高风险输出。</p></article>
      <article class="ai-card safety-banner"><b>安全与审核规则</b><span>提示词注入检测、企业数据隔离、敏感信息不出浏览器、引用可追溯、模型失败自动降级；管理员可查看审计并处理高风险结果。</span></article>
    </template>
<article class="ai-card ai-foundation-note"><b>AI 如何服务业务模块</b><span v-for="scope in data.capabilityScopes || []" :key="scope">{{ scope }}</span><small>业务页面展示的洞察由统一只读分析服务提供；涉及付款、审批和放款仍必须由具备权限的人员确认。</small></article>
<DetailDialog :open="!!selectedDoc" :title="selectedDoc?.documentName || '文档用途'" @close="selectedDoc=null"><p>这份文档用于检索业务规则和解释操作依据，并非财务流水或银行凭证。点击“依据文档提问”，要求助手给出适用业务、材料和操作步骤，回答须以实际引用为准。</p><p>索引状态：{{selectedDoc?.status}}；片段数：{{selectedDoc?.chunkCount}}。没有可用正文的文档不应作为决策依据。</p><button class="primary" @click="useDocument(selectedDoc)">依据文档提问</button><h3>常用业务入口</h3><p v-for="item in navigation" :key="item.path"><router-link :to="item.path">{{item.label}} →</router-link></p></DetailDialog>  </section>
</template>
