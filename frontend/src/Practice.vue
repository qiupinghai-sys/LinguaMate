<script setup lang="ts">
import {computed,onMounted,onUnmounted,ref,nextTick} from 'vue'
import {onBeforeRouteLeave,useRoute,useRouter} from 'vue-router'
import Review from './Review.vue'
import Scene from './Scene.vue'
import {api} from './api'
import {openPractice} from './practice'

type Feedback={correct:boolean,natural?:boolean,targetUsed?:boolean,reference:string,correction?:string,explanation:string,mode?:string}
type Attempt={requestId?:string,question:{id:string,kind:'SINGLE'|'BLANK'|'SENTENCE',prompt:string,options:{id:string,text:string}[]},
  status:'UNANSWERED'|'PENDING'|'FAILED'|'GRADED',answer?:string,feedback?:Feedback}
type Practice={session:{id:string,courseId:string,versionId:string,title:string,status:string,gradedCount:number,questionCount:number},
  attempts:Attempt[],courseStatus:string,aiAvailable:boolean}
const route=useRoute(),router=useRouter()
const results=route.path.startsWith('/results/')
const endpoint='/practice-sessions/'+encodeURIComponent(String(route.params.sessionId))
const record=ref<Practice>()
const index=ref(0),draft=ref(''),busy=ref(false),error=ref(''),composing=ref(false)
const current=computed(()=>record.value?.attempts[index.value])
const limit=computed(()=>current.value?.question.kind==='BLANK'?100:300)
const length=computed(()=>Array.from(draft.value).length)
const replaces=ref<string>()
const editing=computed(()=>current.value?.status==='UNANSWERED'||!!replaces.value)
const dirty=()=>editing.value && !!draft.value.trim() && (!replaces.value || draft.value!==current.value?.answer)
const advice=ref<Feedback>(),adviceError=ref(''),asking=ref(false)
async function askAI(){
  const a=current.value
  if(!a||asking.value)return
  asking.value=true
  adviceError.value=''
  try{
    const {data}=await api.post<Feedback>(endpoint+'/questions/'+a.question.id+'/advice',null,
      {params:{requestId:a.requestId},timeout:55000})
    if(current.value?.requestId===a.requestId)advice.value=data
  }catch(e:any){
    if(current.value?.requestId===a.requestId)
      adviceError.value=e.response?.status===429?'今日 AI 建议额度已用完。':'暂时无法获取 AI 建议，本地结果已保存。'
  }finally{asking.value=false}
}
function redo(){
  replaces.value=current.value?.requestId
  draft.value=current.value?.answer??''
  key=sent=error.value=''
}
const back=computed(()=>({path:'/courses/'+record.value?.session.courseId,query:route.query}))
const firstError=computed(()=>Math.max(0,record.value?.attempts.findIndex(a=>a.feedback?.correct===false||a.feedback?.natural===false)??0))
const display=(a:Attempt)=>a.question.options.find(o=>o.id===a.answer)?.text||a.answer
let timer:number|undefined,closed=false,key='',sent='',restartKey=''
function beforeUnload(e:BeforeUnloadEvent){if(dirty()){e.preventDefault();e.returnValue=true}}
onBeforeRouteLeave(()=>!dirty()||window.confirm('未提交的内容会丢失，确定暂时离开吗？'))
onMounted(()=>{window.addEventListener('beforeunload',beforeUnload);window.scrollTo(0,0);void load(true)})
onUnmounted(()=>{closed=true;window.clearTimeout(timer);window.removeEventListener('beforeunload',beforeUnload)})

async function load(initial=false){
  window.clearTimeout(timer)
  error.value=''
  try{
    const {data}=await api.get<Practice>(endpoint)
    if(closed)return
    const s=data.session
    const path='/courses/'+s.courseId+'/practice/'+s.id
    if((results && s.status!=='COMPLETED')||(!results && route.path!==path)){
      await router.replace({path,query:route.query})
      return
    }
    if(initial){
      const i=data.attempts.findIndex(a=>a.status!=='GRADED')
      const target=data.attempts.findIndex(a=>a.question.id===route.query.questionId)
      index.value=target>=0?target:i<0?data.attempts.length-1:i
    }
    record.value=data
    if(replaces.value!==current.value?.requestId || current.value?.status==='PENDING')replaces.value=undefined
    if(initial&&results&&route.query.questionId){
      await nextTick()
      document.getElementById('question-'+route.query.questionId)?.scrollIntoView({block:'center'})
    }
    if(current.value?.status==='PENDING')timer=window.setTimeout(()=>void load(),1800)
  }catch {error.value='读取练习失败，请重试。'}
}

