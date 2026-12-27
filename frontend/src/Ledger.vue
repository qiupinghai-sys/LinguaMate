<script setup lang="ts">
import {computed,nextTick,onUnmounted,ref,watch} from 'vue'
import {useRoute,useRouter,type LocationQueryRaw} from 'vue-router'
import {api,useSession} from './api'
import SmartReview from './SmartReview.vue'

type Stats={startedCount:number,completedCount:number,lastStudiedAt?:string,resumeCourseId?:string,resumeSessionId?:string}
type Entry={type?:string,id?:string,resourceId?:string,title:string,courseId?:string,status:string,updatedAt?:string,occurredAt?:string,gradedCount?:number,questionCount?:number}
type Mistake={id:string,kind:string,courseId?:string,courseTitle?:string,original:string,corrected:string,explanation:string,occurredAt:string,sessionId?:string,questionId?:string,conversationId?:string,messageId?:string}
type Page<T>={items:T[],total:number,page:number,size:number}
const route=useRoute(),router=useRouter(),session=useSession()
const path=route.path,home=path==='/dashboard',history=path==='/history'
const tabs=[['','全部'],['COURSE','课程'],['PRACTICE','练习'],['CONVERSATION','对话']]
const states:Record<string,string>={IN_PROGRESS:'进行中',COMPLETED:'已完成',ACTIVE:'对话中',REVIEW_PENDING:'复盘中',REVIEW_FAILED:'复盘失败'}
const tab=computed(()=>String(route.query.type||''))
const overview=ref<Stats>(),rows=ref<Entry[]>([]),errors=ref<Mistake[]>([])
const courses=ref<{id:string,title:string}[]>([])
const total=ref(0),size=8,page=computed(()=>Number(route.query.page)||1)
const failed=ref(false),loading=ref(true)
const resume=computed(()=>overview.value?.resumeSessionId?'/results/'+overview.value.resumeSessionId:
  overview.value?.resumeCourseId?'/courses/'+overview.value.resumeCourseId:'/courses')
