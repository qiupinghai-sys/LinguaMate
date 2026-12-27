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
  <RouterLink to="/history?type=CONVERSATION">← 对话记录</RouterLink>
  <p v-if="failed" role="alert">暂时无法读取对话。 <button @click="load">重试</button></p>
  <article v-else-if="chat">
    <h2>{{chat.conversation.title}}</h2>
    <p v-if="chat.review">{{chat.review.summary}}<br>{{chat.review.advice}}</p>
    <p v-else-if="chat.conversation.status==='REVIEW_PENDING'">正在生成复盘。</p>
    <p v-else-if="chat.conversation.status==='REVIEW_FAILED'">复盘暂不可用，仍可查看原文。</p>
    <h3>对话原文 · 只读</h3>
    <p v-for="m in chat.messages" :key="m.id" :id="'message-'+m.id" :class="{target:m.id===route.query.messageId}">
      <b>{{m.speaker==='USER'?'我':'助手'}}</b><br>{{m.body||(m.status==='PENDING'?'生成中':'消息暂不可用')}}
    </p>
  </article>
  <p v-else>正在加载对话…</p>
</template>
<style scoped>
p{white-space:pre-wrap;overflow-wrap:anywhere;background:white;border-radius:16px;margin:12px 0;padding:16px}
.target{outline:2px solid #b26c34;background:#fff4df}
</style>
