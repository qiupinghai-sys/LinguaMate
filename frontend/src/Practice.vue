<script setup lang="ts">
import {computed,onMounted,onUnmounted,ref,nextTick} from 'vue'
import {onBeforeRouteLeave,useRoute,useRouter} from 'vue-router'
import ExerciseInput from './ExerciseInput.vue'
import {names,ready,renderAnswer,type Selection,type Question} from './exercise'
import Speaking from './Speaking.vue'
import Review from './Review.vue'
import Scene from './Scene.vue'
import {api} from './api'
import {useDictation} from './useDictation'
import {openPractice,practiceKey} from './practice'
import {prepareSound,playCorrect} from './practiceSound'

type Feedback={correct:boolean,natural?:boolean,targetUsed?:boolean,reference:string,correction?:string,explanation:string,mode?:string}
type Attempt={requestId?:string,question:Question,originalAnswer?:string,
  status:'UNANSWERED'|'PENDING'|'FAILED'|'GRADED',answer?:string,feedback?:Feedback}
type Practice={selection?:Selection,session:{mode?:string,id:string,courseId:string,versionId:string,title:string,status:string,gradedCount:number,questionCount:number},
  attempts:Attempt[],speaking:Example[],courseStatus:string,aiAvailable:boolean}
const route=useRoute(),router=useRouter()
const results=route.path.startsWith('/results/')
const endpoint='/practice-sessions/'+encodeURIComponent(String(route.params.sessionId))
const record=ref<Practice>()
const index=ref(0),draft=ref(''),busy=ref(false),error=ref(''),composing=ref(false)
const answerField=ref<HTMLTextAreaElement>()
const {supported,active:dictating,message:voiceMessage,toggle,reset:resetVoice}=useDictation(draft)
const success=ref(false)
let successTimer:number|undefined
function celebrate(advance:()=>void,delay=500){
  success.value=true
  playCorrect()
  successTimer=window.setTimeout(()=>{
    success.value=false
    advance()
  },delay)
}
onUnmounted(()=>window.clearTimeout(successTimer))
const current=computed(()=>record.value?.attempts[index.value])
type Example={japanese:string,chinese:string}
const examples=ref<Example[]>([])
const oral=ref(-1)
const total=computed(()=>(record.value?.attempts.length??0)+examples.value.length)
function listeningPosition(data:Practice){
  const conversation=data.attempts.findIndex(a=>a.question.prompt.startsWith('会話｜'))
  if(conversation>=0)return conversation
  const first=data.attempts.findIndex(a=>a.question.kind==='SENTENCE')
  return first<0?data.attempts.length:first
}
const split=computed(()=>record.value?listeningPosition(record.value):0)
const promptParts=computed(()=>current.value?.question.spec?[]:current.value?.question.prompt.split('｜')??[])
const activity=computed(()=>{
  if(!current.value)return ''
  if(current.value.question.spec)return names[current.value.question.spec.type]
  switch(promptParts.value[0]){
    case '変換': return 'B　文型変換'
    case '絵': return 'B　絵を見て作文'
    case '会話': return 'C　会話'
    default: return (record.value?.attempts.length===10?'A　':'')+
      {SINGLE:'選択',BLANK:'穴埋め',SENTENCE:'作文'}[current.value.question.kind]
  }
})
const partnerPlaying=ref(false)
const partnerError=ref(false)
const synth=window.speechSynthesis
let partner:SpeechSynthesisUtterance|undefined
function stopPartner(){
  if(!partner)return
  partner=undefined
  partnerPlaying.value=false
  synth.cancel()
}
function playPartner(){
  if(partner)return stopPartner()
  const line=new SpeechSynthesisUtterance(promptParts.value[1])
  line.lang='ja-JP'
  line.rate=0.9
  line.onend=line.onerror=(e:Event)=>{
    if(partner!==line)return
    partner=undefined
    partnerPlaying.value=false
    partnerError.value=e.type==='error'
  }
  partner=line
  partnerPlaying.value=true
  partnerError.value=false
  synth.speak(line)
}
onUnmounted(stopPartner)
const numberOf=(i:number)=>i+1+(i>=split.value?examples.value.length:0)
const progressKey='speaking:'+route.params.sessionId
const passed=ref<(boolean|null)[]>([])
const sessionProgress=ref(false)
function saveProgress(){
  try{sessionStorage.setItem(progressKey,JSON.stringify({oral:oral.value,passed:passed.value}))}catch{}
}
function markOral(ok:boolean){
  passed.value[oral.value]=ok
  saveProgress()
  if(ok)celebrate(advanceOral,1000)
}
function showOral(i:number){
  oral.value=i
  saveProgress()
  window.scrollTo(0,0)
}
function retryOral(){
  if(!record.value)return
  const s=record.value.session
  showOral(Math.max(0,passed.value.findIndex(ok=>!ok)))
  const query={...route.query}
  delete query.questionId
  void router.push({path:'/courses/'+s.courseId+'/practice/'+s.id,query})
}
function advanceOral(){
  if(oral.value+1<examples.value.length)return showOral(oral.value+1)
  showOral(-1)
  if(record.value&&record.value.session.status!=='COMPLETED'&&split.value<record.value.attempts.length){
    index.value=split.value
    return
  }
  void router.replace({path:'/results/'+route.params.sessionId,query:route.query})
}
function loadExamples(data:Practice){
  examples.value=data.speaking??[]
  try{
    const saved=JSON.parse(sessionStorage.getItem(progressKey)??'null')
    sessionProgress.value=!!saved
    passed.value=examples.value.map((_,i)=>saved?.passed?.[i]??null)
    if(!results&&!route.query.questionId&&examples.value[saved?.oral])
      oral.value=saved.oral
  }catch{/* Storage may be disabled. */}
}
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
      adviceError.value=e.response?.status===429?'本日の AI アドバイスは上限に達しました。':'AIのアドバイスを取得できませんでした。採点結果は保存済みです。'
  }finally{asking.value=false}
}
function redo(){
  replaces.value=current.value?.requestId
  draft.value=current.value?.answer??''
  key=sent=error.value=''
}
const back=computed(()=>({path:'/courses/'+record.value?.session.courseId,query:route.query}))
const firstError=computed(()=>Math.max(0,record.value?.attempts.findIndex(a=>a.feedback?.correct===false||a.feedback?.natural===false)??0))
const correct=(a:Attempt)=>a.feedback?.correct===true&&a.feedback.natural!==false
const display=(a:Attempt)=>renderAnswer(a.question,a.answer)
const partial=computed(()=>['SHORT','SKILL'].includes(record.value?.session.mode||''))
const independent=computed(()=>record.value?.attempts.filter(a=>correct(a)&&!a.originalAnswer).length)
const pointNames=ref(new Map<string,string>())
async function loadPointNames(){
  try{
    const {data}=await api.get<{plan?:{points:{code:string,title:string}[]}}>(endpoint+'/progress')
    pointNames.value=new Map(data.plan?.points.map(p=>[p.code,p.title]))
  }catch{/* The result is still readable when the archived plan cannot be loaded. */}
}
const mastery=computed(()=>{
  const points=new Map<string,{answered:number,passed:number,review:number}>()
  for(const a of record.value?.attempts??[]){
    const code=a.question.pointCode
    if(!code||!a.question.spec)continue
    const point=points.get(code)??{answered:0,passed:0,review:0}
    if(a.feedback?.mode==='REVIEW')point.review++
    else {point.answered++;if(correct(a))point.passed++}
    points.set(code,point)
  }
  return Array.from(points)
})
let timer:number|undefined,closed=false,key='',sent='',restartKey=''
function beforeUnload(e:BeforeUnloadEvent){if(dirty()){e.preventDefault();e.returnValue=true}}
onBeforeRouteLeave(()=>!dirty()||window.confirm('未送信の回答は失われます。中断しますか？'))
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
      loadExamples(data)
      const i=data.attempts.findIndex(a=>a.status!=='GRADED')
      const target=data.attempts.findIndex(a=>a.question.id===route.query.questionId)
      index.value=target>=0?target:i<0?data.attempts.length-1:i
      if(!results&&target<0&&!sessionProgress.value&&i===listeningPosition(data)&&i>=0&&examples.value.length)
        showOral(0)
    }
    const previous=current.value
    record.value=data
    if(initial&&results&&mastery.value.length)void loadPointNames()
    if(replaces.value!==current.value?.requestId || current.value?.status==='PENDING')replaces.value=undefined
    const graded=current.value
    if(initial&&!results&&oral.value<0&&graded&&correct(graded)&&graded.status==='GRADED'){
      if(s.status==='COMPLETED')void router.replace({path:'/results/'+s.id,query:route.query})
      else next()
      return
    }
    if(!results&&!initial&&oral.value<0&&previous&&graded&&graded.question.id===previous.question.id
      &&graded.status==='GRADED'&&correct(graded)
      &&(previous.status!=='GRADED'||previous.requestId!==graded.requestId)){
      celebrate(next)
      return
    }
    if(initial&&results&&route.query.questionId){
      await nextTick()
      document.getElementById('question-'+route.query.questionId)?.scrollIntoView({block:'center'})
    }
    if(current.value?.status==='PENDING')timer=window.setTimeout(()=>void load(),1800)
  }catch {error.value='練習を読み込めません。もう一度お試しください。'}
}

