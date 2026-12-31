<script setup lang="ts">
import {nextTick,ref,watch,onUnmounted} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {api} from './api'
import type {Selection} from './exercise'
import {openPractice,practiceKey} from './practice'
import {numberOf} from './study'
import Pilot from './Pilot.vue'
import Scene from './Scene.vue'

const synth = window.speechSynthesis
const playing = ref<number>()
const audioError = ref(false)
let utterance: SpeechSynthesisUtterance | undefined
function stopExample(){
  if(!utterance) return
  utterance = undefined
  playing.value = undefined
  synth.cancel()
}
function readExample(text:string,index:number){
  const stopping = playing.value === index
  stopExample()
  if(stopping) return
  audioError.value = false
  const speech = new SpeechSynthesisUtterance(text)
  speech.lang = 'ja-JP'
  speech.rate = 0.9
  speech.onend = speech.onerror = (event: Event) => {
    if(utterance !== speech) return
    playing.value = undefined
    utterance = undefined
    audioError.value = event.type === 'error'
  }
  utterance = speech
  playing.value = index
  synth.speak(speech)
}
onUnmounted(stopExample)

const labels = {NOT_STARTED:'未学習',IN_PROGRESS:'学習中',COMPLETED:'完了'}
type Course = {code?:string,id:string,versionId:string,title:string,category:string,level:string,summary:string,status:keyof typeof labels}
type Detail = {poolSkills?:string[],examSize?:number,plan?:{points:{code:string,title:string}[]},course:Course,activeSessionId?:string,connection:string,explanation:string,usage:string,commonErrors:string,
  comparison?:string,examples:{japanese:string,chinese:string}[]}
