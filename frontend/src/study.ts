import {reactive,watch} from 'vue'
import {useSession} from './api'
export function remember<T extends object>(key:string,initial:T){
  const name='lm3:'+useSession().userId+':'+key
  try{Object.assign(initial,JSON.parse(localStorage.getItem(name)||'{}'))}catch{}
  const state=reactive(initial)
  watch(state,()=>{try{localStorage.setItem(name,JSON.stringify(state))}catch{}},{flush:'sync'})
  return state
}
export const preferences=()=>remember('preferences',{kana:true,zh:false})
export const bookmark=()=>remember('last',{path:'',title:'',time:0,version:''})
export type Lesson={id:string,code?:string,title:string,versionId:string,status:string}
export function numberOf(c:Lesson){
  return Number(c.code?.match(/^starter-(\d+)$/)?.[1]??c.title.match(/^第(\d+)課/)?.[1])
}
