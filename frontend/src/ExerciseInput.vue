<script setup lang="ts">
import type {Question} from './exercise'
import Blocks from './Blocks.vue'
defineProps<{q:Question}>()
const draft=defineModel<string>({required:true})
</script>
<template>
  <div class="exerciseInput">
    <div v-if="q.spec?.type==='PICTURE'" class="image" role="img" :aria-label="q.spec.alt">{{q.spec.picture}}</div>
    <p v-if="q.spec?.base">{{q.spec.base}} → <b>{{q.spec.target}}</b> <small v-if="q.spec.group">グループ {{q.spec.group}}</small></p>
    <small v-if="q.spec?.kanaOnly">かなで入力</small>
    <details v-if="q.spec?.hint"><summary>ヒント</summary>{{q.spec.hint}}</details>
    <Blocks v-if="q.spec?.type==='ORDER'||q.spec?.type==='PARTICLE'" :q="q" v-model="draft"/>
    <template v-else-if="q.kind==='SINGLE'">
      <label v-for="o in q.options" :key="o.id" :class="{picked:draft===o.id}">
        <input type="radio" name="choice" :value="o.id" v-model="draft"/> {{o.text}}
      </label>
    </template>
    <slot v-else/>
  </div>
</template>
<style scoped>
.image{text-align:center;font-size:64px;background:#eef7f2;border-radius:16px;margin:12px 0}
label{display:block;padding:14px;border:1px solid #c7dbd4;border-radius:12px;margin:10px 0;cursor:pointer}
.picked{background:#e5f5ee;border-color:#116454}
input{accent-color:#116454}
b{background:#ffebc3;border-radius:6px;padding:4px}
</style>
