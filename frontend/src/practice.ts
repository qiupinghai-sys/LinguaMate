import type {Router,LocationQuery} from 'vue-router'
import {api} from './api'

export async function openPractice(router:Router,course:string,versionId:string,key:string,query:LocationQuery){
  const {data}=await api.post('/courses/'+course+'/practice-sessions',{versionId},
    {headers:{'Idempotency-Key':key}})
  await router.push({path:'/courses/'+course+'/practice/'+data.session.id,query})
}
