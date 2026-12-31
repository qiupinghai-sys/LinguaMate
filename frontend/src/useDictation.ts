import {onBeforeUnmount,ref,type Ref} from 'vue'

type Dictation={
  lang:string
  continuous:boolean
  interimResults:boolean
  start():void
  stop():void
  abort():void
  onstart:()=>void
  onspeechstart:()=>void
  onspeechend:()=>void
  onend:()=>void
  onerror:(event:{error:string})=>void
  onresult:(event:{results:ArrayLike<ArrayLike<{transcript:string}>&{isFinal?:boolean}>})=>void
}
const browser=window as Window & {SpeechRecognition?:new()=>Dictation,webkitSpeechRecognition?:new()=>Dictation}
const Recognizer=browser.SpeechRecognition??browser.webkitSpeechRecognition

export function useDictation(draft:Ref<string>){
  const supported=!!Recognizer&&window.isSecureContext
  const active=ref(false),message=ref('')
  let session:Dictation|undefined,timer:number|undefined
  let pauseTimer:number|undefined
  let stop=()=>{}
  function reset(){
    const old=session
    session=undefined
    window.clearTimeout(timer)
    window.clearTimeout(pauseTimer)
    stop=()=>{}
    active.value=false
    message.value=''
    old?.abort()
  }
  onBeforeUnmount(reset)
  function toggle(field:HTMLTextAreaElement){
    if(!Recognizer)return
    if(session){
      stop()
      return
    }
    const before=draft.value.slice(0,field.selectionStart)
    const after=draft.value.slice(field.selectionEnd)
    const mic=new Recognizer()
    session=mic
    mic.lang='ja-JP'
    // One utterance per tap. Continuous recognition can repeat the final result.
    mic.continuous=false
    mic.interimResults=true
    active.value=true
    message.value='マイクを準備中…'
    let text=''
    let stopping=false
    function finish(error=''){
      if(session!==mic)return
      window.clearTimeout(timer)
      window.clearTimeout(pauseTimer)
      stop=()=>{}
      session=undefined
      active.value=false
      message.value=error||(text?'':'認識できませんでした。もう一度お試しください。')
      if(text){
        field.focus()
        field.setSelectionRange(before.length+text.length,before.length+text.length)
      }
    }
    stop=()=>{
      if(session!==mic||stopping)return
      stopping=true
      window.clearTimeout(pauseTimer)
      window.clearTimeout(timer)
      message.value='結果を確認中…'
      timer=window.setTimeout(()=>{finish();mic.abort()},2000)
      mic.stop()
    }
    function afterPause(ms:number){
      if(session!==mic||stopping)return
      window.clearTimeout(pauseTimer)
      pauseTimer=window.setTimeout(stop,ms)
    }
    mic.onstart=()=>{if(session===mic)message.value='日本語で話してください。話し終えると自動で終了します。'}
    mic.onspeechstart=()=>{if(session===mic)window.clearTimeout(pauseTimer)}
    mic.onspeechend=()=>afterPause(text?850:1800)
    mic.onresult=e=>{
      if(session!==mic)return
      // Rebuild only this utterance. Some browsers return the same phrase
      // in both a provisional slot and a final slot, or extend an earlier slot.
      let value=''
      let previous=''
      for(const result of Array.from(e.results)){
        const part=result[0]?.transcript.trim()??''
        if(!part)continue
        if(part.length>=4 && part===previous)continue
        if(value.length>=4 && part.startsWith(value))value=part
        else value+=part
        previous=part
      }
      if(value){
        text=value
        draft.value=before+text+after
        afterPause(e.results[e.results.length-1]?.isFinal?850:1800)
      }
    }
    mic.onend=()=>finish()
    mic.onerror=e=>finish(e.error==='not-allowed'?'マイクの使用を許可してください。':
      e.error==='network'?'接続できません。通信環境を確認するかキーボードで入力してください。':'認識できません。再試行するかキーボードで入力してください。')
    try{
      timer=window.setTimeout(()=>{finish();mic.abort()},60000)
      mic.start()
    }catch{finish('音声入力を開始できません。マイクの権限をご確認ください。')}
  }
  return {supported,active,message,reset,toggle}
}
