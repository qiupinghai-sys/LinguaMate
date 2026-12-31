<script setup lang="ts">
import {computed} from 'vue'
const props=defineProps<{answer?:string,advice?:boolean,feedback:{correct:boolean,natural?:boolean,targetUsed?:boolean,reference:string,correction?:string,explanation:string,mode?:string}}>()
const change=computed(()=>{
  const ref=props.feedback.reference,answer=props.answer||''
  let left=0,right=0
  while(left<ref.length&&ref[left]===answer[left])left++
  while(right<Math.min(ref.length,answer.length)-left&&ref.at(-1-right)===answer.at(-1-right))right++
  return [ref.slice(0,left),ref.slice(left,ref.length-right),ref.slice(ref.length-right)]
})
</script>
<template>
  <div class="note" role="status" :class="{warn:!feedback.correct||feedback.natural===false}">
    <template v-if="advice">
      <b>AI アドバイス</b>
      <div v-if="feedback.natural!==undefined">自然さ　{{feedback.natural?'自然':'要改善'}}</div>
      <div v-if="feedback.targetUsed!==undefined">目標の文型　{{feedback.targetUsed?'使用済み':'使い方を確認しましょう'}}</div>
      <div v-if="feedback.correction">修正例　{{feedback.correction}}</div>
      <p>{{feedback.explanation}}</p>
    </template>
    <b v-else-if="feedback.correct&&feedback.natural!==false">正解！</b>
    <template v-else>
      <b>{{feedback.mode==='REVIEW'?'別の表現かもしれません。例と比べましょう。':'不正解'}}</b>
      <p v-if="answer">{{change[0]}}<mark>{{change[1]}}</mark>{{change[2]}}</p>
      <p v-else>{{feedback.mode==='REVIEW'?'参考例':'正解'}}　<span lang="ja">{{feedback.correction||feedback.reference}}</span></p>
      <p>{{feedback.explanation}}</p>
    </template>
  </div>
</template>
<style scoped>
.note{padding:18px;background:#e7f4ee;border-radius:14px;white-space:pre-wrap}
.warn{background:#fff2df;color:#913a22}
p{margin-top:10px}
</style>
