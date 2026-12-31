export type Selection={mode:'SHORT'|'SKILL'|'TEST'|'FULL',skill?:string,pointCode?:string,size?:number,difficulty?:number}
export const names={SINGLE:'選択',BLANK:'穴埋め',PARTICLE:'助詞',CONJUGATE:'活用',TRANSFORM:'文型変換',ORDER:'並べ替え',PICTURE:'絵を見て作文'}
export type Spec={type:keyof typeof names,hint?:string,base?:string,target?:string,group?:string,kanaOnly?:boolean,picture?:string,alt?:string}
export type Question={id:string,kind:'SINGLE'|'BLANK'|'SENTENCE',prompt:string,options:{id:string,text:string}[],spec?:Spec,pointCode?:string}
export function ready(q:Question,answer:string){
  if(q.spec?.type==='PARTICLE')return answer.split(',').length===q.prompt.split('＿').length-1&&answer.split(',').every(Boolean)
  if(q.spec?.type==='ORDER')return answer.split(',').length===q.options.length
  return !!answer.trim()
}
export function renderAnswer(q:Question,answer?:string){
  if(!answer||!q.options.length)return answer
  return answer.split(',').map(id=>q.options.find(o=>o.id===id)?.text??id).join(q.spec?.type==='ORDER'?'':'・')
}
