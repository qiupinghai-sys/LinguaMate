const kana:Record<string,string>={
  私:'わたし',学生:'がくせい',兄:'あに',会社員:'かいしゃいん',学校:'がっこう',駅:'えき',
  朝:'あさ',六時:'ろくじ','6時':'ろくじ',起:'お',昨日:'きのう',休:'やす',行き:'いき',行った:'いった',
  友達:'ともだち',帰:'かえ',一緒:'いっしょ',名前:'なまえ',書:'か',母:'はは',花:'はな',
  店:'みせ',静:'しず',赤:'あか',猫:'ねこ',好:'す',日本語:'にほんご',少:'すこ',
  庭:'にわ',犬:'いぬ',机:'つくえ',上:'うえ',本:'ほん',三人:'さんにん','3人':'さんにん',
  暑:'あつ',夏:'なつ',春:'はる',海:'うみ',泳:'およ',買:'か',待:'ま',今:'いま',見:'み',
  入:'はい',手:'て',洗:'あら',安:'やす',便利:'べんり',来な:'こな',漢字:'かんじ',
  読:'よ',寝:'ね',前:'まえ',京都:'きょうと',歌:'うた',踊:'おど',飯:'はん',
  明日:'あした',晴:'は',思:'おも',田中:'たなか',言:'い',人:'ひと',暇:'ひま',
  散歩:'さんぽ',左:'ひだり',曲:'ま',銀行:'ぎんこう',来て:'きて',姉:'あね',教:'おし',
  雨:'あめ',降:'ふ',高:'たか',
  今日:'きょう',魚:'さかな',食:'た',温:'あたた',暖:'あたた',茶:'ちゃ',飲:'の',行く:'いく',
  水:'みず',二つ:'ふたつ','2つ':'ふたつ',座:'すわ',料理:'りょうり',写真:'しゃしん',撮:'と',良い:'いい',下さい:'ください'
}
const words=new RegExp(Object.keys(kana).sort((a,b)=>b.length-a.length).join('|'),'g')

export function reading(text:string){
  return text.normalize('NFKC').replace(/[\p{P}\s]/gu,'')
    .replace(/[ァ-ヶ]/g,c=>String.fromCharCode(c.charCodeAt(0)-96))
    .replace(words,key=>kana[key])
    .replace(/御ちゃ/g,'おちゃ').replace(/写眞/g,'しゃしん').replace(/取ってもいいですか$/,'とってもいいですか')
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
      pairs.push({target:a[--i],actual:b[--j],kind:equal?'':'違い'})
    }else if(i&&d[i][j]===d[i-1][j]+1){
      pairs.push({target:a[--i],actual:'·',kind:'読み飛ばし'})
    }else{
      pairs.push({target:'·',actual:b[--j],kind:'余分な音'})
    }
  }
  return {pairs:pairs.reverse(),similarity:Math.round(100*(1-distance/Math.max(a.length,b.length,1)))}
}
