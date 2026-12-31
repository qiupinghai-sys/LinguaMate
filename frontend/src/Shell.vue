<script setup lang="ts">
import {computed, ref, onMounted} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {api,useSession} from './api'
import {preferences} from './study'
const prefs=preferences()
const options={kana:'ふりがな',zh:'中国語訳'}
import WordDeck from './WordDeck.vue'
import Hub from './Hub.vue'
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
  ['dashboard','ホーム','ホーム','M3 10 12 3l9 7v11H3z M9 21v-7h6v7'],
  ['courses','レッスン','レッスン','M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14'],
  ['training','トレーニング','トレーニング','M3 11v3m4-8v13m5-16v18m5-15v13m4-8v3'],
  ['review','復習','復習','M3 11a9 9 0 1 1 2 7M3 4v7h7m0 1 2 2 5-5'],
  ['profile','マイページ','マイページ','M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 8 0 0 1 16 0Z']
]
const current = computed(()=>{
  if(ledger.value||route.path==='/settings'||route.path==='/saved')
    return nav[['/mistakes','/saved'].includes(route.path)?3:4]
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
const practiceTitle=computed(()=>route.params.sessionId?(route.path.startsWith('/results/')?'練習結果':'練習'):'')
const ledger=computed(()=>['/history','/mistakes'].includes(route.path))
const titles:Record<string,string>={'/history':'学習記録','/mistakes':'間違いノート','/saved':'保存した言葉','/settings':'設定'}
onMounted(()=>{if(route.meta.preview) void check()})
</script>

<template>
  <div class="layout">
    <aside>
      <div class="brand"><span>あ</span> LinguaMate</div>
      <nav aria-label="学習メニュー">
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
        <h1>{{practiceTitle||titles[route.path]||current[1]}}</h1>
        <span v-if="route.meta.preview" role="status" :class="state">{{state==='empty'?'● 接続済み':state==='loading'?'接続中…':'未接続'}}</span>
        <RouterLink v-else-if="titles[route.path]" :to="'/'+current[0]">← {{current[1]}}</RouterLink>
        <button v-else-if="route.path==='/profile'" :disabled="leaving" @click="logout">ログアウト</button>
      </header>
      <p v-if="failed" class="error" role="alert">ログアウトできません。もう一度お試しください。</p>
      <Ledger v-if="ledger"/>
      <Transcript v-else-if="route.params.conversationId"/>
      <template v-else-if="route.path==='/review'">
        <div class="links"><RouterLink to="/saved">保存した言葉</RouterLink><RouterLink to="/mistakes">間違いノート</RouterLink></div>
        <SmartReview :compact="false"/>
      </template>
      <div v-else-if="route.path==='/profile'" class="links"><RouterLink to="/history">学習記録</RouterLink><RouterLink to="/settings">設定</RouterLink></div>
      <div v-else-if="route.path==='/settings'" class="links"><label v-for="(text,key) in options" :key="key">{{text}} <input type="checkbox" v-model="prefs[key]"></label></div>
      <WordDeck v-else-if="route.path==='/saved'"/>
      <Hub v-else-if="['/dashboard','/training'].includes(route.path)"/>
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
          <p>一言から、日常会話を始めましょう。</p>
        </div>
      </div>
      <section aria-live="polite">
        <div v-if="state==='loading'" class="animate-pulse">読み込み中…</div>
        <template v-else-if="state==='error'">
          <h3>接続できません</h3><p>サーバーの起動状況をご確認ください。</p>
          <button @click="check">再接続</button>
        </template>
        <template v-else>
          <h3>{{current[0]==='dashboard'?'まだ学習記録がありません':'現在、'+current[1]+'のデータはありません'}}</h3>
          <p v-if="route.meta.preview">開発プレビュー · 個人データは表示されません。</p>
          <RouterLink v-if="route.meta.preview" to="/login">ログインへ →</RouterLink>
        </template>
      </section>
      </template>
    </main>
  </div>
</template>
