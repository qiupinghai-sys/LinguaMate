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

export function reading(text:string){
  if(!tokenizer)throw new Error('Dictionary is not ready')
  // Retain pauses during tokenization. Speech recognition may omit a pause
  // before a loanword, e.g. 今テレビ instead of 今、テレビ.
  const normalized=text.normalize('NFKC')
    .replace(/(\p{Script=Han})(?=[ァ-ヶ])/gu,'$1 ')
    .replace(/(?<!\d)\d(?!\d)/g,n=>'〇一二三四五六七八九'[Number(n)])
    .replace(/御茶/g,'お茶')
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
export function compareReading(example:string,transcript:string){
  const a=Array.from(reading(example)),b=Array.from(reading(transcript))
  const d=Array.from({length:a.length+1},(_,i)=>Array.from({length:b.length+1},(_,j)=>i+j))
  for(let i=1;i<=a.length;i++){
    for(let j=1;j<=b.length;j++){
      d[i][j]=Math.min(d[i-1][j]+1,d[i][j-1]+1,d[i-1][j-1]+Number(a[i-1]!==b[j-1]))
    }
  }
  let i=a.length,j=b.length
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
  return {pairs:pairs.reverse(),similarity:Math.round(100*(1-distance/Math.max(a.length,b.length,1)))}
}
