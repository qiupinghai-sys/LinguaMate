<script setup lang="ts">
import {ref,computed,watch,onBeforeUnmount} from 'vue'
import {useRoute,useRouter} from 'vue-router'
import axios from 'axios'
import {api,resetToken} from './api'

const route=useRoute()
const router=useRouter()
const page=route.path.slice(1)
const login=page==='login', register=page==='register', verify=page==='verify-email'
const forgot=page==='forgot-password', reset=page==='reset-password'
const headings:Record<string,string>={
  login:'欢迎回来', register:'创建学习账号','forgot-password':'找回密码',
  'verify-email':'验证邮箱','reset-password':'设置新密码'
}
const email=ref(verify?sessionStorage.getItem('verifyAddress')??'':login?sessionStorage.getItem('signupEmail')??'':'')
const token=ref('')
const password=ref(''), confirmation=ref(''), show=ref(false)
const busy=ref(false), error=ref(''), notice=ref(''), done=ref(false)
if(login){
  notice.value=sessionStorage.getItem('signupNotice')??''
  sessionStorage.removeItem('signupEmail')
  sessionStorage.removeItem('signupNotice')
}
const retryAt=ref(0), now=ref(Date.now())
const remaining=computed(()=>Math.max(0,Math.ceil((retryAt.value-now.value)/1000)))
let timer:number | undefined
onBeforeUnmount(()=>window.clearInterval(timer))
watch(()=>route.hash,hash=>{
  if(!hash || (!verify&&!reset) || route.path!=='/'+page) return
  token.value=new URLSearchParams(hash.slice(1)).get('token')??''
  password.value=confirmation.value=''
  retryAt.value=0
  done.value=false
  error.value=''
  notice.value=''
  void router.replace({path:route.path,hash:''})
},{immediate:true})
if(verify&&!token.value){
  notice.value=sessionStorage.getItem('registrationMessage')??''
  sessionStorage.removeItem('registrationMessage')
}
const action=computed(()=>verify?(token.value?'verify':'resend'):page)
const labels:Record<string,string>={
  login:'登录',register:'创建账号',verify:'确认验证',resend:'重新发送验证邮件',
  'forgot-password':'发送重置邮件','reset-password':'保存新密码'
}
const messages:Record<string,string>={
  INVALID_CREDENTIALS:'邮箱或密码不正确，请重新输入。',EMAIL_IN_USE:'邮箱已注册，请登录或找回密码。',
  CSRF_INVALID:'页面已过期，请重新提交。',ACCOUNT_DISABLED:'此账号暂不可用。',
  VALIDATION_ERROR:'请检查邮箱格式和密码长度。',TOKEN_INVALID:'链接已失效或已使用，请重新申请。',
  RATE_LIMITED:'操作太频繁，请稍后再试。'
}
async function submit(){
  if(busy.value||remaining.value)return
  error.value=''
  notice.value=''
  if(register||reset){
    const length=Array.from(password.value).length
    if(length<6||length>64||!/[A-Za-z]/.test(password.value)||!/[0-9]/.test(password.value)){
      error.value='密码需为 6～64 个字符，至少包含一个英文字母和一个数字。'
      return
    }
    if(confirmation.value!==password.value){error.value='两次密码不一致。';return}
  }
  const payload=reset?{token:token.value,password:password.value}:verify&&token.value?
    {token:token.value}:forgot||verify?{email:email.value}:{email:email.value,password:password.value}
  busy.value=true
  try {
    const {data}=await api.post('/auth/'+action.value,payload)
    if(login){
      const next=route.query.next
      const dest=typeof next==='string' && /^\/[a-z]+(?:\/[a-z0-9-]+)*$/.test(next)
        && router.resolve(next).matched.some(r=>!r.meta.public && !r.redirect)?next:'/dashboard'
      await router.replace(dest)
    } else if(register){
      if(data.verificationRequired===false){
        sessionStorage.removeItem('verifyAddress')
        sessionStorage.removeItem('registrationMessage')
        sessionStorage.setItem('signupEmail',email.value)
        sessionStorage.setItem('signupNotice',data.message)
        await router.replace('/login')
        return
      }
      sessionStorage.setItem('verifyAddress',email.value)
      sessionStorage.setItem('registrationMessage',data.message)
      await router.replace('/verify-email')
    } else {
      notice.value=data.message
      if(reset||action.value==='verify'){
        done.value=true
        sessionStorage.removeItem('verifyAddress')
        resetToken()
      }
    }
  } catch(e){
    const code=axios.isAxiosError(e)?e.response?.data?.code:''
    if(code==='EMAIL_UNVERIFIED'){
      sessionStorage.setItem('verifyAddress',email.value)
      await router.replace('/verify-email')
    }else{
      error.value=messages[code]??'暂时无法完成操作，请稍后重试。'
      if(code==='TOKEN_INVALID')token.value=''
      if(code==='RATE_LIMITED' && axios.isAxiosError(e)){
        now.value=Date.now()
        retryAt.value=Date.parse(e.response?.data?.retryAt)||0
        window.clearInterval(timer)
        timer=window.setInterval(()=>{
          now.value=Date.now()
          if(!remaining.value)window.clearInterval(timer)
        },1000)
      }
    }
  } finally {
    password.value=''; confirmation.value=''; busy.value=false
  }
}
</script>

