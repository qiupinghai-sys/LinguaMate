<script setup lang="ts">
import {computed,ref} from 'vue'
import type {Question} from './exercise'
const props=defineProps<{q:Question}>()
const draft=defineModel<string>({required:true})
const parts=computed(()=>props.q.prompt.split('＿'))
const ids=computed(()=>draft.value?draft.value.split(','):[])
const label=(id:string)=>props.q.options.find(o=>o.id===id)?.text
const active=ref(0)
function fill(id:string){
  const values=Array.from({length:parts.value.length-1},(_,i)=>ids.value[i]||'')
  values[active.value]=id
  draft.value=values.join(',')
  const next=values.indexOf('')
  if(next>=0)active.value=next
}
</script>
<template>
  <div class="blocks">
    <template v-if="q.spec?.type==='ORDER'">
      <div class="line" aria-label="回答">
        <span v-if="!ids.length">語を選んでください</span>
        <button type="button" v-for="(id,i) in ids" :key="id" @click="draft=ids.filter((_,n)=>n!==i).join(',')">{{label(id)}} ×</button>
      </div>
      <button type="button" v-for="o in q.options" :key="o.id" :disabled="ids.includes(o.id)" @click="draft=[...ids,o.id].join(',')">{{o.text}}</button>
      <button type="button" class="clear" @click="draft=''">リセット</button>
    </template>
    <template v-else>
      <div class="line"><template v-for="(part,i) in parts" :key="i">{{part}}<button v-if="i<parts.length-1" type="button" :aria-label="'空欄 '+(i+1)" :aria-pressed="i===active" @click="active=i">{{label(ids[i])||'＿'}}</button></template></div>
      <button type="button" v-for="o in q.options" :key="o.id" @click="fill(o.id)">{{o.text}}</button>
    </template>
  </div>
</template>
<style scoped>
.line{border-radius:14px;background:#eff6f3;padding:12px;margin:16px 0;min-height:78px;line-height:2}
button{min-width:44px;min-height:44px;margin:3px;padding:8px 12px}
.line button,.clear{color:#16594e;background:white;border:1px solid #a4c7be}
.line [aria-pressed=true]{box-shadow:0 0 0 2px #be6434}
button:disabled{opacity:.35}
</style>
