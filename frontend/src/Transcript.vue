<script setup lang="ts">
import {nextTick,onMounted,ref} from 'vue'
import {useRoute} from 'vue-router'
import {api} from './api'

const route=useRoute()
type Chat={conversation:{title:string,status:string},messages:{id:string,speaker:string,body?:string,status:string}[],
  review?:{summary:string,advice:string}}
const chat=ref<Chat>(),failed=ref(false)
async function load(){
  failed.value=false
  try{
    chat.value=(await api.get('/conversations/'+encodeURIComponent(String(route.params.conversationId)))).data
    await nextTick()
    const target=document.getElementById('message-'+route.query.messageId)
    if(target)target.scrollIntoView({block:'center'})
    else window.scrollTo(0,0)
  }catch{failed.value=true}
}
onMounted(load)
</script>
<template>
  <RouterLink to="/history?type=CONVERSATION">← 会話記録</RouterLink>
  <p v-if="failed" role="alert">会話を読み込めません。 <button @click="load">再試行</button></p>
  <article v-else-if="chat">
    <h2>{{chat.conversation.title}}</h2>
    <p v-if="chat.review">{{chat.review.summary}}<br>{{chat.review.advice}}</p>
    <p v-else-if="chat.conversation.status==='REVIEW_PENDING'">振り返りを作成中です。</p>
    <p v-else-if="chat.conversation.status==='REVIEW_FAILED'">振り返りを表示できません。会話は確認できます。</p>
    <h3>会話 · 閲覧のみ</h3>
    <p v-for="m in chat.messages" :key="m.id" :id="'message-'+m.id" :class="{target:m.id===route.query.messageId}">
      <b>{{m.speaker==='USER'?'自分':'アシスタント'}}</b><br>{{m.body||(m.status==='PENDING'?'生成中':'表示できません')}}
    </p>
  </article>
  <p v-else>会話を読み込み中…</p>
</template>
<style scoped>
p{white-space:pre-wrap;overflow-wrap:anywhere;background:white;border-radius:16px;margin:12px 0;padding:16px}
.target{outline:2px solid #b26c34;background:#fff4df}
</style>
