<script setup lang="ts">
import {computed,ref} from 'vue'
import ReadingCard from './ReadingCard.vue'
import {remember} from './study'
import {words} from './words'
const props=defineProps<{version?:string}>()
const emit=defineEmits<{complete:[]}>()
const marks=remember('V13-marks',{stars:[] as number[],known:[] as number[]})
const deck=remember('V13:'+props.version,{pos:0,viewed:[] as number[]})
const filter=ref<'stars'|'known'>('stars')
const active=ref<number>()
const position=computed(()=>props.version?deck.pos:active.value)
const current=computed(()=>position.value===undefined?undefined:words[position.value])
const group=computed(()=>Math.floor(deck.pos/7))
function toggle(list:number[],id:number){
  if(list.includes(id))list.splice(list.indexOf(id),1)
  else list.push(id)
}
function next(){
  if(!deck.viewed.includes(deck.pos))deck.viewed.push(deck.pos)
  if(deck.viewed.length===words.length)emit('complete')
  deck.pos=deck.viewed.length===words.length?(deck.pos+1)%35:
    deck.pos===34?words.findIndex((_,i)=>!deck.viewed.includes(i)):deck.pos+1
}
</script>
<template>
  <div class="deck">
    <template v-if="version">
      <div class="line"><h3>言葉　{{deck.pos%7+1}} / 7</h3><small>{{deck.viewed.length}} / 35 語</small></div>
      <div class="line"><button v-for="i in 5" :key="i" :aria-label="'グループ '+i" :aria-pressed="group===i-1" @click="deck.pos=(i-1)*7">{{i}}</button></div>
    </template>
    <div class="line" v-else>
      <button :aria-pressed="filter==='stars'" @click="filter='stars';active=undefined">★ お気に入り</button>
      <button :aria-pressed="filter==='known'" @click="filter='known';active=undefined">✓ 覚えた</button>
    </div>
    <template v-if="current&&position!==undefined">
      <ReadingCard :text="current[0]" :kana="current[1]" :meaning="current[2]"/>
      <div class="line">
        <button :aria-pressed="marks.stars.includes(position)" @click="toggle(marks.stars,position)">{{marks.stars.includes(position)?'★ 保存済み':'☆ 保存'}}</button>
        <button :aria-pressed="marks.known.includes(position)" @click="toggle(marks.known,position)">✓ 覚えた</button>
      </div>
      <div v-if="version" class="line">
        <button :disabled="!deck.pos" @click="deck.pos--">← 前へ</button>
        <button class="primary" @click="next">{{deck.pos===34?'確認':deck.pos%7===6?'次の組':'次へ'}} →</button>
      </div>
    </template>
    <template v-if="!version">
      <div class="links" v-if="!marks[filter].length"><p>まだ登録がありません。</p><RouterLink to="/courses">レッスンを探す</RouterLink></div>
      <button class="entry" v-for="id in marks[filter]" :key="id" @click="active=id">{{words[id][0]}}　›</button>
    </template>
    <p v-else-if="deck.viewed.length===35" role="status">✓ 全35語を確認しました</p>
  </div>
</template>
<style scoped>
.deck{max-width:620px;margin:auto}
.line{display:flex;align-items:center;justify-content:space-between;gap:6px;margin:12px 0}
.line button,.entry{flex:1;background:#e3f0eb;color:#195a4c;padding:10px 4px;min-height:44px;font-size:14px}
.line button[aria-pressed=true],.line .primary{background:#116454;color:white}
button:disabled{opacity:.45}
.entry{width:100%;margin:4px 0;text-align:left;padding-left:18px;background:white}
</style>
