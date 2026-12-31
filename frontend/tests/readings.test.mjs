import assert from 'node:assert/strict'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { reading, compareReading, prepareReadings } from '../src/readings.ts'

await prepareReadings(fileURLToPath(new URL('../node_modules/kuromoji/dict/',import.meta.url)))

const example = 'これはかぎです。'

test('accepts equivalent spellings of かぎ without highlighting errors', () => {
  for (const heard of ['これは鍵です', 'これはカギです。', 'これはｶｷﾞです']) {
    assert.equal(reading(heard), reading(example))
    const diff = compareReading(example, heard)
    assert.equal(diff.similarity, 100)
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