const route=useRoute(), router=useRouter()
const id=route.params.courseId
const list=ref<Course[]>([]), categories=ref<string[]>([]), detail=ref<Detail>()
const loading=ref(true), failed=ref(false), total=ref(0)
const size=30
const page=()=>Math.max(1,Number(route.query.page)||1)
const position=()=> 'course-list:'+router.resolve({path:'/courses',query:route.query}).fullPath
function remember(){ sessionStorage.setItem(position(),String(window.scrollY)) }
function filter(key:string,value:string){
  void router.replace({path:'/courses',query:{...route.query,page:undefined,[key]:value||undefined}})
}
const starting=ref(false),startError=ref('')
let intent='',scope=''
async function start(selection?:Selection){
  if(!detail.value||starting.value)return
  starting.value=true
  startError.value=''
  try{
    const c=detail.value.course
    const target=JSON.stringify(selection||{})
    if(scope!==target){scope=target;intent=''}
    intent ||= practiceKey()
    await openPractice(router,c.id,c.versionId,intent,route.query,selection)
  }catch(e:any){
    if(e.response?.data?.code==='VERSION_CHANGED'){
      intent=''
      await load()
      startError.value='内容が更新されました。最新版を読んでから始めてください。'
    }else if(e.response?.data?.code==='INVALID_STATE')startError.value='条件に合う問題が足りません。条件を変えてください。'
    else startError.value='練習を開始できません。もう一度お試しください。'
  }finally{starting.value=false}
}
let request=0
onUnmounted(()=>request++)
async function load(){
  const seq=++request
  failed.value=false
  loading.value=true
  try {
    if(id){
      window.scrollTo(0,0)
      const url='/courses/'+encodeURIComponent(String(id))
      const {data}=await api.get<Detail>(url)
      if(seq!==request)return
      detail.value=data
      const progress=await api.post(url+'/start')
      detail.value.course.status=progress.data.status
    }else{
      const {level,category,status}=route.query
      const [result,tags]=await Promise.all([
        api.get('/courses',{params:{level,category,status,page:page(),size}}),
        api.get('/courses/categories')])
      if(seq!==request)return
      list.value=result.data.items
      total.value=result.data.total
      categories.value=tags.data.items
    }
  }catch { if(seq===request)failed.value=true }
  finally {
    if(seq===request){
      loading.value=false
      await nextTick()
      if(!id&&!failed.value){
        window.scrollTo(0,Number(sessionStorage.getItem(position()))||0)
        sessionStorage.removeItem(position())
      }
    }
  }
}
watch(()=>id?route.path:route.fullPath,()=>{if(route.path===(id?'/courses/'+id:'/courses'))void load()},{immediate:true})
</script>
<template>
  <div class="catalog">
    <RouterLink v-if="id&&!route.query.unit" class="back" :to="{path:'/courses',query:{...route.query,unit:undefined}}">← レッスン一覧へ</RouterLink>
    <div v-else-if="!id" class="filters">
      <div role="group" aria-label="レベル">
        <button v-for="v in ['', 'N5','N4','N3']" :key="v" :aria-pressed="(route.query.level||'')===v"
          @click="filter('level',v)">{{v||'すべて'}}</button>
      </div>
      <select aria-label="カテゴリ" :value="route.query.category||''" @change="filter('category',($event.target as HTMLSelectElement).value)">
        <option value="">全カテゴリ</option><option v-for="v in categories" :key="v">{{v}}</option>
      </select>
      <select aria-label="進み具合" :value="route.query.status||''" @change="filter('status',($event.target as HTMLSelectElement).value)">
        <option value="">すべての状態</option><option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option>
      </select>
      <RouterLink class="back" to="/courses">条件をクリア</RouterLink>
    </div>
    <p class="skeleton" v-if="loading" role="status">読み込み中…</p>
    <div v-else-if="failed" role="alert" class="error">
      {{detail?'進捗を保存できませんでした。':'レッスンを読み込めません。'}} <button @click="load">再試行</button>
    </div>
    <template v-if="!loading && !id && !failed">
      <p role="status">{{total?'全 '+total+' レッスン':'該当するレッスンがありません。条件を変更してください。'}}</p>
      <button v-if="!total" @click="load">再読み込み</button>
      <div class="links map">
        <RouterLink class="mapItem" v-for="item in list" :key="item.id"
          :to="{path:'/courses/'+item.id,query:route.query}" @click="remember">
          <b>{{numberOf(item)||item.level}}</b>
          <span>{{item.title.replace(/^第\d+課\s*/,'')}}</span>
          <small>{{labels[item.status]}}</small>
        </RouterLink>
      </div>
      <div class="pages" v-if="total>size||page()>1">
        <button :disabled="page()<=1" @click="filter('page',String(page()-1))">前へ</button>
        {{page()}} / {{Math.ceil(total/size)}}
        <button :disabled="page()*size>=total" @click="filter('page',String(page()+1))">次へ</button>
      </div>
    </template>
    <template v-if="!loading&&!failed&&detail&&numberOf(detail.course)===13">
      <Pilot :key="String(route.query.unit||'menu')" :course="detail.course" :busy="starting" :active="!!detail.activeSessionId" @start="start" :skills="detail.poolSkills" :points="detail.plan?.points" :exam-size="detail.examSize"/>
      <p v-if="startError" role="alert" class="error">{{startError}}</p>
    </template>
    <article v-else-if="!loading && !failed && detail">
      <div class="intro">
        <div class="meta">{{detail.course.level}}　·　{{detail.course.category}}<b>{{labels[detail.course.status]}}</b></div>
        <h2 lang="ja">{{detail.course.title}}</h2>
        <strong>接続　</strong>{{detail.connection}}
      </div>
      <div class="reading">
        <h3>使い方</h3><p>{{detail.explanation}}</p>
        <h3>例文</h3>
        <p v-if="!synth || audioError" role="status">再生できません。端末の日本語音声をご確認ください。</p>
        <div v-for="(ex,index) in detail.examples" :key="index" class="example">
          <div lang="ja">{{ex.japanese}}</div>
          <span lang="zh-CN">{{ex.chinese}}</span>
          <button v-if="synth" class="listen" :aria-label="'例文'+(index+1)+(playing===index?'を停止':'を聞く')" @click="readExample(ex.japanese,index)">
            {{playing===index?'■ 停止':'▶ 聞く'}}
          </button>
        </div>
        <h3>使う場面</h3><p style="white-space:pre-line">{{detail.usage}}</p>
        <div class="tip"><h3>よくある間違い</h3>{{detail.commonErrors}}</div>
        <template v-if="detail.comparison"><h3>似た表現</h3><p>{{detail.comparison}}</p></template>
        <RouterLink class="back" :to="{path:'/courses',query:route.query}">← 一覧へ</RouterLink>
      </div>
      <Scene :key="detail.course.versionId" :version="detail.course.versionId" :title="detail.course.title"/>
      <div v-if="detail.poolSkills" class="practice-start">
        <button :disabled="starting" @click="start({mode:'SHORT',size:5})">ミニ練習</button>
        <button v-if="detail.poolSkills.length" :disabled="starting" @click="start({mode:'TEST'})">総合テスト</button>
      </div>
      <div class="practice-start">
        <span v-if="startError" role="alert" class="error">{{startError}}</span>
        <button :disabled="starting" @click="start()">{{starting?'準備中…':detail.activeSessionId?'練習を続ける':'練習を始める'}} →</button>
      </div>
    </article>
  </div>
