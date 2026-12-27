<script setup lang="ts">
import {computed, ref, onMounted} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {api,useSession} from './api'
import Courses from './Courses.vue'
import SmartReview from './SmartReview.vue'
import Ledger from './Ledger.vue'
import Transcript from './Transcript.vue'
import Practice from './Practice.vue'

const router = useRouter()
const session = useSession()
const leaving = ref(false)
const failed = ref(false)
async function logout(){
  leaving.value=true
  failed.value=false
  try {
    await api.post('/auth/logout')
    session.clear()
    sessionStorage.removeItem('verifyAddress')
    await router.replace('/login')
  } catch { failed.value=true }
  finally { leaving.value=false }
}
const route = useRoute()
const nav = [
  ['dashboard','学习首页','首页','M3 10 12 3l9 7v11H3z M9 21v-7h6v7'],
  ['courses','语法课程','课程','M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14'],
  ['review','智能复习','复习','M3 11a9 9 0 1 1 2 7M3 4v7h7m0 1 2 2 5-5'],
  ['history','学习记录','记录','M3 12a9 9 0 1 0 3-7L3 8m0-5v5h5m4-1v6l4 2'],
  ['mistakes','我的错题','错题','M5 3h14v18l-7-5-7 5z M9 9h6']
]
const current = computed(()=>{
  const key = route.params.sessionId||route.params.conversationId?'courses':route.meta.preview ? route.query.tab : route.path.split('/')[1]
  return nav.find(([slug])=>slug===key) ?? nav[0]
})
const state = ref<'loading'|'error'|'empty'>('loading')
async function check(){
  state.value='loading'
  try {
    const result = await api.get('/health',{timeout:5000})
    state.value=result.data?.status==='UP'?'empty':'error'
  } catch { state.value='error' }
}
const showCourses = computed(()=>/^\/courses(?:\/[^/]+)?$/.test(route.path))
const practiceTitle=computed(()=>route.params.sessionId?(route.path.startsWith('/results/')?'练习结果':'课程练习'):'')
const ledger=computed(()=>['/dashboard','/history','/mistakes'].includes(route.path))
onMounted(()=>{if(route.meta.preview||route.path==='/settings') void check()})
</script>

<template>
  <div class="layout">
    <aside>
      <div class="brand"><span>あ</span> LinguaMate</div>
      <nav aria-label="学习导航">
        <RouterLink v-for="[slug,title,label,path] in nav" :key="slug"
          :to="route.meta.preview ? '/preview?tab='+slug : '/'+slug"
          :class="{selected:current[0]===slug}">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="path"/></svg>
          <span class="desktop">{{title}}</span><span class="mobile">{{label}}</span>
        </RouterLink>
      </nav>
      <small class="desktop">日本語を、少しずつ。</small>
    </aside>
    <main>
      <header>
        <h1>{{practiceTitle||(route.path==='/settings'?'个人设置':current[1])}}</h1>
        <span v-if="route.meta.preview" role="status" :class="state">{{state==='empty'?'● 服务已连接':state==='loading'?'正在连接…':'服务未连接'}}</span>
        <button v-else :disabled="leaving" @click="logout">退出登录</button>
      </header>
      <p v-if="failed" class="error" role="alert">退出失败，请重试。</p>
      <Ledger v-if="ledger"/>
      <Transcript v-else-if="route.params.conversationId"/>
      <SmartReview v-else-if="route.path==='/review'" :compact="false"/>
      <Practice v-else-if="practiceTitle"/>
      <Courses v-else-if="showCourses"/>
      <template v-else>
      <div class="hero">
        <div class="sun"></div>
        <svg viewBox="0 0 400 200" aria-hidden="true" class="fuji">
          <path fill="#87b5a6" d="M0 200 105 146 190 51 239 51 313 138 400 173V200"/>
          <path fill="#fffaf0" d="M144 102 190 51 239 51 285 105 249 91 238 109 209 87 183 109 181 91Z"/>
          <path fill="#407e70" d="M0 200 Q80 128 183 167 T400 131 V200"/>
          <path fill="#215a51" d="M100 200 Q180 166 260 176 T400 159 V200"/>
        </svg>
        <div class="relative">
          <small>LINGUAMATE　 /　 日本語</small>
          <h2 lang="ja">こんにちは。</h2>
          <p>从一句日语开始，练习日常会话。</p>
        </div>
      </div>
      <section aria-live="polite">
        <div v-if="state==='loading'" class="animate-pulse">正在加载学习空间…</div>
        <template v-else-if="state==='error'">
          <h3>暂时无法连接学习服务</h3><p>请检查后端是否已启动。</p>
          <button @click="check">重新连接</button>
        </template>
        <template v-else>
          <h3>{{current[0]==='dashboard'?'还没有学习记录':'暂无'+current[1]+'内容'}}</h3>
          <p v-if="route.meta.preview">开发预览 · 当前仅展示页面框架，未加载个人数据。</p>
          <RouterLink v-if="route.meta.preview" to="/login">查看登录入口 →</RouterLink>
        </template>
      </section>
      </template>
    </main>
  </div>
</template>
