<script setup lang="ts">
import {onBeforeUnmount,ref} from 'vue'
import {reading,compareReading,prepareReadings} from './readings'

import {capture} from './capture'
import {prepareSound} from './practiceSound'

type Recognition={
  onstart:()=>void
  onaudiostart:()=>void
  onsoundstart:()=>void
  onspeechstart:()=>void
  onspeechend:()=>void
  interimResults:boolean
  maxAlternatives:number
  continuous:boolean
  lang:string
  start():void
  stop():void
  abort():void
  onresult:(event:{results:ArrayLike<ArrayLike<{transcript:string}>&{isFinal?:boolean}>})=>void
  onerror:(event:{error:string})=>void
  onend:()=>void
}
type SpeechWindow=Window & {SpeechRecognition?:new()=>Recognition,webkitSpeechRecognition?:new()=>Recognition}
const browser=window as SpeechWindow
const Recognizer=browser.SpeechRecognition??browser.webkitSpeechRecognition
const synth=window.speechSynthesis
const secure=window.isSecureContext
const dictionary=ref<'loading'|'ready'|'failed'>('loading')
async function loadDictionary(){
  dictionary.value='loading'
  try{
    await prepareReadings(import.meta.env.BASE_URL+'kuromoji/')
    dictionary.value='ready'
  }catch{
    dictionary.value='failed'
  }
}
if(secure&&Recognizer)void loadDictionary()
const props=defineProps<{examples:{japanese:string,chinese:string}[]}>()
const rows=ref(props.examples.map(ex=>({...ex,heard:'',played:false,message:'',diff:undefined as ReturnType<typeof compareReading>|undefined,url:'',turn:0})))
const emit=defineEmits<{passed:[],incorrect:[]}>()
const playing=ref(-1),listening=ref(-1)
let speech:SpeechSynthesisUtterance|undefined, mic:Recognition|undefined
let endReading=()=>{}
let autoStop:number|undefined,watchdog:number|undefined
let timeout:number|undefined, input:ReturnType<typeof capture>|undefined
const phase=ref<'preparing'|'ready'|'waiting'>('preparing')
const volume=ref(0),meter=ref(false),recording=ref(false)
const players=ref<HTMLAudioElement[]>([])
function pauseReplay(except?:EventTarget|null){
  for(const player of players.value)if(player!==except)player.pause()
}
function release(){
  window.clearTimeout(watchdog)
  watchdog=undefined
  window.clearTimeout(autoStop)
  endReading=()=>{}
  window.clearTimeout(timeout)
  input?.stop()
  input=undefined
  mic=undefined
  listening.value=-1
  meter.value=recording.value=false
  volume.value=0
}