async function submit(){
  const a=current.value
  if(!a||busy.value||composing.value)return
  advice.value=undefined
  adviceError.value=''
  busy.value=true
  error.value=''
  try{
    if(!editing.value && a.status==='FAILED')await api.post(endpoint+'/questions/'+a.question.id+'/retry')
    else if(editing.value){
      if(!dirty() || length.value>limit.value)return
      if(!key||sent!==draft.value){key=crypto.randomUUID();sent=draft.value}
      await api.post(endpoint+'/answers',{questionId:a.question.id,answer:draft.value,replaces:replaces.value},{headers:{'Idempotency-Key':key}})
    }
    await load()
  }catch(e:any){
    await load()
    if(editing.value||current.value?.status==='FAILED')
      error.value=e.response?.status===429?'今天的 AI 批改额度已用完。':'提交未确认，原答已保留，请重试。'
  }finally{busy.value=false}
}
function next(){
  advice.value=undefined
  adviceError.value=''
  if(!record.value)return
  if(index.value===record.value.attempts.length-1){
    const missing=record.value.attempts.findIndex(a=>a.status!=='GRADED')
    if(missing>=0){
      index.value=missing
      draft.value=key=sent=''
      if(current.value?.status==='PENDING')void load()
      return
    }
    void router.replace({path:'/results/'+record.value.session.id,query:route.query})
  }else{
    index.value++
    draft.value=key=sent=''
    window.scrollTo(0,0)
    if(current.value?.status==='PENDING')void load()
  }
}
async function finish(again:boolean){
  if(!record.value||busy.value)return
  busy.value=true
  error.value=''
  const s=record.value.session
  try{
    if(again){
      restartKey ||= crypto.randomUUID()
      const query={...route.query}
      delete query.questionId
      await openPractice(router,s.courseId,s.versionId,restartKey,query)
    }else{
      await api.post('/courses/'+s.courseId+'/complete',{sessionId:s.id})
      record.value.courseStatus='COMPLETED'
    }
  }catch {error.value='操作未成功，请重试。若课程已更新，请返回课程详情。'}
  finally {busy.value=false}
}
</script>
<template>
  <div class="practice">
    <div v-if="error" role="alert" class="error">{{error}} <button @click="load(!record)">刷新进度</button></div>
    <p v-else-if="!record" role="status">正在读取练习…</p>
    <template v-if="record && current">
      <div class="top"><b lang="ja">{{record.session.title}}</b>
        <RouterLink :to="back">{{results?'回顾语法':'暂时离开'}} →</RouterLink>
      </div>
      <template v-if="!results">
        <div class="track"><span v-for="(a,i) in record.attempts" :key="a.question.id"
          :class="{done:a.status==='GRADED',now:i===index}"></span></div>
        <article>
          <small>第 {{index+1}} / {{record.session.questionCount}} 题　·　{{ {SINGLE:'单选',BLANK:'填空',SENTENCE:'造句'}[current.question.kind] }}</small>
          <h3>{{current.question.prompt}}</h3>
          <form v-if="editing" @submit.prevent="submit">
            <fieldset :disabled="busy">
              <template v-if="current.question.kind==='SINGLE'">
                <label v-for="o in current.question.options" :key="o.id" :class="{picked:draft===o.id}">
                  <input type="radio" name="choice" :value="o.id" v-model="draft"/> {{o.id}}　{{o.text}}
                </label>
              </template>
              <template v-else>
                <textarea v-model="draft" lang="ja" aria-label="日语答案" :rows="limit===100?2:4"
                  @compositionstart="composing=true" @compositionend="composing=false" placeholder="在这里输入日语答案"></textarea>
                <div class="counter" :class="{error:length>limit}">{{length}} / {{limit}}</div>
                <p v-if="current.question.kind==='SENTENCE'" class="notice">本地规则批改，提交时不会发送给 AI。</p>
              </template>
              <button type="submit" :disabled="busy||!dirty()||composing||length>limit">{{busy?'提交中…':'提交答案'}}</button>
              <button v-if="replaces" type="button" class="again" @click="replaces=undefined;error=''">取消重做</button>
            </fieldset>
          </form>
          <template v-else>
            <p class="answer">你的答案　{{display(current)}}</p>
            <p v-if="current.status==='PENDING'" role="status">正在批改，离开后也可以回来查看。</p>
            <div v-else-if="current.status==='FAILED'" role="alert">
              <p>上次批改未完成，可用本地规则重新批改。</p>
              <button :disabled="busy" @click="redo">重做本题</button>
              <button class="again" :disabled="busy" @click="submit">本地批改</button>
            </div>
            <template v-else-if="current.feedback">
              <Review :feedback="current.feedback"/>
              <div v-if="current.question.kind==='SENTENCE' && record.aiAvailable" class="assist">
                <Review v-if="advice" :feedback="advice"/>
                <template v-else>
                  <p class="notice">获取建议会将本题和答案发送给 AI，请勿包含个人信息。建议不影响成绩。</p>
                  <button class="again" :disabled="busy||asking" @click="askAI">{{asking?'正在获取建议…':'获取 AI 建议'}}</button>
                  <p v-if="adviceError" role="alert">{{adviceError}}</p>
                </template>
              </div>
              <button v-if="current.feedback.correct===false||current.feedback.natural===false" class="again" :disabled="busy" @click="redo">重做本题</button>
              <button @click="next" :disabled="busy">{{index===record.attempts.length-1?'查看本轮结果':'下一题'}} →</button>
            </template>
          </template>
        </article>
      </template>
      <template v-else>
        <article class="summary">
          <small>练习记录　#{{record.session.id}}</small>
          <h2>完成 {{record.session.gradedCount}} / {{record.session.questionCount}} 题</h2>
          <p>{{record.courseStatus==='COMPLETED'?'已完成本课，仍可再次练习。':'本轮已批改完毕，你可以将课程标记为完成。'}}</p>
          <div class="actions">
            <button :disabled="busy||record.courseStatus==='COMPLETED'" @click="finish(false)">
              {{record.courseStatus==='COMPLETED'?'已完成':'标记课程完成'}}</button>
            <button class="again" :disabled="busy" @click="finish(true)">再练一次</button>
            <RouterLink to="/courses">选择下一课 →</RouterLink>
          </div>
        </article>
        <Scene :version="record.session.versionId" :title="record.session.title"/>
        <details v-for="(a,i) in record.attempts" :key="a.question.id" :id="'question-'+a.question.id"
          :open="route.query.questionId?route.query.questionId===a.question.id:i===firstError">
          <summary>{{i+1}}　{{a.question.prompt}}</summary>
          <p class="answer">你的答案　{{display(a)}}</p>
          <Review v-if="a.feedback" :feedback="a.feedback"/>
        </details>
      </template>
    </template>
  </div>