function date(value?:string){
  return value?new Date(value).toLocaleString('zh-CN',{year:'numeric',month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'}):'暂无记录'
}
let pending:LocationQueryRaw|undefined
async function change(key:string,value:string){
  // A second selection can arrive while the route guard is still checking the session.
  const base=key==='type'?{}:{...(pending??route.query),page:undefined}
  const query={...base,[key]:value||undefined}
  pending=query
  try {await router.replace({path,query})}
  finally {if(pending===query)pending=undefined}
}
function jump(e:Entry){
  const id=e.resourceId||e.id
  if(e.type==='COURSE')return '/courses/'+id
  if(e.type==='CONVERSATION')return '/conversation/'+id+(e.status==='ACTIVE'?'':'/review')
  return e.status==='COMPLETED'?'/results/'+id:'/courses/'+e.courseId+'/practice/'+id
}
function locationFor(m:Mistake){
  return m.sessionId?{path:'/results/'+m.sessionId,query:{questionId:m.questionId}}:
    {path:'/conversation/'+m.conversationId,query:{messageId:m.messageId}}
}
function position(){return 'ledger:'+session.userId+':'+route.fullPath}
function remember(e:MouseEvent){if((e.target as HTMLElement).closest('a')&&!home)sessionStorage.setItem(position(),String(window.scrollY))}
async function courseOptions(){
  const items:{id:string,title:string}[]=[]
  for(let n=1;;n++){
    const {data}=await api.get('/courses',{params:{page:n,size:50}})
    items.push(...data.items)
    if(!data.items.length||items.length>=data.total)break
  }
  courses.value=items
}
let seq=0
onUnmounted(()=>seq++)
async function load(){
  const token=++seq
  loading.value=true
  failed.value=false
  try{
    const {source,kind,status,courseId,type}=route.query
    const params={page:page.value,size}
    if(home||history){
      const endpoint=tab.value==='PRACTICE'?'practice-sessions':tab.value==='CONVERSATION'?'conversations':'activities'
      const [progress,list]=await Promise.all([
        api.get<Stats>('/me/progress'),
        api.get<Page<Entry>>('/me/'+endpoint,{params:home?{size:3}:{...params,status,type:endpoint==='activities'?type:undefined}})
      ])
      if(token!==seq)return
      overview.value=progress.data
      rows.value=list.data.items.map(e=>({...e,type:e.type||tab.value}))
      total.value=list.data.total
    }
    if(!history){
      const [list]=await Promise.all([
        api.get<Page<Mistake>>('/me/errors',{params:home?{size:2}:{...params,source,kind,courseId}}),
        !home&&!courses.value.length?courseOptions():Promise.resolve()
      ])
      if(token!==seq)return
      errors.value=list.data.items
      if(!home)total.value=list.data.total
    }
  }catch{if(token===seq)failed.value=true}
  finally{
    if(token===seq){
      loading.value=false
      await nextTick()
      if(!failed.value){
        window.scrollTo(0,Number(sessionStorage.getItem(position()))||0)
        sessionStorage.removeItem(position())
      }
    }
  }
}
watch(()=>route.fullPath,()=>{if(route.path===path)void load()},{immediate:true})
</script>
<template>
  <div class="ledger" @click.capture="remember">
    <div v-if="overview" class="stats">
      <div><small>已学课程</small><strong>{{overview.startedCount}}</strong></div>
      <div><small>已完成</small><strong>{{overview.completedCount}}</strong></div>
      <div><small>最近学习</small><b>{{date(overview.lastStudiedAt)}}</b></div>
      <RouterLink class="primary" :to="resume">{{overview.resumeSessionId?'继续练习':overview.resumeCourseId?'继续学习':overview.startedCount?'浏览课程':'选第一节课'}} →</RouterLink>
    </div>
    <SmartReview v-if="home" compact/>
    <div v-if="history" class="tools">
      <button v-for="[value,title] in tabs" :key="value" :aria-pressed="value===tab" @click="change('type',value)">{{title}}</button>
      <select v-if="tab" aria-label="学习状态" :value="route.query.status||''" @change="change('status',($event.target as HTMLSelectElement).value)">
        <option value="">全部状态</option>
        <option v-for="v in tab==='CONVERSATION'?['ACTIVE','REVIEW_PENDING','REVIEW_FAILED','COMPLETED']:['IN_PROGRESS','COMPLETED']"
          :key="v" :value="v">{{states[v]}}</option>
      </select>
      <RouterLink to="/mistakes">我的错题 →</RouterLink>
    </div>
    <div v-if="!history&&!home" class="tools">
      <select aria-label="错题来源" :value="route.query.source||''" @change="change('source',($event.target as HTMLSelectElement).value)">
        <option value="">所有来源</option><option value="PRACTICE">练习</option><option value="CONVERSATION">对话</option>
      </select>
      <select aria-label="错题类型" :value="route.query.kind||''" @change="change('kind',($event.target as HTMLSelectElement).value)">
        <option value="">所有类型</option><option value="GRAMMAR">语法错误</option><option value="UNNATURAL">不自然表达</option>
      </select>
      <select aria-label="关联课程" :value="route.query.courseId||''" @change="change('courseId',($event.target as HTMLSelectElement).value)">
        <option value="">所有课程</option><option v-for="c in courses" :key="c.id" :value="c.id">{{c.title}}</option>
      </select>
      <RouterLink to="/mistakes">清除筛选</RouterLink>
    </div>
    <div v-if="failed" role="alert">暂时无法加载，已保留上一次的内容。 <button @click="load">重试</button></div>
    <p v-else-if="loading" role="status">正在加载…</p>
    <template v-else-if="!home">
      <p role="status" v-if="total">共 {{total}} 条{{history?'记录':'错题'}}</p>
      <article v-if="!total||!history&&!errors.length||history&&!rows.length">
        <template v-if="Object.keys(route.query).length">没有匹配的记录。 <RouterLink :to="path">清除条件</RouterLink></template>
        <template v-else>{{history?'还没有学习记录。':'暂无错题。'}} <RouterLink to="/courses">浏览课程 →</RouterLink></template>
      </article>
    </template>
    <template v-if="home||history">
      <div v-if="home&&rows.length" class="heading"><h3>最近学习</h3><RouterLink to="/history">全部记录 →</RouterLink></div>
      <RouterLink class="activity" v-for="item in rows" :key="item.type+':'+(item.id||item.resourceId)" :to="jump(item)">
        <div>
          <small>{{tabs.find(t=>t[0]===item.type)?.[1]}}　·　{{date(item.occurredAt||item.updatedAt)}}</small>
          <h3 lang="ja">{{item.title}}</h3>
        </div>
        <span v-if="item.questionCount">{{item.gradedCount}} / {{item.questionCount}} 题</span>
        <b>{{states[item.status]}}　→</b>
      </RouterLink>
    </template>
    <div v-if="home&&errors.length" class="heading"><h3>近期错题</h3><RouterLink to="/mistakes">全部错题 →</RouterLink></div>
    <article v-for="m in errors" :key="m.id">
      <div class="heading">
        <small>{{m.sessionId?'练习':'对话'}}　·　{{m.kind==='GRAMMAR'?'语法错误':'不自然表达'}}　·　{{date(m.occurredAt)}}</small>
        <RouterLink v-if="m.courseId" :to="'/courses/'+m.courseId">{{m.courseTitle||'复习语法'}} →</RouterLink>
      </div>
      <div class="original"><b>原答</b><span lang="ja">{{m.original}}</span></div>
      <div class="corrected"><b>修正</b><span lang="ja">{{m.corrected}}</span></div>
      <p>{{m.explanation}}</p>
      <RouterLink :to="locationFor(m)">{{m.sessionId?'查看原题':'查看对话原文'}} →</RouterLink>
    </article>
    <div v-if="!home&&total>size" class="tools">
      <button :disabled="loading||page<=1" @click="change('page',String(page-1))">上一页</button>
      {{page}} / {{Math.ceil(total/size)}}
      <button :disabled="loading||page*size>=total" @click="change('page',String(page+1))">下一页</button>
    </div>
  </div>
</template>
<style scoped>
.ledger{overflow-wrap:anywhere}
.stats,.activity,.heading,.tools{display:flex;align-items:center;gap:14px;flex-wrap:wrap}
.stats{background:linear-gradient(120deg,#124e47,#237866);color:white;padding:24px;border-radius:20px;justify-content:space-between}
.stats div{display:grid;gap:3px}
.stats small{color:#deefe6}
.stats strong{font-size:28px;line-height:1.2}
.stats .primary{background:white;color:#12584d;border-radius:12px;padding:10px 16px}
.tools{margin:22px 0;gap:8px}
select,button{border:1px solid #cfdfd9;color:#24584c;border-radius:10px;background:white;padding:8px 14px;max-width:100%}
button[aria-pressed=true]{background:#116454;color:white}
button:disabled{opacity:.45}
a{color:#126253;font-weight:650}
a:hover{text-decoration:underline}
article,.activity{border:1px solid #dce8e3;border-radius:18px;margin:12px 0;padding:20px;background:white}
.activity{color:#183732;text-decoration:none}
.activity:hover{border-color:#4b897a;text-decoration:none}
.activity div{margin-right:auto}
.activity b{color:#116454;font-size:14px}
small,.activity span{color:#537068;font-weight:450}
.heading{justify-content:space-between}
.ledger>.heading{margin-top:26px}
.original,.corrected{display:flex;gap:14px;align-items:baseline;white-space:pre-wrap;margin-top:12px}
.original b,.corrected b{flex:none;font-size:14px}
.original{color:#994228}
.corrected{color:#116454}
article p{margin:14px 0;white-space:pre-wrap}
@media(max-width:540px){
  .stats{padding:18px}.stats div:nth-child(3){width:100%}
  .tools button,select{padding:8px 10px}
  article,.activity{padding:16px}
  .activity div{width:100%}
  .original,.corrected{display:grid;gap:2px}
}
</style>
