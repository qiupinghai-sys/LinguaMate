<script setup lang="ts">
import {ref,onUnmounted,watch} from 'vue'
import {preferences} from './study'
const props=defineProps<{text:string,kana:string,meaning:string}>()
const prefs=preferences()
const voice=window.speechSynthesis
const failed=ref(false),playing=ref(false)
let speech:SpeechSynthesisUtterance|undefined
function stop(){
  if(speech){speech=undefined;voice.cancel()}
  playing.value=false
}
function read(){
  if(playing.value)return stop()
  failed.value=false
  try{
    const u=new SpeechSynthesisUtterance(props.text)
    speech=u
    u.lang='ja-JP'
    u.rate=.88
    u.onend=u.onerror=(e:Event)=>{
      if(speech!==u)return
      playing.value=false
      speech=undefined
      failed.value=e.type==='error'
    }
    playing.value=true
    voice.speak(u)
  }catch{stop();failed.value=true}
}
watch(()=>props.text,()=>{stop();failed.value=false})
onUnmounted(stop)
</script>
<template>
  <div class="readingCard">
    <div class="switches">
      <button :aria-pressed="prefs.kana" @click="prefs.kana=!prefs.kana">かな</button>
      <button :aria-pressed="prefs.zh" @click="prefs.zh=!prefs.zh">中文</button>
    </div>
    <div class="face">
      <small v-if="prefs.kana&&text!==kana">{{kana}}</small>
      <strong lang="ja">{{text}}</strong>
      <span v-if="prefs.zh" lang="zh">{{meaning}}</span>
    </div>
    <button v-if="voice" @click="read">{{playing?'■ 停止':'▶ 聞く'}}</button>
    <slot :stop="stop"/>
    <small v-if="failed" role="status">音声を再生できません</small>
  </div>
</template>
<style scoped>
.readingCard{text-align:center;background:white;border:1px solid #dfebe4;padding:16px;border-radius:20px;margin:14px 0}
.switches{display:flex;gap:4px;justify-content:flex-end}
button{background:#eef5f2;color:#336156;padding:10px 16px;font-size:14px;min-height:44px}
button[aria-pressed=true]{background:#186a59;color:white}
.face{display:grid;align-content:center;gap:6px;min-height:152px;color:#54726b}
strong{font-size:clamp(22px,5vw,30px);color:#143e35;line-height:1.55}
</style>