<template>
  <div class="account">
    <div class="brand"><span>あ</span>LinguaMate</div>
    <main>
      <div class="welcome">
        <small>日本語を、少しずつ。</small>
        <h1>{{headings[page]}}</h1>
        <p v-if="login">登录后继续你的日语练习。</p>
        <p v-if="register">使用邮箱和密码创建学习账号。</p>
        <p v-if="verify&&!done">{{token?'点击下方按钮验证邮箱。':'请打开最新的验证链接。重新发送后，旧链接会失效。'}}</p>
        <p v-if="forgot">输入账号邮箱，申请有效期为 30 分钟的重置链接。</p>
      </div>
      <p v-if="error" class="issue" role="alert">{{error}}</p>
      <p v-if="notice" class="note" role="status">{{notice}}</p>
      <RouterLink v-if="reset&&!token&&!done" to="/forgot-password">重置链接无效，重新申请 →</RouterLink>
      <form v-else-if="!done" @submit.prevent="submit" @keydown.enter="e=>{if(e.isComposing)e.preventDefault()}">
        <label v-if="!(verify&&token)&&!reset">电子邮箱
          <input v-model.trim="email" type="email" autocomplete="email" placeholder="name@example.com" required maxlength="254">
        </label>
        <template v-if="login||register||reset">
          <label>{{reset?'新密码':'密码'}}
            <input v-model="password" :type="show?'text':'password'" :autocomplete="login?'current-password':'new-password'" required>
          </label>
          <small v-if="!login">6～64 个字符，至少包含一个英文字母和一个数字。</small>
          <label v-if="!login">确认密码
            <input v-model="confirmation" :type="show?'text':'password'" autocomplete="new-password" required>
          </label>
          <div class="options">
            <label><input v-model="show" type="checkbox"> 显示密码</label>
            <RouterLink v-if="login" to="/forgot-password">忘记密码？</RouterLink>
          </div>
        </template>
        <button :disabled="busy || remaining>0">{{busy?'处理中…':remaining?remaining+' 秒后重试':labels[action]}}</button>
      </form>
      <div class="foot">
        <RouterLink v-if="login" to="/register">没有账号？创建账号</RouterLink>
        <RouterLink v-else to="/login">{{done?'前往登录':'返回登录'}}</RouterLink>
        <RouterLink v-if="register&&error" to="/forgot-password">找回密码</RouterLink>
      </div>
    </main>
  </div>
</template>

<style scoped>
.account{min-height:100dvh;padding:clamp(24px,6vh,72px) 16px;background:radial-gradient(ellipse at top,#d9eee4,transparent 65%),#f5f8f6}
.brand{justify-content:center;margin-bottom:24px}
main{max-width:440px;background:white;border-radius:24px;padding:clamp(22px,5vw,40px);box-shadow:0 12px 60px #1837320a}
small,p{color:#526e66}
h1{margin:4px 0;font-size:28px}
.welcome{margin-bottom:20px}
label{display:block;font-weight:600;margin-top:14px}
input:not([type=checkbox]){display:block;width:100%;font:inherit;font-weight:400;border:1px solid #bacec7;border-radius:10px;padding:11px 14px;margin:5px 0}
input[type=checkbox]{accent-color:#116454}
a{color:#116454;font-weight:600;display:inline-flex;align-items:center;min-height:44px}
a:hover{text-decoration:underline}
.options,.foot{display:flex;justify-content:space-between;align-items:center;font-size:15px}
.options label{margin:0;font-weight:400;padding:10px 0}
button{width:100%;margin-top:16px;font-weight:600}
button:disabled{opacity:.6}
.foot{margin-top:12px}
.issue,.note{padding:12px;border-radius:10px;background:#e7f5ee;margin-bottom:12px}
.issue{color:#942b2e;background:#fff2ee}
</style>
