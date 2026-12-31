import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import Shell from './Shell.vue'
import AuthPage from './AuthPage.vue'
import {api, useSession} from './api'
import './style.css'

const app = createApp(App)
app.use(createPinia())
const session = useSession()
const auth = ['login','register','verify-email','forgot-password','reset-password']
const learning = ['dashboard','courses','courses/:courseId','courses/:courseId/practice/:sessionId',
  'results/:sessionId','review','conversation/:conversationId','conversation/:conversationId/review',
  'profile','training','saved','history','mistakes','settings']

const router = createRouter({
  history: createWebHistory(),
  scrollBehavior(to,from,saved){if(to.path!==from.path||to.query.unit!==from.query.unit)return saved??{top:0}},
  routes: [
    {path:'/',redirect:'/dashboard'},
    {path:'/offline',component:()=>import('./Offline.vue'),meta:{public:true}},
    {path:'/conversation',redirect:'/courses'},
    ...auth.map(name=>({path:'/'+name,component:AuthPage,meta:{public:true}})),
    ...learning.map(name=>({path:'/'+name,component:Shell})),
    ...(import.meta.env.DEV?[{path:'/preview',component:Shell,meta:{public:true,preview:true}}]:[]),
    {path:'/:pathMatch(.*)*',redirect:'/'}
  ]
})
router.beforeEach(async to=>{
  if (to.meta.public) return true
  const result = await session.check()
  if(result==='unavailable')return {path:'/offline',query:{next:to.fullPath}}
  if (result === 'verify') return '/verify-email'
  if (result === true) return true
  return {path:'/login',query:{next:to.fullPath}}
})
api.interceptors.response.use(r=>r,error=>{
  const {status,data} = error.response ?? {}
  if (status===401 || data?.code==='EMAIL_UNVERIFIED') {
    session.clear()
    if (!router.currentRoute.value.meta.public && error.config?.url!=='/me')
      void router.replace(data?.code==='EMAIL_UNVERIFIED'?'/verify-email':'/login')
  }
  return Promise.reject(error)
})
app.use(router).mount('#app')
