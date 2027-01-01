<script setup lang="ts">
import {computed,ref,watch,watchPostEffect} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import {remember,bookmark,type Lesson} from './study'
import type {Selection} from './exercise'
import {units,introductions} from './units'
import WordDeck from './WordDeck.vue'
import ReadingCard from './ReadingCard.vue'
import Scene from './Scene.vue'
import Speaking from './Speaking.vue'
import {prepareSound} from './practiceSound'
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
const requested=Number(route.query.lesson)-1
const current=ref(unit?index:units[requested]?requested:progress.example)
const example=computed(()=>units[current.value])
const requestedStage=Number(route.query.stage)
const stage=ref(current.value===1&&[2,3,4].includes(requestedStage)?requestedStage:1)
const dialogues=[
  {prompt:'週末、どこへ行きたいですか。',japanese:'公園へ行きたいです。',chinese:'我想去公园。',hiddenWords:['公園']},
  {prompt:'ちょっとお腹が空いた。何が食べたい？',japanese:'寿司が食べたいです。',chinese:'我想吃寿司。',hiddenWords:['寿司','食べ']},
  {prompt:'何を飲みたいですか。',japanese:'コーヒーを飲みたいです。',chinese:'我想喝咖啡。',hiddenWords:['コーヒー','飲み']},
  {prompt:'海で何をしたいですか。',japanese:'泳ぎたいです。',chinese:'我想游泳。',hiddenWords:['泳ぎ']}
]
const objectDrills=[
  {japanese:'パンを食べたいです。',chinese:'我想吃面包。'},
  {japanese:'水を飲みたいです。',chinese:'我想喝水。'},
  {japanese:'本を読みたいです。',chinese:'我想看书。'}
]
const destinations=[
  {japanese:'学校へ行きたいです。',chinese:'我想去学校。'},
  {japanese:'公園へ行きたいです。',chinese:'我想去公园。'},
  {japanese:'日本へ行きたいです。',chinese:'我想去日本。'}
]
const intro=computed(()=>introductions[current.value])
const page=ref(0)
const drills=computed(()=>{
  if(stage.value===4)return dialogues
  if(stage.value===3){
    const review=objectDrills.map(item=>({
      ...item,chinesePrompt:true,hiddenWords:item.japanese.replace(/たいです。$/,'').split('を')
    }))
    const ga={japanese:'水が飲みたいです。',chinese:'我想喝水。'}
    return [...objectDrills,...review,ga,{...ga,chinesePrompt:true,hiddenWords:['水','飲み']},
      {japanese:'寿司が食べたいです。',chinese:'我想吃寿司。',chinesePrompt:true,hideAll:true},
      {japanese:'コーヒーが飲みたいです。',chinese:'我想喝咖啡。',chinesePrompt:true,hideAll:true}
    ]
  }
  if(stage.value===2){
    const review=destinations.map(item=>({
      ...item,hiddenPrefix:item.japanese.split('へ')[0],chinesePrompt:true
    }))
    return [...destinations,...review,
      {japanese:'図書館へ行きたいです。',chinese:'我想去图书馆。',chinesePrompt:true,hideAll:true},
      {japanese:'スーパーへ行きたいです。',chinese:'我想去超市。',chinesePrompt:true,hideAll:true}
    ]
  }
  const first={japanese:example.value[3],chinese:example.value[5],hiddenPrefix:''}
  if(current.value!==1)return [first]
  const practice=[first,
    {japanese:'食べたい。',chinese:'想吃。',hiddenPrefix:''},
    {japanese:'行きたい。',chinese:'想去。',hiddenPrefix:'行き'}
  ]
  const review=practice.map(item=>({
    ...item,hiddenPrefix:item.japanese.replace(/たい。$/,''),chinesePrompt:true
  }))
  return [...practice,...review,
    {japanese:'飲みたい。',chinese:'想喝。',chinesePrompt:true,hideAll:true},
    {japanese:'寝たい。',chinese:'想睡。',chinesePrompt:true,hideAll:true}
  ]
})
const gaPage=2+objectDrills.length*2
const gaSection=computed(()=>stage.value===3&&page.value>=gaPage)
const introCount=computed(()=>stage.value===4?0:2)
const explanation=computed(()=>page.value<introCount.value||(gaSection.value&&page.value===gaPage))
const drillIndex=computed(()=>page.value-introCount.value-Number(gaSection.value))
const stepCount=computed(()=>introCount.value+drills.value.length+Number(stage.value===3))
const studioTitle=computed(()=>{
  if(stage.value===4)return '对话练习 · '+(page.value+1)+' / '+dialogues.length
  const drill=drills.value[drillIndex.value]
  if(drill&&'hideAll' in drill&&drill.hideAll)return '听中文，说日语'
  if(gaSection.value)return '＿が＿たいです'
  if(stage.value===3)return '＿を＿たいです'
  return stage.value===2?'〜へ行きたいです':example.value[0]
})
const hasNextStage=computed(()=>current.value===1&&stage.value<4)
const passed=ref(false)
watch([current,open,page],()=>{passed.value=false})
const paused=ref(false)
const particleHelp=ref<HTMLDialogElement|null>(null)
const helpOpen=ref(false)
const timerPaused=computed(()=>paused.value||helpOpen.value)
function showParticleHelp(){
  particleHelp.value?.showModal()
  helpOpen.value=true
}
const duration=5000
let remaining=duration
watch([current,open],()=>{
  stage.value=1
  page.value=0
  paused.value=false
  remaining=duration
})
watch(page,()=>{
  paused.value=false
  remaining=duration
})
watchPostEffect(cleanup=>{
  if(!studio.value||!explanation.value||timerPaused.value)return
  const nextPage=page.value+1
  const start=performance.now()
  const timer=window.setTimeout(()=>page.value=nextPage,remaining)
  cleanup(()=>{
    clearTimeout(timer)
    if(timerPaused.value)remaining=Math.max(0,remaining-(performance.now()-start))
  })
})
const attempt=ref(0)
const finished=ref(false)
let advanceRemaining=duration
function afterReplay(correct:boolean){
  advanceRemaining=correct?1000:5000
  finished.value=true
}
watch([current,open,page,attempt],()=>{
  finished.value=false
  paused.value=false
  advanceRemaining=duration
})
watchPostEffect(cleanup=>{
  if(!studio.value||!finished.value||paused.value||(!hasNextStage.value&&page.value+1>=stepCount.value))return
  const start=performance.now()
  const timer=window.setTimeout(()=>move(1),advanceRemaining)
  cleanup(()=>{
    window.clearTimeout(timer)
    if(paused.value)advanceRemaining=Math.max(0,advanceRemaining-(performance.now()-start))
  })
})
function move(step:number){
  if(step===1&&hasNextStage.value&&page.value===stepCount.value-1){
    stage.value++
    page.value=0
    return
  }
  if(step===-1&&stage.value>1){
    if(page.value>0)page.value--
    else{
      stage.value--
      page.value=stepCount.value-1
    }
    return
  }
  if(page.value+step>=introCount.value&&page.value+step<stepCount.value){
    page.value+=step
    return
  }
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
          <button class="launch" @click="prepareSound();stop();current=index;open=true">跟读练习 →</button>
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
        <dialog class="studio" ref="studio" aria-label="跟读练习" @click.capture="prepareSound" @cancel.prevent="closeStudio">
          <div class="top">
            <button aria-label="关闭" @click="closeStudio">×</button>
            <strong>{{studioTitle}}</strong>
            <small>{{current+1}} / {{units.length}}</small>
          </div>
          <div class="steps" role="group" :aria-label="`第 ${stage} 阶段，共 4 阶段`">
            <i v-for="n in 4" :key="n" :class="{filled:n<stage}">
              <span v-if="n===stage" :key="current+'-'+page" :class="{timed:explanation,paused:timerPaused}"
                :style="{'--start':page/stepCount,'--end':(page+1)/stepCount,transform:`scaleX(${(page+Number(passed))/stepCount})`}"/>
            </i>
          </div>
          <div class="center">
            <div v-if="explanation" class="sheet intro" aria-live="polite">
              <template v-if="gaSection">
                <button class="particle-question" aria-label="查看を和が的区别" aria-haspopup="dialog" @click="showParticleHelp">?</button>
                <dialog ref="particleHelp" class="particle-help" aria-labelledby="particle-title" @close="helpOpen=false">
                  <h3 id="particle-title">「を」和「が」怎么选？</h3>
                  <p><b>水を飲みたいです。</b><br>「を」标出动作的对象，平常说“我想喝水”就可以这样说。</p>
                  <p><b>水が飲みたいです。</b><br>「が」可以突出想喝的东西。比如别人问“想喝茶还是水？”，你可以这样回答。</p>
                  <p>这里两种说法都自然。去掉「たい」，说“我喝水”时，一般用「水を飲みます」。</p>
                  <button autofocus @click="particleHelp?.close()">知道了</button>
                </dialog>
                <strong class="formula" lang="ja">水<em>を</em>飲みたいです。<br>水<em>が</em>飲みたいです。</strong>
                <p>这里的「を」也可以换成「が」。<br>两句都表示“我想喝水”。</p>
              </template>
              <template v-else-if="stage===3&&page===0">
                <strong lang="ja">＿を＿たいです。</strong>
                <p>用来表达自己想吃什么、喝什么或做什么。</p>
              </template>
              <template v-else-if="stage===3">
                <small>接续方法</small>
                <strong class="formula">名词 + <em>を</em> + 动词词干 + <em>たいです</em></strong>
                <p>去掉动词的「ます」，再加「たいです」。</p>
                <p lang="ja">食べます → 食べたいです</p>
              </template>
              <template v-else-if="stage===2&&page===0">
                <strong lang="ja">＿へ行きたいです。</strong>
                <p>用来表达自己想去某个地方。</p>
              </template>
              <template v-else-if="stage===2">
                <small>接续方法</small>
                <strong class="formula">地点 + <em lang="ja">へ行きたいです</em></strong>
                <p>「へ」表示方向，读作「え」。</p>
              </template>
              <template v-else-if="page===0">
                <strong lang="ja">{{intro[0]}}</strong>
                <p>{{intro[1]}}</p>
              </template>
              <template v-else>
                <small>接续方法</small>
                <strong class="formula" lang="ja">{{intro[3]}} → {{intro[3].replace(/ます$/,'')}}<em>{{intro[4]}}</em></strong>
                <p>{{intro[2]}}</p>
              </template>
            </div>
            <div v-else class="sheet">
              <Speaking :key="current+'-'+page+'-'+attempt" studio :paused="paused" :examples="[drills[drillIndex]]" @passed="passed=true" @replayed="afterReplay"/>
              <button class="restart" @click="passed=false;attempt++">↻　重新开始</button>
            </div>
          </div>
          <div v-if="explanation" class="bottom paging">
            <button aria-label="上一页" :disabled="page===0&&stage===1" @click="page===0?move(-1):page--">‹</button>
            <button class="toggle" :aria-label="paused?'继续':'暂停'" @click="paused=!paused">{{paused?'▶':'Ⅱ'}}</button>
            <button aria-label="下一页" @click="page++">›</button>
          </div>
          <div v-else class="bottom paging">
            <button aria-label="上一句" @click="move(-1)">‹</button>
            <button class="toggle" :aria-label="paused?'继续':'暂停'" @click="paused=!paused">{{paused?'▶':'Ⅱ'}}</button>
            <button aria-label="下一句" @click="move(1)">›</button>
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
.center{flex:1 0 auto;padding:16px 0 32px}
.sheet{width:100%;box-sizing:border-box;text-align:center;background:white;border:1px solid #e6e9f0;border-radius:32px;padding:18px 20px 22px;box-shadow:0 6px 24px #1b326315,0 2px 5px #21356812}
.sheet:has(.live){box-shadow:0 10px 24px #2453ef30}
.sheet:has(.pass){box-shadow:0 10px 24px #0aa68030}
.sheet:has(.miss){box-shadow:0 10px 24px #df6d4230}
.studio .restart{background:#f1f2f5;border:0;padding:0 18px;box-shadow:none;font-size:15px;margin-top:14px}
.bottom{justify-content:center;gap:22px}
.bottom button:last-child{color:#2453ef;font-weight:650;padding:0 24px;min-height:54px}
.steps i{overflow:hidden}
.steps i.filled{background:#2453ef}
.steps span{display:block;height:100%;background:#2453ef;transform-origin:left;transition:transform .2s}
.timed{animation:fillStep 5s linear both}
.timed.paused{animation-play-state:paused}
@keyframes fillStep{from{transform:scaleX(var(--start))}to{transform:scaleX(var(--end))}}
.intro{min-height:clamp(270px,41dvh,430px);display:flex;flex-direction:column;align-items:center;justify-content:center;gap:14px}
.intro strong{font-size:clamp(26px,7.5vw,38px);line-height:1.45;color:#111827;text-wrap:balance}
.intro .formula{font-size:clamp(20px,5.6vw,28px)}
.intro{position:relative}
.intro .particle-question{position:absolute;top:8px;right:10px;width:44px;height:44px;padding:0;background:transparent;color:#2453ef;font-size:0}
.particle-question::before{content:'?';display:inline-block;border:1px solid;border-radius:50%;width:24px;line-height:24px;font-size:17px}
.particle-help{margin:auto;border:0;border-radius:24px;padding:24px;width:min(400px,90vw);box-sizing:border-box;color:#111827;background:white}
.particle-help::backdrop{background:#13214466}
.particle-help h3{margin:0;font-size:19px}
.intro .particle-help p{margin:16px 0;text-align:left;text-wrap:pretty;font-size:15px}
.particle-help b{color:#2453ef}
.particle-help button{width:100%;background:#2453ef;color:white;border-radius:24px}
.intro em,.intro small{color:#2453ef;font-style:normal;font-weight:700}
.intro p{margin:0;font-size:16px;line-height:1.7;color:#424959;text-wrap:balance}
.paging button:first-child,.paging button:last-child{width:60px;min-height:60px;padding:0;color:#222b3d;font-size:32px}
.paging button:disabled{visibility:hidden}
.paging .toggle{width:78px;height:78px;background:#2453ef;color:white;font-size:26px;border:0}
</style>
