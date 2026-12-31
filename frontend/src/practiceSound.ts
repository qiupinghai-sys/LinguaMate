let context:AudioContext|undefined

// Unlock audio during the user gesture, before grading or speech recognition.
export function prepareSound(){
  try{
    context??=new AudioContext()
    if(context.state==='suspended')void context.resume().catch(()=>{})
  }catch{/* Audio is optional. */}
}

export function playCorrect(){
  const audio=context
  if(!audio||audio.state!=='running')return
  const now=audio.currentTime
  const tone=audio.createOscillator()
  const gain=audio.createGain()
  tone.frequency.setValueAtTime(880,now)
  tone.frequency.exponentialRampToValueAtTime(1240,now+0.09)
  gain.gain.setValueAtTime(0,now)
  gain.gain.linearRampToValueAtTime(0.1,now+0.008)
  gain.gain.exponentialRampToValueAtTime(0.0001,now+0.26)
  tone.connect(gain).connect(audio.destination)
  tone.start(now)
  tone.stop(now+0.27)
}
