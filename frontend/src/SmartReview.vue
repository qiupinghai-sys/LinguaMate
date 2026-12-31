<script setup lang="ts">
import {computed,onMounted,ref} from 'vue'
import {api} from './api'

defineProps<{compact:boolean}>()
type Item={courseId:string,title:string,level:string,sessionId:string,errors:number,dueDate:string}
const queue=ref<{today:string,items:Item[]}>()
const failed=ref(false)
const due=computed(()=>queue.value?.items.filter(i=>i.dueDate<=queue.value!.today)??[])
const upcoming=computed(()=>queue.value?.items.filter(i=>i.dueDate>queue.value!.today)??[])
async function load(){
  failed.value=false
  try{queue.value=(await api.get('/me/reviews')).data}
  catch{failed.value=true}
}
onMounted(load)
</script>
<template>
  <div class="reviews" aria-live="polite">
    <div v-if="failed" role="alert">復習予定を読み込めません。 <button @click="load">再試行</button></div>
    <p v-else-if="!queue">復習予定を確認中…</p>
    <template v-else>
      <div class="banner">
        <small>{{compact?'復習':'今日の予定'}}　/　{{queue.today}}</small>
        <h2>{{!queue.items.length?'まずは練習してみましょう':due.length?'今日の復習は '+due.length+' レッスン':'今日の復習は完了です'}}</h2>
        <p>{{!queue.items.length?'練習を終えると、間違いと練習日に合わせて復習予定が決まります。':due.length?'前回の間違いを確認して、もう一度練習しましょう。':'次の復習日　'+upcoming[0]?.dueDate+'。'}}</p>
        <RouterLink class="go" v-if="compact&&queue.items.length" to="/review">予定を見る →</RouterLink>
        <RouterLink class="go" v-else-if="!due.length" to="/courses">レッスンを探す →</RouterLink>
      </div>
      <template v-if="!compact">
        <template v-for="group in [{title:'今日の復習',items:due},{title:'今後の予定',items:upcoming}]" :key="group.title">
          <h3 v-if="group.items.length">{{group.title}}</h3>
          <article v-for="item in group.items" :key="item.courseId">
            <div><small>{{item.level}}　·　{{item.errors?'前回の間違い '+item.errors+' 問':item.dueDate+' 復習'}}</small>
              <h3 lang="ja">{{item.title}}</h3></div>
            <RouterLink :to="'/results/'+item.sessionId">前回の結果</RouterLink>
            <RouterLink class="go" :to="'/courses/'+item.courseId">復習する →</RouterLink>
          </article>
        </template>
        <details><summary>復習日はどう決まりますか？</summary>
          最新版の採点済みの練習が対象です。間違いがあればすぐに復習できます。全問正解が続くと、間隔は1、3、7、14、30日と延び、その後は30日ごとになります。日本時間で計算します。
        </details>
      </template>
    </template>
  </div>
</template>
<style scoped>
.banner{background:linear-gradient(115deg,#d8efe5,#f4f6df);padding:clamp(20px,5vw,42px);border-radius:22px;margin:18px 0}
h2{font-size:clamp(24px,4vw,34px)}
small,details{color:#47655c}
a{color:#116454;font-weight:600}
.go{display:inline-block;background:#116454;color:white;border-radius:12px;padding:10px 18px}
.banner a{margin-top:18px}
article{display:flex;align-items:center;gap:18px;flex-wrap:wrap;background:white;padding:20px;border:1px solid #dce8e3;border-radius:16px;margin:12px 0}
article div{margin-right:auto}
.reviews>h3,details{margin-top:26px}
summary{cursor:pointer}
@media(max-width:540px){article div{width:100%}}
</style>
