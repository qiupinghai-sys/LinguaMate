<script setup lang="ts">
import {computed,ref,watchPostEffect} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {remember,bookmark,type Lesson} from './study'
import type {Selection} from './exercise'
import {units} from './units'
import WordDeck from './WordDeck.vue'
import ReadingCard from './ReadingCard.vue'
import Scene from './Scene.vue'
import Speaking from './Speaking.vue'
const props=defineProps<{course:Lesson,active:boolean,busy:boolean,skills?:string[],points?:{code:string,title:string}[],examSize?:number}>()
defineEmits<{start:[selection?:Selection]}>()
const labels:Record<string,string>={GRAMMAR:'文法',READING:'読解',WRITING:'作文'}
const route=useRoute()
const key=String(route.query.unit||'')
const index=Number(key)-1
const unit=units[index]
const last=bookmark()
const progress=remember('pilot:'+props.course.versionId,{seen:[] as string[],done:[] as string[],recent:'',example:0})
const valid=unit||['listen','speak','scene','words'].includes(key)
const to=(unit?:string)=>({path:route.path,query:{...route.query,unit}})
const status=(n:string)=>progress.done.includes(n)?'✓ 完了':progress.seen.includes(n)?'学習中':'未学習'
const next=computed(()=>units.findIndex((_,i)=>!progress.done.includes(String(i+1)))+1)
if(valid){
  if(!progress.seen.includes(key))progress.seen.push(key)
  progress.recent=key
  Object.assign(last,{path:route.fullPath,version:props.course.versionId,time:Date.now(),title:'第13課　'+(unit?.[0]??({listen:'聞く',speak:'話す',scene:'場面会話',words:'言葉'} as Record<string,string>)[key])})
}
const selected=ref('')
function complete(){
  if(!progress.done.includes(key))progress.done.push(key)
  progress.recent=''
  if(next.value)Object.assign(last,{path:route.path+'?unit='+next.value,title:'第13課　'+units[next.value-1][0],time:Date.now()})
  else last.path=''
}
function choose(option:string){
  selected.value=option
  if(option===unit[7])complete()
}
const open=ref(false)
const router=useRouter()
const studio=ref<HTMLDialogElement>()
watchPostEffect(()=>studio.value?.showModal())
function closeStudio(){
  if(unit)open.value=false
  else void router.push(to())
}
const current=ref(unit?index:progress.example)
const example=computed(()=>units[current.value])
const attempt=ref(0)
function move(step:number){
  current.value=(current.value+step+units.length)%units.length
  if(!unit)progress.example=current.value
}
</script>
<template>
  <div class="pilot">
    <template v-if="!valid">
      <div class="banner">
        <small>初級Ⅰ　 /　 第13課</small>
        <h2>週末の予定</h2>
        <div class="meter"><i v-for="(_,i) in units" :key="i" :class="{filled:progress.done.includes(String(i+1))}"></i></div>
        <div class="row"><span>{{progress.done.filter(k=>Number(k)>0).length}} / 6　文法</span>
          <RouterLink class="cta" :to="to(progress.recent||String(next||1))">{{progress.recent||next>1?'続きから':next?'はじめる':'もう一度'}} →</RouterLink></div>
      </div>
      <div class="links"><RouterLink :to="to('words')">言葉　35語 <small>{{status('words')}}</small></RouterLink></div>
      <h3>基本の文法</h3>
      <div class="links">
        <template v-for="(u,i) in units" :key="i">
          <h3 v-if="i===3">ほかの表現</h3>
          <RouterLink :to="to(String(i+1))"><b>{{i+1}}</b>{{u[0]}}<small>{{status(String(i+1))}}</small></RouterLink>
        </template>
      </div>
      <div class="links"><RouterLink v-for="(label,k) in {listen:'聞く',speak:'話す',scene:'場面会話'}" :key="k" :to="to(k)">{{label}}</RouterLink></div>
      <div class="drills">
        <button v-if="skills" :disabled="busy" @click="$emit('start',{mode:'SHORT',size:5})">ミニ練習　最大5問</button>
        <button v-for="skill in skills" :key="skill" :disabled="busy" @click="$emit('start',{mode:'SKILL',skill,size:5})">{{labels[skill]}}トレーニング</button>
        <template v-if="skills?.length">
          <button :disabled="busy||(examSize??0)<10" @click="$emit('start',{mode:'TEST'})">総合テスト　10問</button>
          <small v-if="(examSize??0)<10">テスト問題が不足しています（{{examSize}} / 10）</small>
        </template>
        <button v-else :disabled="busy" @click="$emit('start')">{{active?'練習を続ける':'レッスン練習'}} →</button>
      </div>
    </template>
    <template v-else>
      <RouterLink class="return" :to="to()">← 第13課　週末の予定</RouterLink>
      <Scene v-if="key==='scene'" :version="course.versionId" :title="course.title"/>
      <WordDeck v-else-if="key==='words'" :version="course.versionId" @complete="complete"/>
      <template v-else-if="unit">
        <div class="banner"><small>文法　{{key}} / 6</small><h2>{{unit[0]}}</h2><p>{{unit[1].replace(/ます$/,'')}}<del v-if="unit[1].endsWith('ます')">ます</del> → {{unit[1].replace(/ます$/,'')}}<mark>{{unit[2]}}</mark></p></div>
        <ReadingCard :text="unit[3]" :kana="unit[4]" :meaning="unit[5]" v-slot="{stop}">
          <button class="launch" @click="stop();current=index;open=true">跟读练习 →</button>
        </ReadingCard>
        <div class="quiz">
          <button v-if="skills?.length&&points?.[index]" :disabled="busy" @click="$emit('start',{mode:'SHORT',pointCode:points[index].code,size:3})">この文法を練習 →</button>
          <h3>{{unit[6]}}</h3>
          <div class="row"><button v-for="opt in (index%2?unit.slice(7):unit.slice(7).reverse())" :key="opt" :disabled="selected===unit[7]" @click="choose(opt)">{{opt}}</button></div>
          <p role="status" v-if="selected">{{selected===unit[7]?'✓ 正解':'もう一度'}}</p>
          <RouterLink v-if="selected===unit[7]" class="cta" :to="to(next?String(next):undefined)">{{next?'次の文法':'学習メニュー'}} →</RouterLink>
        </div>
      </template>
      <Teleport to="body" v-if="open||key==='listen'||key==='speak'">
        <dialog class="studio" ref="studio" aria-label="跟读练习" @cancel.prevent="closeStudio">
          <div class="top">
            <button aria-label="关闭" @click="closeStudio">×</button>
            <strong>{{example[0]}}</strong>
            <small>{{current+1}} / {{units.length}}</small>
          </div>
          <div class="steps"><i v-for="(_,i) in units" :key="i" :class="{blue:i<=current}"/></div>
          <div class="center">
            <div class="sheet">
              <Speaking :key="current+'-'+attempt" studio :examples="[{japanese:example[3],chinese:example[5]}]"/>
              <button class="restart" @click="attempt++">↻　重新开始</button>
            </div>
          </div>
          <div class="bottom">
            <button aria-label="上一句" @click="move(-1)">‹</button>
            <button aria-label="下一句" @click="move(1)">下一句 →</button>
          </div>
        </dialog>
      </Teleport>
    </template>
  </div>