async function submit(){
  stopPartner()
  const a=current.value
  if(!a||busy.value||composing.value||dictating.value||success.value)return
  resetVoice()
  prepareSound()
  advice.value=undefined
  adviceError.value=''
  busy.value=true
  error.value=''
  try{
    if(!editing.value && a.status==='FAILED')await api.post(endpoint+'/questions/'+a.question.id+'/retry')
    else if(editing.value){
      if(!dirty() || !ready(a.question,draft.value) || length.value>limit.value)return
      if(!key||sent!==draft.value){key=practiceKey();sent=draft.value}
      await api.post(endpoint+'/answers',{questionId:a.question.id,answer:draft.value,replaces:replaces.value},{headers:{'Idempotency-Key':key}})
    }
    await load()
  }catch(e:any){
    await load()
    if(editing.value||current.value?.status==='FAILED')
      error.value=e.response?.status===429?'本日の AI 採点は上限に達しました。':'送信を確認できません。回答は残っています。再送してください。'
  }finally{busy.value=false}
}
function next():void{
  stopPartner()
  partnerError.value=false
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
    if(split.value===index.value+1&&examples.value.length)return showOral(0)
    void router.replace({path:'/results/'+record.value.session.id,query:route.query})
  }else{
    index.value++
    draft.value=key=sent=''
    if(index.value===split.value&&examples.value.length)return showOral(0)
    if(current.value?.status==='GRADED'&&correct(current.value))return next()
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
      restartKey ||= practiceKey()
      const query={...route.query}
      delete query.questionId
      await openPractice(router,s.courseId,s.versionId,restartKey,query,record.value.selection)
    }else{
      await api.post('/courses/'+s.courseId+'/complete',{sessionId:s.id})
      record.value.courseStatus='COMPLETED'
    }
  }catch {error.value='もう一度お試しください。内容が更新された場合はレッスンに戻ってください。'}
  finally {busy.value=false}
}
</script>
<template>
  <div class="practice">
    <div v-if="error" role="alert" class="error">{{error}} <button @click="load(!record)">更新</button></div>
    <p class="skeleton" v-else-if="!record" role="status">読み込み中…</p>
    <template v-if="record && current">
      <div class="top"><b lang="ja">{{record.session.title}}</b>
        <RouterLink :to="back">{{results?'文法を確認':'中断'}} →</RouterLink>
      </div>
      <template v-if="!results">
        <div class="track"><span v-for="(a,i) in record.attempts" :key="a.question.id" :style="{order:numberOf(i)}"
          :class="{done:a.status==='GRADED'&&correct(a),wrong:a.status==='GRADED'&&!correct(a),now:oral<0&&i===index}"></span>
          <span v-for="(_,i) in examples" :key="'oral'+i" :style="{order:split+i+1}" :class="{done:passed[i],wrong:passed[i]===false,now:oral===i}"></span>
        </div>
        <div v-if="success" class="success" role="status">✓ 正解！</div>
        <article class="oral" v-if="oral>=0" :inert="success">
          <small>聞き取り　{{split+oral+1}} / {{total}}</small>
          <Speaking :key="oral" :examples="[examples[oral]]" @passed="markOral(true)" @incorrect="markOral(false)"/>
          <button :class="{again:!passed[oral]}" @click="advanceOral">
            {{!passed[oral]?'スキップ':oral+1===examples.length&&record.session.status==='COMPLETED'?'結果を見る':'次へ'}} →
          </button>
        </article>
        <article :inert="success" v-else-if="success||editing||current.status!=='GRADED'||!correct(current)">
          <small v-if="partial&&record.selection?.size&&total<record.selection.size">出題可能な {{total}} 問で練習します。<br></small>
          <small>{{numberOf(index)}} / {{total}}　·　{{activity}}</small>
          <template v-if="promptParts[0]==='絵'">
            <div class="picture" aria-hidden="true">{{promptParts[1]}}</div>
            <h3 class="hint" lang="zh-CN">{{promptParts[2]}}</h3>
          </template>
          <template v-else-if="promptParts[0]==='会話'">
            <div class="partner">
              <strong>{{promptParts[1]}}</strong>
              <button v-if="synth" type="button" :disabled="dictating" @click="playPartner">{{partnerPlaying?'■ 停止':'▶ 聞く'}}</button>
            </div>
            <small v-if="partnerError" role="alert">音声を再生できません。</small>
            <h3 class="hint" lang="zh-CN">{{promptParts[2]}}</h3>
          </template>
          <h3 v-else-if="current.question.spec?.type!=='PARTICLE'">{{promptParts[1]??current.question.prompt}}</h3>
          <form v-if="editing||success" @submit.prevent="submit">
            <fieldset :disabled="busy">
              <ExerciseInput :q="current.question" :key="current.question.id" v-model="draft">
                <textarea ref="answerField" :readonly="dictating" v-model="draft" lang="ja" aria-label="日本語の回答" :rows="limit===100||promptParts.length>1?2:4"
                  @compositionstart="composing=true" @compositionend="composing=false" placeholder="日本語で入力してください"></textarea>
                <div class="counter" :class="{error:length>limit}">{{length}} / {{limit}}</div>
                <template v-if="current.question.kind==='SENTENCE'">
                  <button type="button" class="again voice" :disabled="!supported||composing||partnerPlaying" :aria-pressed="dictating" @click="answerField&&toggle(answerField)">
                    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 10a7 7 0 0 0 14 0M12 17v5m-4 0h8"/></svg>
                    {{dictating?'入力を終了':'音声入力'}}
                  </button>
                  <p class="notice" role="status">{{voiceMessage||(supported?'音声は認識サービスに送信される場合があります。':'キーボードで入力してください。')}}</p>
                </template>
              </ExerciseInput>
              <button type="submit" :disabled="busy||dictating||!dirty()||!ready(current.question,draft)||composing||length>limit">{{busy?'送信中…':'回答する'}}</button>
              <button v-if="replaces" type="button" class="again" @click="resetVoice();replaces=undefined;error=''">やり直しを取消</button>
            </fieldset>
          </form>
          <template v-else>
            <p v-if="!correct(current)" class="answer">あなたの回答　{{display(current)}}</p>
            <p v-if="current.status==='PENDING'" role="status">採点中です。後から確認できます。</p>
            <div v-else-if="current.status==='FAILED'" role="alert">
              <p>採点が完了していません。端末で再採点できます。</p>
              <button :disabled="busy" @click="redo">もう一度解く</button>
              <button class="again" :disabled="busy" @click="submit">端末での採点</button>
            </div>
            <template v-else-if="current.feedback&&!correct(current)">
              <Review :feedback="current.feedback" :answer="current.question.spec?.type==='TRANSFORM'?current.answer:undefined"/>
              <div v-if="current.question.kind==='SENTENCE' && record.aiAvailable" class="assist">
                <Review v-if="advice" advice :feedback="advice"/>
                <template v-else>
                  <p class="notice">問題と回答を AIに送信します。個人情報は入力しないでください。助言は成績に影響しません。</p>
                  <button class="again" :disabled="busy||asking" @click="askAI">{{asking?'取得中…':'AIにアドバイスをもらう'}}</button>
                  <p v-if="adviceError" role="alert">{{adviceError}}</p>
                </template>
              </div>
              <button v-if="current.feedback.mode==='REVIEW'||current.feedback.correct===false||current.feedback.natural===false" class="again" :disabled="busy" @click="redo">もう一度解く</button>
              <button @click="next" :disabled="busy">{{index+1===split&&examples.length?'聞き取りを始める':index===record.attempts.length-1?'結果を見る':'次の問題へ'}} →</button>
            </template>
          </template>
        </article>
      </template>
      <template v-else>
        <article class="summary">
          <small>練習記録　#{{record.session.id}}</small>
          <h2>筆記 {{record.session.gradedCount}} / {{record.session.questionCount}} 問</h2>
          <p v-if="examples.length&&sessionProgress">聞き取り合格 {{passed.filter(Boolean).length}} / {{examples.length}} 問</p>
          <p>初回正解　{{independent}} / {{record.session.questionCount}}</p>
          <div v-if="mastery.length" class="mastery">
            <b>文法別の正解数（やり直し後）</b>
            <p v-for="([code,point],i) in mastery" :key="code">{{pointNames.get(code)||'文法 '+(i+1)}}　{{point.answered?point.passed+' / '+point.answered:'未判定'}} <span v-if="point.review">要確認 {{point.review}} 問</span></p>
          </div>
          <p v-if="partial">ミニ練習が終わりました。</p>
          <p v-else>{{record.courseStatus==='COMPLETED'?'このレッスンは完了しました。何度でも練習できます。':'採点が終わりました。レッスンを完了できます。'}}</p>
          <div class="actions">
            <button v-if="!partial" :disabled="busy||record.courseStatus==='COMPLETED'" @click="finish(false)">
              {{record.courseStatus==='COMPLETED'?'完了':'レッスンを完了'}}</button>
            <button v-if="examples.length" class="again" :disabled="busy" @click="retryOral">聞き取り練習</button>
            <button class="again" :disabled="busy" @click="finish(true)">もう一度練習</button>
            <RouterLink to="/courses">次のレッスンを選ぶ →</RouterLink>
          </div>
        </article>
        <Scene :version="record.session.versionId" :title="record.session.title"/>
        <details v-for="(a,i) in record.attempts" :key="a.question.id" :id="'question-'+a.question.id"
          :open="route.query.questionId?route.query.questionId===a.question.id:i===firstError">
          <summary>{{numberOf(i)}}　{{a.question.prompt.replaceAll('｜','　')}}</summary>
          <p v-if="a.originalAnswer">初回　{{renderAnswer(a.question,a.originalAnswer)}}</p>
          <p class="answer">今回　{{display(a)}}</p>
          <Review v-if="a.feedback" :feedback="a.feedback"/>
        </details>
      </template>
    </template>
  </div>
