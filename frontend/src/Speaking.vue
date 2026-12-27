<script setup lang="ts">
import {computed,onBeforeUnmount,ref} from 'vue'
import {reading,compareReading} from './readings'

import {capture} from './capture'

type Recognition={
  onstart:()=>void
  onaudiostart:()=>void
  onsoundstart:()=>void
  onspeechstart:()=>void
  onspeechend:()=>void
  interimResults:boolean
  continuous:boolean
  lang:string
  start():void
  stop():void
  abort():void
  onresult:(event:{results:ArrayLike<ArrayLike<{transcript:string}>>})=>void
  onerror:(event:{error:string})=>void
  onend:()=>void
}
type SpeechWindow=Window & {SpeechRecognition?:new()=>Recognition,webkitSpeechRecognition?:new()=>Recognition}
const browser=window as SpeechWindow
const Recognizer=browser.SpeechRecognition??browser.webkitSpeechRecognition
const synth=window.speechSynthesis
const secure=window.isSecureContext
const props=defineProps<{examples:{japanese:string,chinese:string}[]}>()
const rows=ref(props.examples.map(ex=>({...ex,heard:'',passed:false,message:'',diff:undefined as ReturnType<typeof compareReading>|undefined,url:'',turn:0})))
const count=computed(()=>rows.value.filter(row=>row.passed).length)
const playing=ref(-1),listening=ref(-1)
let speech:SpeechSynthesisUtterance|undefined, mic:Recognition|undefined
let endReading=()=>{}
let autoStop:number|undefined
let timeout:number|undefined, input:ReturnType<typeof capture>|undefined
const phase=ref<'preparing'|'ready'|'waiting'>('preparing')
const volume=ref(0),meter=ref(false),recording=ref(false)
const players=ref<HTMLAudioElement[]>([])
function pauseReplay(except?:EventTarget|null){
  for(const player of players.value)if(player!==except)player.pause()
}
function release(){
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
  row.message=''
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
    if(error)row.message='播放失败，请检查系统是否已安装日语语音。'
  }
  utterance.onend=()=>finish()
  utterance.onerror=()=>finish(true)
  try{synth.speak(utterance)}catch{finish(true)}
}
async function listen(i:number){
  if(!Recognizer)return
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
  mic=session
  listening.value=i
  function finish(message:string){
    if(session!==mic)return
    release()
    row.message=message
  }
  let detected=false
  function diagnosis(){
    if(phase.value==='preparing')return '识别服务未就绪，请检查网络或换用支持日语识别的浏览器。'
    if(!detected&&input?.silent())return '麦克风音量过低，请检查静音开关和浏览器的输入设备。'
    return detected||meter.value?'未识别出日语文字，请确认收音清晰后再试。':'识别服务没有返回文字，请检查麦克风和网络。'
  }
  let completed='',segment='',rapidEnds=0,started=Date.now()
  let lastVoice=0,voiceFrames=0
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
    row.heard=text
    const match=reading(text)===reading(row.japanese)
    if(match)row.passed=true
    else row.diff=compareReading(row.japanese,text)
    finish(match?'跟读正确！':'识别内容与例句不同，请对照红色部分再读一次。')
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
    },segment||completed?1200:3500)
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
    if(mic===session)window.clearTimeout(autoStop)
  }
  session.onspeechend=scheduleEnd
  session.onresult=e=>{
    if(session!==mic)return
    // Each event contains the full result list for this recognition session.
    segment=Array.from(e.results,result=>result[0]?.transcript??'').join('')
    scheduleEnd()
  }
  session.onerror=e=>{
    if(session!==mic)return
    if(e.error==='no-speech'&&phase.value!=='preparing')return
    const tips:Record<string,string>={
      'not-allowed':'请允许浏览器使用麦克风后重试。',
      'service-not-allowed':'浏览器未开放语音识别，请换用支持日语识别的浏览器。',
      'audio-capture':'无法使用麦克风，请检查设备连接。',
      'no-speech':diagnosis(),
      'language-not-supported':'当前识别服务不支持日语，请更换浏览器。',
      'network':'语音识别服务连接失败，请检查网络后重试。'
    }
    finish(tips[e.error]??'无法识别，请确认浏览器支持日语语音识别。')
  }
  session.onend=()=>{
    if(mic!==session)return
    if(phase.value==='waiting')return grade()
    if(phase.value==='preparing')return finish(diagnosis())
    if(reading(completed+segment)===reading(row.japanese))return grade()
    // Some browsers end even continuous recognition after a pause.
    completed+=segment
    segment=''
    rapidEnds=Date.now()-started<1000?rapidEnds+1:0
    if(rapidEnds>=3)return finish('识别服务反复中断，请检查网络后重试。')
    started=Date.now()
    try{session.start()}catch{finish('识别服务中断，请重新跟读。')}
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
      }
    },url=>{
      if(row.turn===turn)row.url=url
      else URL.revokeObjectURL(url)
    })
    meter.value=input.meter
    recording.value=input.recording
    timeout=window.setTimeout(()=>{
      if(mic!==session)return
      finish('识别服务启动超时，请检查网络后重试。')
      session.abort()
    },10000)
    session.start()
  }catch(error){
    const name=error instanceof Error?error.name:''
    finish(name==='NotAllowedError'?'请允许网站和系统使用麦克风后重试。':
      name==='NotFoundError'?'没有找到麦克风，请连接设备后重试。':
      name==='NotReadableError'?'无法读取麦克风，请检查设备是否被其他应用占用。':'无法启动跟读，请检查麦克风和浏览器设置。')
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
    <div class="heading"><h3>语音跟读</h3><b>已通过 {{count}} / {{rows.length}}</b></div>
    <p>先听示范，再点「开始跟读」读出整句。系统按识别内容判断，不评重音。</p>
    <small v-if="!synth">浏览器不支持播放示范。</small>
    <small v-if="!Recognizer || !secure">请通过 HTTPS 或本机地址使用支持日语语音识别的浏览器。</small>
    <small v-else>跟读时浏览器可能将语音发送到其识别服务。录音仅在本页临时回放，重录或离开后清除。</small>
    <div v-for="(row,i) in rows" :key="i" class="sentence">
      <strong lang="ja"><span>{{row.passed?'✓':i+1}}</span>{{row.japanese}}</strong>
      <p>{{row.chinese}}</p>
      <div class="controls">
        <button class="play" :disabled="!synth||listening>=0" @click="play(i)">{{playing===i?'■ 停止播放':'▶ 播放示范'}}</button>
        <button :disabled="!Recognizer||!secure||playing>=0||phase==='waiting'&&listening===i||(listening>=0&&listening!==i)" @click="listen(i)">
          {{listening===i?(phase==='preparing'?'取消':phase==='waiting'?'识别中…':'结束跟读'):row.heard||row.url?'再读一次':'开始跟读'}}
        </button>
      </div>
      <label v-if="listening===i&&meter">麦克风音量 <progress max="100" :value="volume"/></label>
      <div v-if="row.url&&listening<0&&playing<0">
        <small>回听我的录音</small>
        <audio ref="players" controls :src="row.url" @play="pauseReplay($event.target)" aria-label="回听我的录音"/>
      </div>
      <div role="status">
        <template v-if="listening===i">
          <p v-if="phase==='preparing'">正在准备，请允许使用麦克风，稍等再读…</p>
          <b v-else-if="phase==='ready'">请开始跟读，读完后会自动结束。也可手动结束，最长 90 秒。</b>
          <p v-else>正在识别日语…</p>
          <small v-if="phase==='ready'&&!recording">当前浏览器无法录音回放。</small>
        </template>
        <p v-if="row.heard">识别结果　<span lang="ja">{{row.heard}}</span></p>
        <div v-if="row.diff" class="comparison">
          <b>读音相似度 {{row.diff.similarity}}%</b>
          <div class="alignment">
            <span>标准<br>识别</span>
            <span v-for="(pair,n) in row.diff.pairs" :key="n" lang="ja"
              :class="{difference:pair.kind}" :title="pair.kind">{{pair.target}}<br>{{pair.actual}}</span>
          </div>
          <small>红色表示读音不同，识别行的「·」表示漏读，标准行的「·」表示多读。</small>
        </div>
        <b v-if="row.message" :class="{warn:!row.heard||reading(row.heard)!==reading(row.japanese)}">{{row.message}}</b>
      </div>
    </div>
  </div>
</template>
<style scoped>
.speaking{background:#f1f8f4;border-radius:18px;padding:clamp(16px,3vw,26px);margin:26px 0}
.heading,.controls{display:flex;gap:10px;align-items:center;flex-wrap:wrap}
.heading{justify-content:space-between;margin-bottom:6px}
b,strong span{color:#116454}
p,small{color:#506e65}
small{display:block;margin-top:4px}
.sentence{border-top:1px solid #cddfd6;padding-top:16px;margin-top:18px}
strong{font-size:19px}
strong span{margin-right:12px}
.controls{margin:12px 0 6px}
button{padding:9px 15px}
.play{color:#116454;border:1px solid #86b3a4;background:white}
button:disabled{opacity:.5;cursor:default}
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
