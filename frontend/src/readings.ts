import type { IpadicFeatures, Tokenizer } from 'kuromoji'

let tokenizer: Tokenizer<IpadicFeatures> | undefined
let loading: Promise<void> | undefined
const cache = new Map<string,string>()

export function prepareReadings(dicPath:string):Promise<void>{
  if(tokenizer)return Promise.resolve()
  if(loading)return loading
  loading=import('kuromoji').then(({default:kuromoji})=>new Promise<void>((resolve,reject)=>{
    const timeout=setTimeout(()=>reject(new Error('Dictionary timeout')),60000)
    kuromoji.builder({dicPath}).build((error,result)=>{
      clearTimeout(timeout)
      if(error)return reject(error)
      tokenizer=result
      resolve()
    })
  })).finally(()=>{loading=undefined})
  return loading
}

function normalize(text:string){
  // Retain pauses during tokenization. Speech recognition may omit a pause
  // before a loanword, e.g. 今テレビ instead of 今、テレビ.
  return text.normalize('NFKC')
    .replace(/(\p{Script=Han})(?=[ァ-ヶ])/gu,'$1 ')
    .replace(/(?<!\d)\d(?!\d)/g,n=>'〇一二三四五六七八九'[Number(n)])
    .replace(/御茶/g,'お茶')
}
export function reading(text:string){
  if(!tokenizer)throw new Error('Dictionary is not ready')
  const normalized=normalize(text)
  const known=cache.get(normalized)
  if(known!==undefined)return known
  const result=tokenizer.tokenize(normalized)
    .map(token=>token.reading || token.surface_form).join('')
    .replace(/[\p{P}\s]/gu,'')
    .replace(/[ァ-ヶ]/g,c=>String.fromCharCode(c.charCodeAt(0)-96))
    .replace(/^きょうわ/,'きょうは').replace(/お(?=のみたいです$|ください$|とってもいいですか$)/,'を')
  if(cache.size>=256)cache.clear()
  cache.set(normalized,result)
  return result
}
// Trace the minimum edits so missing and extra kana stay aligned.
export function compareReading(example:string,transcript:string,live=false){
  const a=Array.from(reading(example)),b=Array.from(reading(transcript))
  const d=Array.from({length:a.length+1},(_,i)=>Array.from({length:b.length+1},(_,j)=>i+j))
  for(let i=1;i<=a.length;i++){
    for(let j=1;j<=b.length;j++){
      d[i][j]=Math.min(d[i-1][j]+1,d[i][j-1]+1,d[i-1][j-1]+Number(a[i-1]!==b[j-1]))
    }
  }
  let i=a.length,j=b.length
  // Unspoken endings should not pull a partial match to a later repeated word.
  if(live){
    i=Math.min(i,j)
    for(let n=0;n<=a.length;n++)if(d[n][j]<d[i][j])i=n
  }
  const distance=d[i][j]
  const pairs:{target:string,actual:string,kind:string}[]=[]
  while(i||j){
    const equal=i>0&&j>0&&a[i-1]===b[j-1]
    if(i&&j&&d[i][j]===d[i-1][j-1]+Number(!equal)){
      pairs.push({target:a[--i],actual:b[--j],kind:equal?'':'違い'})
    }else if(i&&d[i][j]===d[i-1][j]+1){
      pairs.push({target:a[--i],actual:'·',kind:'読み飛ばし'})
    }else{
      pairs.push({target:'·',actual:b[--j],kind:'余分な音'})
    }
  }
  const extra=distance===1&&b.length===a.length+1?pairs.find(p=>p.kind==='余分な音')?.actual:undefined
  return {pairs:pairs.reverse(),extra}
}


export function readingProgress(example:string,heard:string,live:boolean){
  if(!tokenizer||!heard)return [{text:example,matched:false}]
  return displayProgress(example,matchMask(example,heard,live))
}

function matchMask(example:string,heard:string,live:boolean){
  const matches:boolean[]=[]
  let insertion=false
  for(const pair of compareReading(example,heard,live).pairs){
    if(pair.kind==='余分な音'){
      // An insertion has no glyph in the prompt. Mark its boundaries instead.
      if(matches.length)matches[matches.length-1]=false
      insertion=true
    }else{
      matches.push(!pair.kind&&!insertion)
      insertion=false
    }
  }
  return matches
}

// One snapshot per utterance: repeated interim events must not fill later
// occurrences of the same sound. Only a new utterance can reuse that sound.
export function lockReading(example:string,heard:string,base:boolean[],locked:boolean[]){
  const target=Array.from(reading(example))
  const spoken=Array.from(reading(heard))
  if(!spoken.length)return locked
  const next=target.map((_,i)=>!!locked[i])
  let best=-1,gain=0
  for(let i=0;i+spoken.length<=target.length;i++){
    if(!spoken.every((kana,j)=>target[i+j]===kana))continue
    const added=spoken.filter((_,j)=>!base[i+j]).length
    if(added>gain){best=i;gain=added}
  }
  if(best>=0){
    spoken.forEach((_,j)=>next[best+j]=true)
  }else{
    const mask=matchMask(example,heard,true)
    mask.forEach((ok,i)=>{if(ok)next[i]=true})
  }
  return next
}

export function readingComplete(locked:boolean[]){
  return locked.length>0&&locked.every(Boolean)
}

export function displayProgress(example:string,matches:boolean[]){
  if(!tokenizer||!matches.length)return [{text:example,matched:false}]
  const parts:{text:string,matched:boolean}[]=[]
  let offset=0
  const original=example.normalize('NFKC').replace(/\s/g,'')
  let cursor=0
  for(const token of tokenizer.tokenize(normalize(example))){
    const size=token.surface_form.replace(/\s/g,'').length
    if(!size)continue
    const text=original.slice(cursor,cursor+size)
    cursor+=size
    const length=Array.from((token.reading||token.surface_form).replace(/[\p{P}\s]/gu,'')).length
    if(!length&&parts.length){
      parts[parts.length-1].text+=text
      continue
    }
    if(/^[ぁ-ゖァ-ヶー]+$/.test(text)&&text.length===length){
      for(const kana of text)parts.push({text:kana,matched:!!matches[offset++]})
    }else{
      const end=offset+length
      parts.push({text,matched:length>0&&end<=matches.length&&matches.slice(offset,end).every(Boolean)})
      offset=end
    }
  }
  return parts
}
