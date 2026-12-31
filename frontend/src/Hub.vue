<script setup lang="ts">
import {ref,onMounted} from 'vue'
import {useRoute} from 'vue-router'
import {api} from './api'
import {bookmark,numberOf,type Lesson} from './study'
const home=useRoute().path==='/dashboard'
const last=bookmark()
const loading=ref(true),error=ref(false),path=ref(''),title=ref(''),demo=ref(''),resume=ref(false)
async function load(){
  loading.value=true
  error.value=false
  try{
    const [{data},stats,progress]=await Promise.all([
      api.get('/courses',{params:{size:50}}),
      home?api.get('/me/progress'):null,
      home?api.get('/me/study-progress').catch(e=>{if(e.response?.status!==404)throw e}):null
    ])
    const lessons:Lesson[]=data.items
    const first=lessons.find(c=>numberOf(c)===1)??lessons[0]
    const pilot=lessons.find(c=>numberOf(c)===13)
    demo.value=pilot?'/courses/'+pilot.id:''
    const p=progress?.data
    const id=p?.courseId||stats?.data.resumeCourseId
    const session=p?.sessionId||stats?.data.resumeSessionId
    const local=pilot&&last.path.startsWith(demo.value+'?')&&last.version===pilot.versionId&&last.time>Date.parse(stats?.data.lastStudiedAt||'1970-01-01')
    resume.value=!!(local||id||session)
    title.value=local?last.title:lessons.find(c=>c.id===id)?.title||(session?'練習':first?.title)
    path.value=local?last.path:session&&id?'/courses/'+id+'/practice/'+session:session?'/results/'+session:
      id||first?'/courses/'+(id||first.id):''
  }catch{error.value=true}finally{loading.value=false}
}
onMounted(load)
</script>
<template>
  <div v-if="loading" role="status" class="skeleton">読み込み中…</div>
  <div v-else-if="error||!(home?path:demo)" role="alert">{{error?'読み込めませんでした':'レッスンがありません'}} <button @click="load">再試行</button></div>
  <template v-else-if="home">
    <div class="hero goal">
      <div class="sun"></div>
      <svg viewBox="0 0 400 200" class="fuji" aria-hidden="true">
        <path fill="#83b9aa" d="M0 200 102 146 190 51H239L325 149 400 179V200"/>
        <path fill="#fffaf0" d="M144 102 190 51H239L285 105 249 91 238 109 209 87 183 109 181 91Z"/>
        <path fill="#367969" d="M0 200Q86 132 200 166T400 130V200"/>
        <path fill="#16584e" d="M92 200Q186 142 313 177L400 155V200"/>
      </svg>
      <div class="relative"><small>今日の目標　 /　 1 ステップ</small>
        <h2>{{title}}</h2><RouterLink class="cta" :to="path">{{resume?'続きから':'はじめる'}}　→</RouterLink>
      </div>
    </div>
    <div class="links"><RouterLink to="/courses">レッスン一覧</RouterLink><RouterLink to="/review">今日の復習</RouterLink></div>
  </template>
  <template v-else>
    <h3>第13課　週末の予定</h3>
    <div class="links"><RouterLink v-for="(label,key) in {listen:'聞く',speak:'話す',scene:'場面会話'}" :key="key" :to="demo+'?unit='+key">{{label}}</RouterLink></div>
  </template>
</template>
<style scoped>
.goal h2{font-size:clamp(22px,4vw,34px);line-height:1.4;max-width:68%;margin:14px 0 24px}
@media(max-width:767px){.goal h2{max-width:100%}.sun{bottom:56px;right:15%}}
</style>
