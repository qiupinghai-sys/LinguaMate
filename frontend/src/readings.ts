const kana:Record<string,string>={
  今日:'きょう',魚:'さかな',食:'た',温:'あたた',暖:'あたた',茶:'ちゃ',飲:'の',行く:'いく',
  水:'みず',二つ:'ふたつ','2つ':'ふたつ',座:'すわ',料理:'りょうり',写真:'しゃしん',撮:'と',良い:'いい',下さい:'ください'
}

export function reading(text:string){
  return text.normalize('NFKC').replace(/[\p{P}\s]/gu,'')
    .replace(/[ァ-ヶ]/g,c=>String.fromCharCode(c.charCodeAt(0)-96))
    .replace(/今日|魚|食|温|暖|茶|飲|行く|水|[二2]つ|座|料理|写真|撮|良い|下さい/g,key=>kana[key])
    .replace(/^きょうわ/,'きょうは').replace(/お(?=のみたいです$|ください$|とってもいいですか$)/,'を')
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
      pairs.push({target:a[--i],actual:b[--j],kind:equal?'':'不同'})
    }else if(i&&d[i][j]===d[i-1][j]+1){
      pairs.push({target:a[--i],actual:'·',kind:'漏读'})
    }else{
      pairs.push({target:'·',actual:b[--j],kind:'多读'})
    }
  }
  return {pairs:pairs.reverse(),similarity:Math.round(100*(1-distance/Math.max(a.length,b.length,1)))}
}