function stopAudio(){
  if(!speech)return
  speech=undefined
  playing.value=-1
  synth.cancel()
}
function play(i:number){
  if(playing.value===i)return stopAudio()
  stopAudio()
  pauseReplay()
  const row=rows.value[i]
  if(!row.heard)row.message=''
  const utterance=new SpeechSynthesisUtterance(row.japanese)
  utterance.lang='ja-JP'
  utterance.rate=0.85
  utterance.voice=synth.getVoices().find(v=>/^ja([-_]|$)/i.test(v.lang))??null
  speech=utterance
  playing.value=i
  function finish(error=false){
    if(speech!==utterance)return
    speech=undefined
    playing.value=-1
    if(error)row.message='再生できません。日本語音声の設定をご確認ください。'
    else row.played=true
  }
  utterance.onend=()=>finish()
  utterance.onerror=()=>finish(true)
  try{synth.speak(utterance)}catch{finish(true)}
}
async function listen(i:number){
  if(!Recognizer||!rows.value[i].played||dictionary.value!=='ready')return
  prepareSound()
  if(mic){
    const active=mic
    if(phase.value==='preparing'){
      rows.value[i].turn++
      release()
      active.abort()
    }else if(phase.value==='ready'){
      endReading()
    }
    return
  }
  pauseReplay()
  const row=rows.value[i]
  row.diff=undefined
  row.message=row.heard=''
  if(row.url)URL.revokeObjectURL(row.url)
  row.url=''
  const turn=++row.turn
  phase.value='preparing'
  const session=new Recognizer()
  session.lang='ja-JP'
  session.continuous=true
  session.interimResults=true
  session.maxAlternatives=3
  mic=session
  listening.value=i
  function finish(message:string){
    if(session!==mic)return
    release()
    row.message=message
  }
  let detected=false
  function diagnosis(){
    if(phase.value==='preparing')return '音声認識を準備できません。通信環境と日本語対応をご確認ください。'
    if(!detected&&input?.silent())return '音量が小さすぎます。ミュートと入力設定をご確認ください。'
    return detected||lastVoice?'音声を文字にできませんでした。採点対象外です。録音を確認するか再試行してください。':'認識できません。マイクと通信環境をご確認ください。'
  }
  let completed='',segment='',rapidEnds=0,started=Date.now()
  let lastVoice=0,voiceFrames=0
  let interim=false,emptyEnds=0
  function watchForText(){
    if(watchdog!==undefined||completed||segment)return
    watchdog=window.setTimeout(()=>{
      if(mic===session&&phase.value==='ready'&&!completed&&!segment)endReading()
    },8000)
  }
  function scheduleEnd(){
    if(mic!==session||phase.value!=='ready')return
    window.clearTimeout(autoStop)
    const text=reading(completed+segment)
    const target=reading(row.japanese)
    // A matching sentence ending is useful even when an earlier word was wrong.
    const atEnd=text.endsWith(target.slice(-3))&&text.length>=target.length*0.6
    const delay=text===target?250:atEnd?500:target.startsWith(text)||text.length<target.length*0.7?2400:1200
    const scheduled=Date.now()
    autoStop=window.setTimeout(function check(){
      if(mic!==session||phase.value!=='ready')return
      const remaining=lastVoice+delay-Date.now()
      if(text!==target&&remaining>0&&Date.now()-scheduled<delay+1200)
        autoStop=window.setTimeout(check,Math.min(remaining,250))
      else endReading()
    },delay)
  }
  function grade(){
    if(mic!==session)return
    const text=(completed+segment).trim()
    if(!text)return finish(diagnosis())
    if(interim&&reading(text)!==reading(row.japanese))
      return finish('認識結果が確定しませんでした。採点対象外です。もう一度お試しください。')
    row.heard=text
    const match=reading(text)===reading(row.japanese)
    if(match){
      finish('')
      emit('passed')
      return
    }
    row.diff=compareReading(row.japanese,text)
    finish('不正解')
    emit('incorrect')
  }
  endReading=()=>{
    if(mic!==session||phase.value!=='ready')return
    phase.value='waiting'
    window.clearTimeout(autoStop)
    window.clearTimeout(timeout)
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      grade()
      session.abort()
    },interim?2500:segment||completed?1200:2000)
    session.stop()
  }
  function ready(){
    if(mic!==session||phase.value!=='preparing')return
    phase.value='ready'
    window.clearTimeout(timeout)
    started=Date.now()
    timeout=window.setTimeout(endReading,90000)
  }
  session.onaudiostart=ready
  session.onstart=ready
  session.onsoundstart=()=>{detected=true}
  session.onspeechstart=()=>{
    if(mic===session){
      window.clearTimeout(autoStop)
      watchForText()
    }
  }
  session.onspeechend=scheduleEnd
  session.onresult=e=>{
    if(session!==mic)return
    // Each event contains the full result list for this recognition session.
    const results=Array.from(e.results)
    interim=results.some(result=>result.isFinal===false)
    const target=reading(row.japanese)
    let candidates=['']
    for(const result of results){
      const alternatives=Array.from(result,a=>a.transcript)
      candidates=candidates.flatMap(prefix=>alternatives.map(t=>prefix+t))
        .filter(t=>target.startsWith(reading(completed+t))).slice(0,12)
    }
    segment=candidates.find(t=>reading(completed+t)===target)
      ??results.map(result=>result[0]?.transcript??'').join('')
    if(segment)emptyEnds=0
    scheduleEnd()
  }
  session.onerror=e=>{
    if(session!==mic)return
    if(e.error==='no-speech'&&phase.value!=='preparing'){
      if(completed||segment)return grade()
      return finish(diagnosis())
    }
    const tips:Record<string,string>={
      'not-allowed':'マイクの使用を許可してください。',
      'service-not-allowed':'音声認識が許可されていません。iPhoneではSafariで開いてください。',
      'audio-capture':'マイクの接続をご確認ください。',
      'no-speech':diagnosis(),
      'language-not-supported':'日本語に対応したブラウザをお使いください。',
      'network':'通信環境を確認して再試行してください。'
    }
    finish(tips[e.error]??'日本語音声認識への対応をご確認ください。')
  }
  session.onend=()=>{
    if(mic!==session)return
    if(phase.value==='waiting')return grade()
    if(phase.value==='preparing')return finish(diagnosis())
    if(reading(completed+segment)===reading(row.japanese))return grade()
    if(!segment&&++emptyEnds>=2)return completed?grade():finish(diagnosis())
    if(interim)return grade()
    // Some browsers end even continuous recognition after a pause.
    completed+=segment
    segment=''
    rapidEnds=Date.now()-started<1000?rapidEnds+1:0
    if(rapidEnds>=3)return finish('認識が中断されました。通信環境をご確認ください。')
    started=Date.now()
    try{session.start()}catch{finish('認識が中断されました。もう一度話してください。')}
  }
  try{
    const stream=await navigator.mediaDevices.getUserMedia({audio:true})
    if(session!==mic){
      stream.getTracks().forEach(track=>track.stop())
      return
    }
    input=capture(stream,value=>{
      volume.value=value
      if(phase.value!=='ready')return
      if(value<8){voiceFrames=0;return}
      if(++voiceFrames>=3){
        lastVoice=Date.now()
        if(voiceFrames===3)watchForText()
      }
    },url=>{
      if(row.turn===turn)row.url=url
      else URL.revokeObjectURL(url)
    })
    meter.value=input.meter
    recording.value=input.recording
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      finish('接続がタイムアウトしました。通信環境をご確認ください。')
      session.abort()
    },10000)
    session.start()
  }catch(error){
    const name=error instanceof Error?error.name:''
    finish(name==='NotAllowedError'?'端末とサイトでマイクの使用を許可してください。':
      name==='NotFoundError'?'マイクを接続してください。':
      name==='NotReadableError'?'別のアプリがマイクを使用していないか確認してください。':'マイクとブラウザの設定をご確認ください。')
  }
}
onBeforeUnmount(()=>{
  stopAudio()
  pauseReplay()
  for(const row of rows.value){
    row.turn++
    if(row.url)URL.revokeObjectURL(row.url)
  }
  const active=mic
  release()
  active?.abort()
})
</script>
<template>
  <div v-if="rows.length" class="speaking">
    <details class="help">
      <summary aria-label="使い方と音声の取り扱い">ⓘ</summary>
      お手本を聞いて、同じ文を話しましょう。何度でも聞けます。音声がブラウザの認識サービスに送信される場合があります。録音は録り直すかページを離れると消えます。
    </details>
    <small v-if="!synth">音声を再生できません。</small>
    <small v-else-if="!secure">HTTPSで開いてください。</small>
    <small v-else-if="!Recognizer">音声認識に未対応です。iPhoneではSafariで開いてください。</small>
    <small v-else-if="dictionary==='loading'" role="status">読み方の辞書を読み込んでいます…</small>
    <small v-else-if="dictionary==='failed'" role="alert">辞書を読み込めませんでした。<button @click="loadDictionary">再試行</button></small>
    <div v-for="(row,i) in rows" :key="i" class="sentence">

      <div class="wave" aria-hidden="true" :class="{active:playing===i||listening===i}">
        <i v-for="(h,n) in [6,12,20,12,26,40,20,34,52,64,38,22,42,30,16,26,16,10,6]" :key="n" :style="{height:h+'px',animationDelay:(n%5)*-0.13+'s'}"></i>
      </div>
      <h3>{{listening===i?(phase==='ready'?'話してください':phase==='waiting'?'認識中…':'準備中…'):playing===i?'再生中…':row.played&&Recognizer&&secure?'まねして話そう':'聞いてみよう'}}</h3>
      <div class="controls">
        <button :class="{secondary:row.played&&playing!==i&&Recognizer&&secure}" :disabled="!synth||listening>=0" @click="play(i)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path v-if="playing===i" d="M6 6h12v12H6z"/><path v-else d="M3 9h4l5-4v14l-5-4H3z M16 9q3 3 0 6 M19 6q6 6 0 12"/></svg>
          {{playing===i?'停止':row.played?'もう一度':'聞く'}}
        </button>
        <button :class="{recording:listening===i}" :disabled="dictionary!=='ready'||!row.played||!Recognizer||!secure||playing>=0||phase==='waiting'&&listening===i||(listening>=0&&listening!==i)" @click="listen(i)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 11a7 7 0 0 0 14 0 M12 18v4"/></svg>
          {{listening===i?(phase==='preparing'?'取消':phase==='waiting'?'認識中':'終了'):'話す'}}
        </button>
      </div>
      <label v-if="listening===i&&meter">マイク音量 <progress max="100" :value="volume"/></label>
      <div v-if="row.url&&listening<0&&playing<0">
        <small>録音を聞く</small>
        <audio ref="players" controls :src="row.url" @play="pauseReplay($event.target)" aria-label="録音を聞く"/>
      </div>
      <div role="status">
        <template v-if="listening===i">
          <small v-if="phase==='preparing'">マイクを許可してください。</small>
          <small v-if="phase==='ready'">自動停止・最長90秒</small>
          <small v-if="phase==='ready'&&!recording">録音の再生に対応していません。</small>
        </template>
        <b v-if="row.message" :class="{warn:!row.heard||row.diff}">{{row.message}}</b>
        <template v-if="row.diff">
          <p>正解　<strong lang="ja">{{row.japanese}}</strong></p>
          <p>{{row.chinese}}</p>
        </template>
        <p v-if="row.heard">あなたの発話　<span lang="ja">{{row.heard}}</span></p>
        <div v-if="row.diff" class="comparison">
          <b>読みの一致率 {{row.diff.similarity}}%</b>
          <div class="alignment">
            <span>お手本<br>認識</span>
            <span v-for="(pair,n) in row.diff.pairs" :key="n" lang="ja"
              :class="{difference:pair.kind}" :title="pair.kind">{{pair.target}}<br>{{pair.actual}}</span>
          </div>
          <small>赤は読みの違いです。認識欄の「·」は読み飛ばし、お手本欄の「·」は余分な音です。</small>
        </div>
      </div>
    </div>
  </div>
