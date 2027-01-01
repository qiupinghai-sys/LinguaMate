<script setup lang="ts">
import {onBeforeUnmount,onMounted,watch,computed,ref} from 'vue'
import {reading,prepareReadings,displayProgress,lockReading,readingComplete} from './readings'

import {capture} from './capture'
import {prepareSound,playCue} from './practiceSound'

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
const singleMic=/iPhone|iPad|iPod/.test(navigator.userAgent)||
  (navigator.platform==='MacIntel'&&navigator.maxTouchPoints>1)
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
const props=defineProps<{studio?:boolean,paused?:boolean,examples:{japanese:string,chinese:string,prompt?:string,hiddenPrefix?:string,hiddenWords?:string[],chinesePrompt?:boolean,hideAll?:boolean}[]}>()
const rows=ref(props.examples.map(ex=>({...ex,locked:[] as boolean[],retry:false,played:false,message:'',url:'',turn:0})))
const emit=defineEmits<{passed:[],replayed:[correct:boolean]}>()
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
const revealed=ref(false)
const highlights=computed(()=>rows.value.map(row=>{
  const parts=displayProgress(row.japanese,row.locked)
  if(row.hiddenWords&&!revealed.value){
    // Recognition may split a word into several kana or return the entire sentence.
    const hidden=new Set<number>()
    for(const word of row.hiddenWords){
      const start=row.japanese.indexOf(word)
      if(start>=0)for(let i=0;i<word.length;i++)hidden.add(start+i)
    }
    const pieces:{text:string,matched:boolean,blank:boolean}[]=[]
    let offset=0
    for(const part of parts)for(const text of part.text){
      const blank=hidden.has(offset++)&&!part.matched
      const last=pieces[pieces.length-1]
      if(last&&last.blank===blank&&last.matched===part.matched)last.text+=text
      else pieces.push({text,matched:part.matched,blank})
    }
    return {parts:pieces,masked:false}
  }
  const prefix=row.hiddenPrefix
  if(!prefix||revealed.value||parts[0].matched)return {parts,masked:false}
  // Before the first recognition event the entire sentence is a single part.
  const rest=parts[0].text.slice(prefix.length)
  return {masked:true,parts:rest?[{text:rest,matched:false},...parts.slice(1)]:parts.slice(1)}
}))
const pending=ref(-1)
const cue=ref<{index:number,kind:'start'|'correct'|'retry'}>()
watch([cue,()=>props.paused],([next,paused],_,cleanup)=>{
  if(!next||paused)return
  const {index,kind}=next
  let stopTone:(()=>void)|undefined
  let timer:number
  function sound(){
    stopTone=playCue(kind)
    timer=window.setTimeout(()=>{
      cue.value=undefined
      if(kind==='start')void listen(index)
      else play(index,false,true)
    },kind==='start'?150:300)
  }
  if(kind==='start'||kind==='correct')timer=window.setTimeout(sound,200)
  else sound()
  cleanup(()=>{window.clearTimeout(timer);stopTone?.()})
})
watch([pending,dictionary,()=>props.paused],()=>{
  if(props.paused||pending.value<0||dictionary.value!=='ready')return
  const i=pending.value
  pending.value=-1
  if(document.hidden||mic||playing.value>=0)return
  if(props.studio)cue.value={index:i,kind:'start'}
  else void listen(i)
})
let pausedSpeech=false
watch(()=>props.paused,paused=>{
  if(!paused){
    if(pausedSpeech)synth.resume()
    pausedSpeech=false
    return
  }
  pauseReplay()
  if(speech){
    pausedSpeech=true
    synth.pause()
  }
  if(mic){
    const active=mic
    pending.value=listening.value
    rows.value[listening.value].turn++
    release()
    active.abort()
  }
})
onMounted(()=>{
  if(props.studio)prepareSound()
  if(synth&&rows.value.length&&!document.hidden)play(0,true)
})
let playbackTimeout:number|undefined
function play(i:number,follow=false,replay=false){
  pending.value=-1
  window.clearTimeout(playbackTimeout)
  if(playing.value===i)return stopAudio()
  stopAudio()
  pauseReplay()
  const row=rows.value[i]
  row.message=''
  const chinese=row.chinesePrompt&&!replay
  if(replay&&(row.chinesePrompt||row.prompt))revealed.value=true
  const utterance=new SpeechSynthesisUtterance(replay?row.japanese:row.prompt??(chinese?row.chinese:row.japanese))
  utterance.lang=chinese?'zh-CN':'ja-JP'
  utterance.rate=0.85
  const language=chinese?/^zh[-_](CN|Hans)([-_]|$)/i:/^ja([-_]|$)/i
  utterance.voice=synth.getVoices().find(v=>language.test(v.lang))??null
  speech=utterance
  playing.value=i
  function finish(error=false){
    if(speech!==utterance)return
    window.clearTimeout(playbackTimeout)
    speech=undefined
    playing.value=-1
    if(replay){
      if(error)row.message='复读未能播放。'
      emit('replayed',readingComplete(row.locked))
      return
    }
    if(error)row.message=props.studio?'示范未能播放，请点「重新开始」重试。':'再生できません。日本語音声の設定をご確認ください。'
    else{
      row.played=true
      if(follow&&secure&&Recognizer)pending.value=i
    }
  }
  utterance.onend=()=>finish()
  utterance.onerror=()=>finish(true)
  playbackTimeout=window.setTimeout(()=>{
    if(speech===utterance&&!props.paused&&!synth.speaking)finish(true)
  },3500)
  try{synth.speak(utterance)}catch{finish(true)}
}
async function listen(i:number){
  if(!Recognizer||!rows.value[i].played||dictionary.value!=='ready')return
  if(!singleMic)prepareSound()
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
  if(readingComplete(row.locked))row.locked=[]
  row.retry=false
  const bases:boolean[][]=[]
  let finalized=0
  row.message=''
  if(row.url)URL.revokeObjectURL(row.url)
  row.url=''
  const turn=++row.turn
  phase.value='preparing'
  const session:Recognition=new Recognizer()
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
    if(props.studio)return '没有识别到语音。请重新跟读。'
    if(phase.value==='preparing')return '音声認識を準備できません。通信環境と日本語対応をご確認ください。'
    if(!detected&&input?.silent())return '音量が小さすぎます。ミュートと入力設定をご確認ください。'
    return detected||lastVoice?'音声を文字にできませんでした。録音を確認するか再試行してください。':'認識できません。マイクと通信環境をご確認ください。'
  }
  let completed='',segment='',rapidEnds=0,started=Date.now()
  let lastVoice=0,voiceFrames=0,receivedText=false
  let interim=false,emptyEnds=0
  let interruptions=0
  function updateProgress(){
    if(mic!==session)return
    // Release before late
    // hypothesis revisions or end events can overwrite a completed sentence.
    if(readingComplete(row.locked)){
      finish('')
      session.abort()
      emit('passed')
      if(props.studio)cue.value={index:i,kind:'correct'}
      return
    }
    if(phase.value==='ready'&&reading(completed+segment)){
      emptyEnds=0
      if(!receivedText){
        receivedText=true
        window.clearTimeout(timeout)
        timeout=window.setTimeout(endReading,90000)
      }
    }
    scheduleEnd()
  }
  // Some recognizers close an empty session immediately after playback.
  // Keep one deadline across restarts, without reacquiring the microphone.
  function retryEmpty(){
    if(watchdog!==undefined)return
    watchdog=window.setTimeout(()=>{
      watchdog=undefined
      if(mic!==session||phase.value==='waiting'||completed||segment)return
      try{session.start()}catch(error){
        if(error instanceof Error&&error.name==='InvalidStateError')return
        finish('语音识别无法重新启动，请重试。')
      }
    },450)
  }
  function scheduleEnd(){
    if(mic!==session||phase.value!=='ready')return
    if(!receivedText&&!lastVoice)return
    window.clearTimeout(autoStop)
    // Delayed transcripts must not restart the silence interval.
    const delay=2000
    const remaining=()=>delay-(Date.now()-lastVoice)
    autoStop=window.setTimeout(function check(){
      if(mic!==session||phase.value!=='ready')return
      if(lastVoice&&remaining()>0){
        autoStop=window.setTimeout(check,remaining())
        return
      }
      pauseForRetry()
      session.abort()
    },lastVoice?Math.max(0,remaining()):delay)
  }
  function pauseForRetry(){
    if(mic!==session)return
    row.retry=receivedText||lastVoice>0
    finish(row.retry?'':diagnosis())
    if(row.retry&&props.studio)cue.value={index:i,kind:'retry'}
  }
  endReading=()=>{
    if(mic!==session||phase.value!=='ready')return
    phase.value='waiting'
    window.clearTimeout(autoStop)
    window.clearTimeout(timeout)
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      pauseForRetry()
      session.abort()
    },interim?2500:segment||completed?1200:2000)
    try{session.stop()}catch{pauseForRetry()}
  }
  function ready(){
    if(mic!==session||phase.value!=='preparing')return
    phase.value='ready'
    window.clearTimeout(timeout)
    started=Date.now()
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      finish(props.studio?'没有听清，请重试。':diagnosis())
      session.abort()
    },15000)
  }
  session.onaudiostart=ready
  session.onstart=ready
  session.onsoundstart=()=>{detected=true}
  session.onspeechstart=()=>{
    if(mic===session){
      window.clearTimeout(autoStop)
    }
  }
  session.onspeechend=()=>{
    if(session!==mic||phase.value!=='ready')return
    if(!meter.value&&receivedText)lastVoice=Date.now()
    scheduleEnd()
  }
  session.onresult=e=>{
    if(session!==mic)return
    ready()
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
    // Browsers resend previous finals with every partial update.
    for(let n=finalized;n<results.length;n++){
      const result=results[n]
      const base=bases[n]??=row.locked.slice()
      row.locked=lockReading(row.japanese,result[0]?.transcript??'',base,row.locked)
      if(result.isFinal!==false)finalized=n+1
    }
    if(reading(completed+segment)===target)
      row.locked=lockReading(row.japanese,row.japanese,[],row.locked)
    updateProgress()
  }
  session.onerror=e=>{
    if(session!==mic)return
    if((e.error==='aborted'||e.error==='audio-capture')&&phase.value!=='waiting'&&
       !completed&&!segment&&interruptions++<2)return retryEmpty()
    if(e.error==='no-speech'){
      if(phase.value==='preparing')ready()
      if(completed||segment)return phase.value==='waiting'?pauseForRetry():scheduleEnd()
      if(phase.value==='ready')return retryEmpty()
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
    const hints:Record<string,string>={
      'not-allowed':'请允许此网站使用麦克风和语音识别',
      'service-not-allowed':'语音识别未获授权，请用 Safari 打开并允许语音识别',
      'audio-capture':'麦克风不可用，请检查是否有通话或其他应用正在使用',
      'aborted':'系统中断了语音识别，请重试',
      'network':'语音识别服务连接失败，请检查网络',
      'language-not-supported':'当前浏览器不支持日语识别'
    }
    finish(props.studio?(hints[e.error]??'语音识别失败')+'（'+e.error+'）':tips[e.error]??'日本語音声認識への対応をご確認ください。')
  }
  session.onend=()=>{
    if(mic!==session)return
    if(phase.value==='waiting')return pauseForRetry()
    if(!completed&&!segment)return retryEmpty()
    if(!segment&&++emptyEnds>=2)return completed?scheduleEnd():finish(diagnosis())
    if(interim)return scheduleEnd()
    // Some browsers end even continuous recognition after a pause.
    bases.length=0
    finalized=0
    completed+=segment
    segment=''
    rapidEnds=Date.now()-started<1000?rapidEnds+1:0
    if(rapidEnds>=3)return finish('認識が中断されました。通信環境をご確認ください。')
    started=Date.now()
    try{session.start()}catch{finish('認識が中断されました。もう一度話してください。')}
  }
  function startRecognition(){
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      finish(props.studio?'语音识别启动超时，请检查麦克风权限和网络。':'接続がタイムアウトしました。通信環境をご確認ください。')
      session.abort()
    },10000)
    session.start()
  }
  try{
    // Start directly in the tap handler on iOS. Do not open a second audio
    // session with getUserMedia/MediaRecorder alongside SpeechRecognition.
    if(singleMic)return startRecognition()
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
        if(voiceFrames===3){
          if(!receivedText&&!lastVoice){
            window.clearTimeout(timeout)
            timeout=window.setTimeout(endReading,90000)
          }
        }
        lastVoice=Date.now()
        if(voiceFrames===3)scheduleEnd()
      }
    },props.studio?undefined:url=>{
      if(row.turn===turn)row.url=url
      else URL.revokeObjectURL(url)
    })
    meter.value=input.meter
    recording.value=input.recording
    startRecognition()
  }catch(error){
    const name=error instanceof Error?error.name:''
    if(props.studio)return finish('麦克风或语音识别启动失败（'+name+'），请检查网站权限。')
    finish(name==='NotAllowedError'?'端末とサイトでマイクの使用を許可してください。':
      name==='NotFoundError'?'マイクを接続してください。':
      name==='NotReadableError'?'別のアプリがマイクを使用していないか確認してください。':'マイクとブラウザの設定をご確認ください。')
  }
}
onBeforeUnmount(()=>{
  window.clearTimeout(playbackTimeout)
  stopAudio()
  if(pausedSpeech)synth.resume()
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
  <div v-if="rows.length" class="speaking" :class="{focused:studio}">
    <details class="help">
      <summary aria-label="使い方と音声の取り扱い">ⓘ</summary>
      お手本を聞いて、同じ文を話しましょう。何度でも聞けます。音声がブラウザの認識サービスに送信される場合があります。<span v-if="!studio">録音は録り直すかページを離れると消えます。</span>
    </details>
    <small v-if="!synth">音声を再生できません。</small>
    <small v-else-if="!secure">HTTPSで開いてください。</small>
    <small v-else-if="!Recognizer" role="alert">当前浏览器不支持语音识别，请用 Safari 或 Chrome 打开。</small>
    <small v-else-if="dictionary==='loading'" role="status">読み方の辞書を読み込んでいます…</small>
    <small v-else-if="dictionary==='failed'" role="alert">辞書を読み込めませんでした。<button @click="loadDictionary">再試行</button></small>
    <div v-for="(row,i) in rows" :key="i" class="sentence">

      <div class="cue" role="status">
        <span v-if="paused">Ⅱ　已暂停</span>
        <span v-else-if="playing===i&&!row.retry&&!readingComplete(row.locked)">{{row.prompt?'听对方说':row.chinesePrompt?'听中文，说日语':studio?'听示范':'お手本を聞こう'}}</span>
        <span v-else-if="studio&&listening===i" class="live">{{phase==='ready'?(row.locked.includes(false)&&row.locked.includes(true)?'继续读灰色部分':(row.prompt||row.chinesePrompt)?'请用日语回答':'现在说'):phase==='waiting'?'识别中…':'准备麦克风…'}}</span>
        <span v-else-if="listening===i" class="live">{{phase==='ready'?'今、話してください':phase==='waiting'?'判定中…':'マイク準備中…'}}</span>
        <span v-else-if="row.retry" class="miss">×　{{studio?'还不太对':'もう少し'}}</span>
        <span v-else-if="readingComplete(row.locked)" class="pass">✓　{{studio?'正确':'正解！'}}</span>
        <span v-else-if="studio">{{row.message?'请重试':row.prompt?'准备回答…':pending===i||cue?'准备跟读…':row.played?'等待跟读':'请听示范'}}</span>
        <span v-else>{{row.played?'まねして話そう':'聞いてみよう'}}</span>
      </div>
      <div v-if="row.prompt" class="dialogue-line" lang="ja">{{row.prompt}}</div>
      <h3 lang="ja" :class="{complete:row.retry||readingComplete(row.locked)}">
        <button v-if="highlights[i].masked" class="blank" aria-label="显示隐藏的词语" @click="revealed=true"></button><template v-for="(part,n) in highlights[i].parts" :key="n">
          <span v-if="'blank' in part&&part.blank" class="blank concealed" aria-label="待回答"></span>
          <span v-else-if="row.hideAll&&!revealed&&!part.matched" class="blank concealed" :style="{width:part.text.length+'em'}" aria-label="待回答"></span>
          <span v-else :class="{matched:part.matched}">{{part.text}}</span>
        </template>
      </h3>
      <div class="translation" lang="zh">{{row.prompt?"请回答 · ":""}}{{row.chinese}}</div>
      <div v-if="!studio" class="controls">
        <button :class="{secondary:row.played&&playing!==i&&Recognizer&&secure}" :disabled="!synth||listening>=0" @click="play(i,!row.played)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path v-if="playing===i" d="M6 6h12v12H6z"/><path v-else d="M3 9h4l5-4v14l-5-4H3z M16 9q3 3 0 6 M19 6q6 6 0 12"/></svg>
          {{playing===i?'停止':row.played?'お手本':'聞く'}}
        </button>
        <button :class="{recording:listening===i}" :disabled="dictionary!=='ready'||!row.played||!Recognizer||!secure||playing>=0||phase==='waiting'&&listening===i||(listening>=0&&listening!==i)" @click="listen(i)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 11a7 7 0 0 0 14 0 M12 18v4"/></svg>
          {{listening===i?(phase==='preparing'?'取消':phase==='waiting'?'認識中':'終了'):readingComplete(row.locked)?'再挑戦':row.locked.some(Boolean)?'続きを読む':'話す'}}
        </button>
      </div>
      <button v-else-if="!paused&&row.message&&!row.retry&&row.played&&listening<0&&playing<0&&Recognizer&&secure&&dictionary==='ready'"
        class="resume" @click="listen(i)">重试</button>
      <label v-if="listening===i&&meter">{{studio?'麦克风':'マイク音量'}} <progress max="100" :value="volume"/></label>
      <div v-if="!studio&&row.url&&!cue&&listening<0&&playing<0">
        <small>録音を聞く</small>
        <audio ref="players" controls :src="row.url" @play="pauseReplay($event.target)" aria-label="録音を聞く"/>
      </div>
      <div role="status">
        <template v-if="listening===i">
          <small v-if="phase==='preparing'">{{studio?'请允许麦克风和语音识别':'マイクを許可してください。'}}</small>
          <small v-if="phase==='ready'&&!studio">自動停止・最長90秒</small>
          <small v-if="!studio&&phase==='ready'&&!recording&&!singleMic">録音の再生に対応していません。</small>
        </template>
        <b v-if="row.message" class="warn">{{row.message}}</b>

      </div>
    </div>
  </div>
</template>
<style scoped>
.dialogue-line{margin:18px auto 0;padding:12px 16px;border-radius:18px 18px 18px 4px;background:#eef3ff;color:#19366e;font-size:18px;line-height:1.55;text-align:left}
.speaking{position:relative;text-align:center;color:#506e65}
.help{font-size:13px;text-align:left}
.help summary{position:absolute;top:-36px;right:-10px;display:grid;place-items:center;width:44px;height:44px;font-size:21px;cursor:pointer;list-style:none}
summary::-webkit-details-marker{display:none}
.help[open]{background:#f4f8f6;padding:12px;border-radius:12px;margin-top:6px}
.cue{display:flex;justify-content:center;align-items:center;min-height:48px;margin-top:10px}
.cue span{padding:7px 16px;border-radius:22px;font-weight:700;font-size:15px;background:#edf2f6;color:#506074}
.cue .live{background:#2456df;color:white}
.cue .pass{background:#087c60;color:white}
.cue .miss{background:#ffede6;color:#a73c22}
h3{color:#8895a5;font-size:clamp(24px,6.8vw,32px);line-height:1.55;margin:22px 0 8px;overflow-wrap:anywhere}
.matched{color:#2155eb}
.speaking .blank{display:inline-block;vertical-align:middle;width:2em;height:1.23em;min-height:0;margin:0 .09em .12em 0;padding:0;border:0;border-radius:.18em;background:#d2d8e4;font-size:inherit}
.speaking .concealed{margin-right:0;max-width:100%}
.complete .matched{color:#07946e}
.translation{font-size:16px;color:#31433f;margin-bottom:28px}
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
.warn{color:#914c20}
.focused .help summary{top:0;right:-8px;color:#657086}
.focused .cue{margin:0}
.focused h3{margin:32px auto 12px;color:#9ba5b4;text-wrap:balance}
.focused .translation{color:#181c27;margin-bottom:26px}
.focused .resume{color:#2453ef;background:#eef3ff;border-radius:24px;min-height:44px;font-weight:650}
.focused progress{accent-color:#2453ef}
.focused .pass{background:#0aaf87}
.focused .complete .matched{color:#0aa680}
</style>
