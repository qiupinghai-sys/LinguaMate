<script setup lang="ts">
defineProps<{feedback:{correct:boolean,natural?:boolean,targetUsed?:boolean,reference:string,correction?:string,explanation:string,mode?:string}}>()
</script>
<template>
  <div class="note" role="status" :class="{warn:!feedback.correct||feedback.natural===false}">
    <b v-if="feedback.mode==='LOCAL'">{{feedback.correct?'回答正确 · 本地批改':'未匹配本地规则'}}</b>
    <b v-else>{{feedback.mode==='REFERENCE_MATCH'?'与参考句一致':feedback.mode==='AI'?(feedback.correct?'语法正确':'语法需要调整'):(feedback.correct?'回答正确':'再看一下这道题')}}</b>
    <div v-if="feedback.natural!==undefined">自然度　{{feedback.natural?'自然':'建议调整'}}</div>
    <div v-if="feedback.targetUsed!==undefined">目标句型　{{feedback.targetUsed?'已使用':'尚未正确使用'}}</div>
    <div v-if="feedback.correction">建议修改　{{feedback.correction}}</div>
    <p>参考答案　{{feedback.reference}}</p>
    <p>{{feedback.explanation}}</p>
    <small v-if="feedback.mode==='LOCAL'&&!feedback.correct">本地规则只覆盖部分表达，请对照参考答案检查。</small>
    <small v-if="feedback.mode==='AI'">AI 批改仅供参考</small>
  </div>
</template>
<style scoped>
.note{padding:18px;background:#e7f4ee;border-radius:14px;white-space:pre-wrap}
.warn{background:#fff2df}
p{margin-top:10px}
</style>
