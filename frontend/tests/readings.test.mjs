import assert from 'node:assert/strict'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { reading, compareReading, prepareReadings, lockReading, displayProgress, readingComplete, readingProgress } from '../src/readings.ts'

await prepareReadings(fileURLToPath(new URL('../node_modules/kuromoji/dict/',import.meta.url)))

const example = 'これはかぎです。'

test('accepts equivalent spellings of かぎ without highlighting errors', () => {
  for (const heard of ['これは鍵です', 'これはカギです。', 'これはｶｷﾞです']) {
    assert.equal(reading(heard), reading(example))
    const diff = compareReading(example, heard)
    assert.ok(diff.pairs.every(pair => !pair.kind))
  }
})

test('still flags き in place of ぎ', () => {
  const heard = 'これはかきです'
  assert.notEqual(reading(heard), reading(example))
  assert.deepEqual(compareReading(example, heard).pairs.filter(pair => pair.kind),
    [{ target: 'ぎ', actual: 'き', kind: '違い' }])
})

test('uses dictionary readings beyond the original course vocabulary', () => {
  for (const [written,kana] of [
    ['図書館で勉強します。','としょかんでべんきょうします'],
    ['新幹線に乗ります。','しんかんせんにのります'],
    ['今、テレビを見ています。','いまてれびをみています'],
    ['今テレビを見ています','いまてれびをみています'],
    ['朝、６時に起きます。','あさろくじにおきます'],
    ['パンを2つください。','ぱんをふたつください'],
    ['学生が3人います。','がくせいがさんにんいます']
  ]) assert.equal(reading(written),kana)
})

test('all starter examples convert to kana', async () => {
  const { readFile } = await import('node:fs/promises')
  const course = JSON.parse(await readFile(new URL('../../content/starter.json',import.meta.url),'utf8'))
  for(const lesson of course.lessons){
    for(const {japanese} of lesson.examples)assert.match(reading(japanese),/^[ぁ-ゖー]+$/,japanese)
  }
})

test('live highlights follow the current recognition and preserve the prompt',()=>{
  const lit=(text,heard,live=true)=>readingProgress(text,heard,live).filter(p=>p.matched).map(p=>p.text).join('')
  assert.equal(lit(example,'これは'),'これは')
  assert.equal(lit(example,'これは鍵'),'これはかぎ')
  assert.equal(lit('これは鍵です。','これはかぎ'),'これは鍵')
  assert.equal(lit('はい、はい。','はい'),'はい、')
  assert.equal(lit(example,'これはかきです',false),'これはかです。')
  assert.equal(lit(example,'これは鍵です',false),example)
})

test('an extra nasal sound is visible even when every target kana is present',()=>{
  const prompt='新しいかばんが欲しいです。'
  const heard='新しい看板が欲しいです'
  const diff=compareReading(prompt,heard)
  assert.equal(diff.extra,'ん')
  const parts=readingProgress(prompt,heard,false)
  assert.equal(parts.map(p=>p.text).join(''),prompt)
  assert.equal(parts.filter(p=>!p.matched).map(p=>p.text).join(''),'かば')
  assert.equal(compareReading(example,'これはかきです').extra,undefined)
})

test('only a fully locked sentence passes, even when one kana is missing',()=>{
  assert.equal(readingComplete([]),false)
  const partial=lockReading('あいうえお','あいうえ',[],[])
  assert.equal(readingComplete(partial),false)
  assert.equal(readingComplete(lockReading('あいうえお','お',partial,partial)),true)
  assert.equal(readingComplete(lockReading('新しいかばんが欲しいです。','新しいカーが欲しいです',[],[])),false)
})

test('locked words survive revisions and a standalone correction',()=>{
  const sentence='新しいかばんが欲しいです。'
  const lit=locks=>displayProgress(sentence,locks).filter(p=>p.matched).map(p=>p.text).join('')
  const first=lockReading(sentence,'新しい',[],[])
  assert.equal(lit(first),'新しい')
  const revised=lockReading(sentence,'が欲しいです',[],first)
  assert.equal(lit(revised),'新しいが欲しいです。')
  assert.equal(readingComplete(revised),false)
  const fixed=lockReading(sentence,'鞄',revised,revised)
  assert.equal(lit(fixed),sentence)
  assert.equal(readingComplete(fixed),true)
})
test('one utterance can only lock one copy of a repeated kana',()=>{
  const first=lockReading('ここ','こ',[],[])
  assert.deepEqual(lockReading('ここ','こ',[],first),[true,false])
  assert.deepEqual(lockReading('ここ','こ',first,first),[true,true])
})
test('partial reading of a kanji word stays gray until the word is complete',()=>{
  const partial=lockReading('友達です','とも',[],[])
  assert.equal(displayProgress('友達です',partial)[0].matched,false)
  const full=lockReading('友達です','ともだち',[],partial)
  assert.equal(displayProgress('友達です',full)[0].matched,true)
})