</template>
<style scoped>
.pilot{max-width:680px;margin:8px auto}
.banner,.quiz{border-radius:22px;padding:clamp(18px,4vw,30px);background:linear-gradient(125deg,#d5eee4,#f5f5df)}
.quiz{background:white;border:1px solid #dae8e2;margin-top:16px}
.banner h2{font-size:26px;margin:4px 0 12px}
.row,.meter{display:flex;align-items:center;justify-content:space-between;gap:6px;margin-top:12px}
.meter i{flex:1;height:6px;border-radius:8px;background:#fff}
.meter .filled{background:#116454}
.links a{gap:10px;padding:13px;font-size:15px}
.links b{color:#699287}
.links small{margin-left:auto;white-space:nowrap}
h3{font-size:17px}
.return{display:inline-flex;align-items:center;min-height:44px}
.quiz button{flex:1;margin:6px 3px;padding:11px 17px}
.quiz p{margin:12px 0}
mark{background:#ffe1ab;color:#663909;border-radius:6px;padding:2px 4px;font-weight:bold}
del{color:#865a47}
.drills{display:grid;gap:10px}
button:disabled{opacity:.55}
.readingCard .launch{background:#2453ef;color:white;margin-left:10px;font-weight:650;padding:10px 18px;border-radius:14px}
.studio{position:fixed;inset:0;margin:0;box-sizing:border-box;width:100%;height:100%;max-width:none;max-height:none;border:0;background:#f4f5fa;color:#171e2e;padding: max(18px,env(safe-area-inset-top)) 20px max(24px,env(safe-area-inset-bottom));overflow:auto;overscroll-behavior:contain}
.studio[open]{display:flex;flex-direction:column;align-items:center}
.top,.steps,.center,.bottom{width:min(100%,520px);display:flex;align-items:center;justify-content:space-between}
.top strong{font-size:18px}
.top small{font-variant-numeric:tabular-nums;font-size:14px}
.studio button{background:white;color:#202639;padding:0;min-height:46px;border-radius:40px;box-shadow:0 2px 8px #243a6712;border:1px solid #dee2ec}
.top button,.bottom button:first-child{width:46px;font-size:30px;line-height:1}
.steps{gap:5px;margin:16px 0}
.steps i{height:8px;background:#d6dce7;border-radius:9px;flex:1}
.steps .blue{background:#2453ef}
.center{flex:1 0 auto;padding:16px 0 32px}
.sheet{width:100%;box-sizing:border-box;text-align:center;background:white;border:1px solid #e6e9f0;border-radius:32px;padding:18px 20px 22px;box-shadow:0 6px 24px #1b326315,0 2px 5px #21356812}
.sheet:has(.live){box-shadow:0 10px 24px #2453ef30}
.sheet:has(.pass){box-shadow:0 10px 24px #0aa68030}
.sheet:has(.miss){box-shadow:0 10px 24px #df6d4230}
.studio .restart{background:#f1f2f5;border:0;padding:0 18px;box-shadow:none;font-size:15px;margin-top:14px}
.bottom{justify-content:center;gap:22px}
.bottom button:last-child{color:#2453ef;font-weight:650;padding:0 24px;min-height:54px}
</style>
