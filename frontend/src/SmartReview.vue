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
    <div v-if="failed" role="alert">复习计划暂时无法加载。 <button @click="load">重试</button></div>
    <p v-else-if="!queue">正在整理复习计划…</p>
    <template v-else>
      <div class="banner">
        <small>{{compact?'智能复习':'今日计划'}}　/　{{queue.today}}</small>
        <h2>{{!queue.items.length?'从第一轮练习开始':due.length?'今天复习 '+due.length+' 节课':'今天的复习已完成'}}</h2>
        <p>{{!queue.items.length?'完成一轮练习后，这里会根据错题和练习日期安排复习。':due.length?'先回顾上轮错题，再进入课程重新练习。':'下一次复习日期为 '+upcoming[0]?.dueDate+'。'}}</p>
        <RouterLink class="go" v-if="compact&&queue.items.length" to="/review">查看复习计划 →</RouterLink>
        <RouterLink class="go" v-else-if="!due.length" to="/courses">浏览课程 →</RouterLink>
      </div>
      <template v-if="!compact">
        <template v-for="group in [{title:'今日待复习',items:due},{title:'接下来',items:upcoming}]" :key="group.title">
          <h3 v-if="group.items.length">{{group.title}}</h3>
          <article v-for="item in group.items" :key="item.courseId">
            <div><small>{{item.level}}　·　{{item.errors?'上轮错题 '+item.errors+' 道':item.dueDate+' 复习'}}</small>
              <h3 lang="ja">{{item.title}}</h3></div>
            <RouterLink :to="'/results/'+item.sessionId">回顾上轮</RouterLink>
            <RouterLink class="go" :to="'/courses/'+item.courseId">复习课程 →</RouterLink>
          </article>
        </template>
        <details><summary>复习日期如何安排？</summary>
          只看当前版本已批改完的练习。上轮有错题时立即推荐。连续无错时，间隔依次为 1、3、7、14、30 天，之后保持 30 天。按东京日期计算。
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
