<script setup lang="ts">
import {nextTick,ref,watch,onUnmounted} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {api} from './api'
import {openPractice} from './practice'
import Scene from './Scene.vue'
import Speaking from './Speaking.vue'

const labels = {NOT_STARTED:'未开始',IN_PROGRESS:'学习中',COMPLETED:'已完成'}
type Course = {id:string,versionId:string,title:string,category:string,level:string,summary:string,status:keyof typeof labels}
type Detail = {course:Course,activeSessionId?:string,connection:string,explanation:string,usage:string,commonErrors:string,
  comparison?:string,examples:{japanese:string,chinese:string}[]}
const route=useRoute(), router=useRouter()
const id=route.params.courseId
const list=ref<Course[]>([]), categories=ref<string[]>([]), detail=ref<Detail>()
const loading=ref(true), failed=ref(false), total=ref(0)
const size=12
const page=()=>Math.max(1,Number(route.query.page)||1)
const position=()=> 'course-list:'+router.resolve({path:'/courses',query:route.query}).fullPath
function remember(){ sessionStorage.setItem(position(),String(window.scrollY)) }
function filter(key:string,value:string){
  void router.replace({path:'/courses',query:{...route.query,page:undefined,[key]:value||undefined}})
}
const starting=ref(false),startError=ref('')
let intent=''
async function start(){
  if(!detail.value||starting.value)return
  starting.value=true
  startError.value=''
  try{
    const c=detail.value.course
    intent ||= crypto.randomUUID()
    await openPractice(router,c.id,c.versionId,intent,route.query)
  }catch(e:any){
    if(e.response?.data?.code==='VERSION_CHANGED'){
      intent=''
      await load()
      startError.value='课程内容已更新，请阅读新版后再开始。'
    }else startError.value='暂时无法开始练习，请重试。'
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
watch(()=>route.fullPath,()=>{if(route.path===(id?'/courses/'+id:'/courses'))void load()},{immediate:true})
</script>
<template>
  <div class="catalog">
    <RouterLink v-if="id" class="back" :to="{path:'/courses',query:route.query}">← 返回课程列表</RouterLink>
    <div v-else class="filters">
      <div role="group" aria-label="等级">
        <button v-for="v in ['', 'N5','N4','N3']" :key="v" :aria-pressed="(route.query.level||'')===v"
          @click="filter('level',v)">{{v||'全部'}}</button>
      </div>
      <select aria-label="分类" :value="route.query.category||''" @change="filter('category',($event.target as HTMLSelectElement).value)">
        <option value="">全部分类</option><option v-for="v in categories" :key="v">{{v}}</option>
      </select>
      <select aria-label="进度" :value="route.query.status||''" @change="filter('status',($event.target as HTMLSelectElement).value)">
        <option value="">全部进度</option><option v-for="(label,key) in labels" :key="key" :value="key">{{label}}</option>
      </select>
      <RouterLink class="back" to="/courses">清除筛选</RouterLink>
    </div>
    <p v-if="loading" role="status">正在加载课程…</p>
    <div v-else-if="failed" role="alert" class="error">
      {{detail?'学习进度未能保存。':'课程暂时无法加载。'}} <button @click="load">重试</button>
    </div>
    <template v-if="!loading && !id && !failed">
      <p role="status">{{total?'共 '+total+' 节课':'没有符合条件的课程，请清除筛选后重试。'}}</p>
      <div class="cards">
        <RouterLink class="lesson" v-for="(item,i) in list" :key="item.id"
          :to="{path:'/courses/'+item.id,query:route.query}" @click="remember">
          <div class="meta"><span>{{item.level}}　·　{{item.category}}</span><b>{{labels[item.status]}}</b></div>
          <small>LESSON　{{String((page()-1)*size+i+1).padStart(2,'0')}}</small>
          <h3 lang="ja">{{item.title}}</h3>
          <p>{{item.summary}}</p>
          <strong>{{item.status==='NOT_STARTED'?'开始学习':item.status==='IN_PROGRESS'?'继续学习':'复习课程'}}　→</strong>
        </RouterLink>
      </div>
      <div class="pages" v-if="total>size||page()>1">
        <button :disabled="page()<=1" @click="filter('page',String(page()-1))">上一页</button>
        {{page()}} / {{Math.ceil(total/size)}}
        <button :disabled="page()*size>=total" @click="filter('page',String(page()+1))">下一页</button>
      </div>
    </template>
    <article v-if="!loading && detail">
      <div class="intro">
        <div class="meta">{{detail.course.level}}　·　{{detail.course.category}}<b>{{labels[detail.course.status]}}</b></div>
        <h2 lang="ja">{{detail.course.title}}</h2>
        <strong>接续　</strong>{{detail.connection}}
      </div>
      <div class="reading">
        <h3>用法解说</h3><p>{{detail.explanation}}</p>
        <h3>例句</h3>
        <div v-for="(ex,index) in detail.examples" :key="index" class="example">
          <div lang="ja">{{ex.japanese}}</div>{{ex.chinese}}
        </div>
        <Speaking :key="detail.course.versionId" :examples="detail.examples.slice(0,2)"/>
        <h3>使用场景</h3><p>{{detail.usage}}</p>
        <div class="tip"><h3>容易出错的地方</h3>{{detail.commonErrors}}</div>
        <template v-if="detail.comparison"><h3>相似表达</h3><p>{{detail.comparison}}</p></template>
        <RouterLink class="back" :to="{path:'/courses',query:route.query}">← 返回课程列表</RouterLink>
      </div>
      <Scene :key="detail.course.versionId" :version="detail.course.versionId" :title="detail.course.title"/>
      <div class="practice-start">
        <span v-if="startError" role="alert" class="error">{{startError}}</span>
        <button :disabled="starting" @click="start">{{starting?'正在打开…':detail.activeSessionId?'继续练习':'开始练习'}} →</button>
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
.example div {color:#183732;font-size:20px}
.tip {background:#fff5e8;border-radius:14px;padding:18px}
.tip h3 {color:#894b23}
.practice-start{padding:18px 5%;background:#f1f8f4;border-top:1px solid #dbe9e3;display:flex;gap:12px;align-items:center;justify-content:flex-end;flex-wrap:wrap}
@media(max-width:767px){
  article{overflow:visible}
  .practice-start{position:sticky;bottom:calc(76px + env(safe-area-inset-bottom));padding:10px;border-radius:14px}
  .practice-start button{width:100%}
}
</style>
