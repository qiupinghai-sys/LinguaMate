import type {Selection} from './exercise'
import type {Router,LocationQuery} from 'vue-router'
import {api} from './api'

// LAN previews over HTTP lack randomUUID but still support getRandomValues.
export function practiceKey(): string {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 0x0f) | 0x40
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  const hex = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('')
  return [hex.slice(0,8), hex.slice(8,12), hex.slice(12,16), hex.slice(16,20), hex.slice(20)].join('-')
}

export async function openPractice(router:Router,course:string,versionId:string,key:string,query:LocationQuery,selection?:Selection){
  const {data}=await api.post('/courses/'+course+'/practice-sessions',{versionId,...selection},
    {headers:{'Idempotency-Key':key}})
  await router.push({path:'/courses/'+course+'/practice/'+data.session.id,query})
}
