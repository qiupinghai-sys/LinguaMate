<script setup lang="ts">
import {ref,onMounted,computed} from 'vue'
import {api} from './api'

const props=defineProps<{version:string,title:string}>()
const scene=ref(''),failed=ref(false)
const examples=[
  ['たいです','何が食べたいですか。','告诉同伴你想吃什么。','ラーメンが食べたいです。','我想吃拉面。'],
  ['をください','ご注文はお決まりですか。','向店员点一杯咖啡。','コーヒーを一杯ください。','请给我一杯咖啡。'],
  ['てもいいですか','いらっしゃいませ。','问店员能不能坐在这里。','ここに座ってもいいですか。','我可以坐这里吗？']
]
const cue=computed(()=>examples.find(e=>props.title.endsWith(e[0])))
async function load(){
  failed.value=false
  try{
    const {data}=await api.get('/scenarios',{params:{versionId:props.version}})
    scene.value=data.items.find((s:{code:string})=>s.code==='RESTAURANT')?.title??''
  }catch{failed.value=true}
}
onMounted(load)
</script>
<template>
  <div v-if="failed">场景暂时无法加载。 <button @click="load">重试</button></div>
  <details v-else-if="scene&&cue" class="scene">
    <summary>场景对话 · {{scene}}</summary>
    <p>用「{{title}}」试着说一句。{{cue[2]}}</p>
    <p class="line" lang="ja">{{cue[1]}}</p>
    <details><summary>查看参考回答</summary><p lang="ja">{{cue[3]}}</p>{{cue[4]}}</details>
  </details>
</template>
<style scoped>
.scene{background:#f4f8ef;border-radius:16px;padding:18px;margin:18px 0}
summary{cursor:pointer;color:#116454;font-weight:650}
p{margin:12px 0}
.line{font-size:19px;background:white;border-radius:12px;padding:14px}
</style>
