<script setup lang="ts">
import {useRoute,useRouter} from 'vue-router'
import {ref} from 'vue'
const route=useRoute(),router=useRouter(),busy=ref(false)
async function retry(){
  if(busy.value)return
  busy.value=true
  const next=String(route.query.next||'')
  try{await router.replace(/^\/(?!\/)/.test(next)?next:'/dashboard')}
  finally{busy.value=false}
}
</script>
<template>
  <main><section role="alert"><h3>接続できません</h3><p>通信環境を確認してください。</p>
    <button :disabled="busy" @click="retry">{{busy?'接続中…':'再接続'}}</button>
  </section></main>
</template>
