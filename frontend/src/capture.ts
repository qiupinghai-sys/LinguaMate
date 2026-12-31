// Keep the recording in memory until the learner retries or leaves the lesson.
export function capture(stream:MediaStream,level:(value:number)=>void,save?:(url:string)=>void){
  let context:AudioContext|undefined,recorder:MediaRecorder|undefined
  let frame=0,sound=false
  try{
    context=new AudioContext()
    const analyser=context.createAnalyser()
    analyser.fftSize=1024
    context.createMediaStreamSource(stream).connect(analyser)
    const samples=new Float32Array(analyser.fftSize)
    function measure(){
      analyser.getFloatTimeDomainData(samples)
      let sum=0
      for(const sample of samples)sum+=sample*sample
      const rms=Math.sqrt(sum/samples.length)
      if(rms>0.008)sound=true
      level(Math.min(100,Math.round(rms*650)))
      frame=requestAnimationFrame(measure)
    }
    measure()
    void context.resume().catch(()=>{})
  }catch{context?.close();context=undefined}
  if(save)try{
    const writer=new MediaRecorder(stream)
    const chunks:Blob[]=[]
    writer.ondataavailable=e=>{if(e.data.size)chunks.push(e.data)}
    writer.onstop=()=>{
      if(chunks.length)save(URL.createObjectURL(new Blob(chunks,{type:chunks[0].type})))
    }
    writer.start()
    recorder=writer
  }catch{/* Recognition can still run without MediaRecorder. */}
  return {
    meter:!!context,
    recording:!!recorder,
    silent:()=>context?.state==='running'&&!sound,
    stop(){
      cancelAnimationFrame(frame)
      if(recorder?.state==='recording')recorder.stop()
      stream.getTracks().forEach(track=>track.stop())
      void context?.close()
    }
  }
}