</template>
<style scoped>
.speaking{position:relative;text-align:center;color:#506e65}
.help{font-size:13px;text-align:left}
.help summary{position:absolute;top:-36px;right:-10px;display:grid;place-items:center;width:44px;height:44px;font-size:21px;cursor:pointer;list-style:none}
summary::-webkit-details-marker{display:none}
.help[open]{background:#f4f8f6;padding:12px;border-radius:12px;margin-top:6px}
.wave{display:flex;align-items:center;justify-content:center;gap:4px;height:98px;margin-top:8px;background:radial-gradient(ellipse closest-side,#e1f6ee,transparent)}
.wave i{background:#38a18a;width:4px;border-radius:6px}
.wave i:nth-child(3n){background:#127460}
@media(prefers-reduced-motion:no-preference){
  .active i{animation:pulse .7s ease-in-out infinite alternate}
  @keyframes pulse{from{transform:scaleY(.32)}to{transform:scaleY(1.2)}}
}
h3{color:#163e36;font-size:19px;margin:2px 0 20px}
.controls{display:grid;grid-template-columns:1fr 1fr;gap:10px;margin:0 auto 12px;max-width:420px}
.controls button{display:flex;align-items:center;justify-content:center;gap:6px;border-radius:16px;min-height:56px;padding:8px 2px;font-weight:650}
svg{width:21px;height:21px;fill:none;stroke:currentColor;stroke-width:1.9;stroke-linecap:round;stroke-linejoin:round}
.secondary,button:disabled{background:#eaf5f0;color:#116454}
button:disabled{background:#f2f5f4;color:#718981;cursor:default}
.recording{background:#b63f43}
b{color:#116454}
small{display:block;margin-top:4px}
strong{font-size:19px}
.warn{display:block;font-weight:500;font-size:14px;background:#fff6eb;border-radius:12px;padding:10px}
label{display:flex;align-items:center;gap:12px;font-size:14px}
progress{accent-color:#116454;flex:1;min-width:0;height:16px}
audio{width:100%;max-width:360px;height:40px;margin:6px 0}
.comparison{background:white;border-radius:12px;padding:12px;margin:10px 0}
.alignment{display:flex;overflow-x:auto;font-size:18px;line-height:1.85;margin-top:6px}
.alignment span{flex:none;text-align:center;width:1.12em}
.alignment span:first-child{width:auto;padding-right:10px;font-size:14px;line-height:33.3px;color:#506e65;position:sticky;left:0;background:white}
.difference{color:#b21826;background:#ffe6e5;font-weight:700;text-decoration:underline}
.warn{color:#914c20}
</style>