</template>
<style scoped>
.catalog {color:#153e37;overflow-wrap:anywhere}
.filters,.pages,.meta {display:flex;align-items:center;flex-wrap:wrap;gap:10px}
.filters {margin-bottom:20px}
.filters button,select {background:white;border:1px solid #cadfd7;color:#26594d;padding:8px 13px;border-radius:10px}
.filters button {margin-right:4px}
.filters button[aria-pressed=true] {background:#116454;color:white}
.back,strong {color:#116454;font-weight:650}
.back:hover {text-decoration:underline}
.catalog>p,.lesson p,.example {color:#506e65}
.cards {display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,272px),1fr));gap:16px;margin-top:14px}
.lesson,article {background:white;border:1px solid #d8e7df;border-radius:20px;overflow:hidden}
.lesson {display:flex;flex-direction:column;padding:24px}
.lesson:hover {border-color:#388374;box-shadow:0 6px 22px #164e4010}
.meta {justify-content:space-between;font-size:14px}
.meta b {background:#e5f3ed;color:#116454;padding:3px 12px;border-radius:30px}
small {margin:28px 0 4px;letter-spacing:2px;font-size:11px;color:#8c4d26}
.lesson h3 {font-size:24px}
.lesson p {margin:8px 0 22px}
.lesson strong {margin-top:auto}
.pages {justify-content:center;margin-top:22px}
button:disabled {opacity:.5}
article {margin-top:16px}
.intro,.reading {padding:clamp(20px,4vw,42px)}
.intro {background:linear-gradient(115deg,#d8efe5,#f4f6df)}
.intro b {background:white}
.reading h3 {margin-bottom:8px}
.reading p,.tip,.example:last-of-type {margin-bottom:26px}
.example {border-left:3px solid #76b69d;padding-left:16px;margin-bottom:16px}
.example+h3 {margin-top:26px}
.listen {display:block;margin-top:8px;background:#e1f2eb;color:#115a4b;font-size:15px;font-weight:650;padding:9px 18px}
.example div {color:#183732;font-size:20px}
.tip {background:#fff5e8;border-radius:14px;padding:18px}
.tip h3 {color:#894b23}
.practice-start{padding:18px 5%;background:#f1f8f4;border-top:1px solid #dbe9e3;display:flex;gap:12px;align-items:center;justify-content:flex-end;flex-wrap:wrap}
@media(max-width:767px){
  .filters{display:grid;grid-template-columns:1fr 1fr}
  .filters select{min-width:0;width:100%}
  .filters [role=group]{grid-column:1/-1;display:grid;grid-template-columns:repeat(4,1fr);gap:6px}
  .filters button{padding:8px 0;margin:0}
  article{overflow:visible}
  .practice-start{position:sticky;bottom:calc(76px + env(safe-area-inset-bottom));padding:10px;border-radius:14px}
  .practice-start button{width:100%}
}
.map{grid-template-columns:repeat(auto-fit,minmax(min(100%,330px),1fr))}
.map .mapItem{display:grid;grid-template-columns:38px 1fr auto auto;gap:10px;padding:12px}
.map b{background:#e6f3ed;text-align:center;line-height:38px;border-radius:13px}
.map small{margin:0;letter-spacing:0;color:#57736c}
.mapItem:hover{border-color:#76ac9c}
</style>