</template>
<style scoped>
.picture,.partner{background:#eff8f3;border-radius:18px;margin:14px 0 10px}
.picture{text-align:center;font-size:52px;padding:8px;line-height:1.55}
.partner{display:flex;align-items:center;justify-content:space-between;gap:8px;padding:12px 14px;border-bottom-left-radius:3px}
.partner strong{font-size:18px}
.partner button{margin:0;padding:7px 10px;flex:none;font-size:14px}
.hint{font-size:16px;margin:10px 0 14px;font-weight:550}
.picture+.hint{text-align:center}
.practice{max-width:780px;margin:auto;overflow-wrap:anywhere}
.top,.actions,.track{display:flex;align-items:center;gap:12px;flex-wrap:wrap}
.top{justify-content:space-between}
.top b{font-size:21px}
.track{margin:24px 0 16px;gap:6px}
.track span{flex:1;height:6px;background:#dce9e4;border-radius:6px}
.track .now{background:#da8b53}
.track .done{background:#157660}
.track .wrong{background:#cf3840}
.success{position:fixed;top:20%;left:50%;transform:translateX(-50%);z-index:10;padding:12px 26px;border-radius:24px;background:#116454;color:white;font-weight:700;box-shadow:0 4px 18px #143a3126;pointer-events:none}
.voice{display:inline-flex;align-items:center;justify-content:center;gap:6px;margin:0 0 6px;padding:8px 14px}
.voice[aria-pressed=true]{background:#ffeae6;color:#a12e32;border-color:#cc6767}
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
.mastery{background:white;padding:12px 16px;margin:14px 0;border-radius:14px}
.summary{background:#e4f3ec}
.actions{margin-top:22px}
.actions button{margin:0}
.again{background:white;color:#116454;border:1px solid #116454}
a{color:#116454;font-weight:650}
@media(max-width:540px){fieldset button{width:100%;margin-left:0}.top b{font-size:17px}}
.oral>button{display:block;margin:4px auto 0;min-height:44px}
.oral>.again{color:#526e65;border:0;background:transparent;font-size:14px}
.oral{padding:18px 20px 10px;box-shadow:0 6px 22px #184d3808}
@media(max-width:767px){
  fieldset:has(textarea) button[type=submit]{margin-top:8px}
  textarea{height:96px}
  fieldset:has(textarea) .voice{margin-top:4px}
  fieldset:has(textarea) .notice{margin:2px 0;font-size:12px}
  .practice .track{margin:12px 0 16px}
  .practice .top a{font-size:14px;padding:10px 0}
}
</style>