</template>
<style scoped>
.practice{max-width:780px;margin:auto;overflow-wrap:anywhere}
.top,.actions,.track{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
.top{justify-content:space-between}
.top b{font-size:21px}
.track{margin:24px 0 16px;gap:6px}
.track span{flex:1;height:6px;background:#dce9e4;border-radius:6px}
.track .now{background:#da8b53}
.track .done{background:#157660}
article,details{background:white;padding:clamp(18px,4vw,36px);border:1px solid #dce8e3;border-radius:20px;margin:14px 0}
small,.notice,.counter{color:#536f68;font-size:14px}
h3{margin:12px 0 24px}
label,textarea{display:block;border:1px solid #c7dbd4;border-radius:12px;padding:14px;width:100%;margin-top:10px;font-size:18px}
label,summary{cursor:pointer;font-weight:550}
input{accent-color:#116454}
.picked{background:#e5f5ee;border-color:#116454}
button{margin-top:18px}
button+button{margin-left:12px}
button:disabled{opacity:.55;cursor:default}
.assist{margin-top:16px}
.counter{text-align:right}
.error{color:#a12e32}
.answer{margin:18px 0;white-space:pre-wrap}
.summary{background:#e4f3ec}
.actions{margin-top:22px}
.actions button{margin:0}
.again{background:white;color:#116454;border:1px solid #116454}
a{color:#116454;font-weight:650}
@media(max-width:540px){fieldset button{width:100%;margin-left:0}.top b{font-size:17px}}
</style>
