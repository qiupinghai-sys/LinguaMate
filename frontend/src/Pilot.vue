<script setup lang="ts">
import {computed,ref} from 'vue'
import {useRoute} from 'vue-router'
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
const example=computed(()=>units[progress.example])
const reveal=ref(false)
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
        <ReadingCard :text="unit[3]" :kana="unit[4]" :meaning="unit[5]"/>
        <div class="quiz">
          <button v-if="skills?.length&&points?.[index]" :disabled="busy" @click="$emit('start',{mode:'SHORT',pointCode:points[index].code,size:3})">この文法を練習 →</button>
          <h3>{{unit[6]}}</h3>
          <div class="row"><button v-for="opt in (index%2?unit.slice(7):unit.slice(7).reverse())" :key="opt" :disabled="selected===unit[7]" @click="choose(opt)">{{opt}}</button></div>
          <p role="status" v-if="selected">{{selected===unit[7]?'✓ 正解':'もう一度'}}</p>
          <RouterLink v-if="selected===unit[7]" class="cta" :to="to(next?String(next):undefined)">{{next?'次の文法':'学習メニュー'}} →</RouterLink>
        </div>
      </template>
      <template v-else-if="key==='listen'||key==='speak'">
        <h3>{{key==='listen'?'聞く':'話す'}}　{{progress.example+1}} / 6</h3>
        <div class="quiz">
          <p v-if="key==='speak'||reveal">{{example[3]}}</p>
          <Speaking :key="progress.example" :examples="[{japanese:example[3],chinese:example[5]}]"/>
          <button v-if="key==='listen'" @click="reveal=!reveal">{{reveal?'隠す':'文を見る'}}</button>
          <button @click="progress.example=(progress.example+1)%6;reveal=false">次の文 →</button>
        </div>
      </template>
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
</style>
