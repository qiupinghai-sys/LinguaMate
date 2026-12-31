import axios from 'axios'
import {defineStore} from 'pinia'
import {ref} from 'vue'

export const api = axios.create({baseURL:'/api/v1', timeout:20000})
let csrf: Promise<string> | undefined
export function resetToken() { csrf = undefined }

api.interceptors.request.use(async config => {
  if (['patch','post','put','delete'].includes(config.method ?? '')) {
    csrf ??= api.get<{token:string}>('/auth/csrf').then(r=>r.data.token)
      .catch(e=>{ resetToken(); throw e })
    config.headers.set('X-CSRF-Token', await csrf)
  }
  return config
})

api.interceptors.response.use(response=>{
  if (['/auth/login','/auth/logout'].includes(response.config.url ?? '')) resetToken()
  return response
}, error=>{
  if (error.response?.data?.code==='CSRF_INVALID') resetToken()
  return Promise.reject(error)
})

export const useSession = defineStore('session',()=>{
  const userId = ref<string>()
  function clear() { userId.value=undefined; resetToken() }
  async function check(){
    try {
      const {data} = await api.get<{id:string}>('/me')
      if (typeof data?.id !== 'string' || !data.id) throw new Error('invalid session')
      userId.value=data.id
      return true
    } catch (error) {
      if(axios.isAxiosError(error)&&(!error.response||error.response.status>=500))
        return 'unavailable'
      clear()
      if (axios.isAxiosError(error) && error.response?.data?.code === 'EMAIL_UNVERIFIED')
        return 'verify'
      return false
    }
  }
  return {userId,check,clear}
})
