let context:AudioContext|undefined

// Unlock audio during the user gesture, before grading or speech recognition.
export function prepareSound(){
  try{
    context??=new AudioContext()
    if(context.state==='suspended')void context.resume().catch(()=>{})
  }catch{/* Audio is optional. */}
}

export function playCorrect(){
  playCue('correct')
}

export function playCue(kind:'start'|'correct'|'retry'){
  prepareSound()
  const audio=context
  if(!audio||audio.state==='closed')return
  const [from,to,duration]=kind==='start'?[740,940,.13]:kind==='correct'?[880,1240,.27]:[520,360,.24]
  const now=audio.currentTime
  const tone=audio.createOscillator()
  const gain=audio.createGain()
  tone.frequency.setValueAtTime(from,now)
  tone.frequency.exponentialRampToValueAtTime(to,now+duration/3)
  gain.gain.setValueAtTime(0,now)
  gain.gain.linearRampToValueAtTime(0.1,now+0.008)
  gain.gain.exponentialRampToValueAtTime(0.0001,now+duration-.01)
  tone.connect(gain).connect(audio.destination)
  tone.start(now)
  tone.stop(now+duration)
  return ()=>{gain.disconnect();tone.disconnect()}
}
