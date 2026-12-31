const {chromium}=require('playwright-core'),assert=require('node:assert/strict'),fs=require('fs')
const pool=require('../../backend/src/test/resources/phase4-pool.json')
const dir='docs/ui/phase4'
fs.mkdirSync(dir,{recursive:true})
const server=require('http').createServer((req,res)=>{
 let path=/^\/assets\/[\w.-]+$/.test(req.url)?req.url:'/index.html'
 res.setHeader('Content-Type',path.endsWith('.js')?'text/javascript':path.endsWith('.css')?'text/css':'text/html')
 res.end(fs.readFileSync('frontend/dist'+path))
})
;(async()=>{
 const browser=await chromium.launch({channel:'chrome',headless:true})
 try{
 server.listen(0,'127.0.0.1')
 await require('events').once(server,'listening')
 const base='http://127.0.0.1:'+server.address().port
 const p=await browser.newPage({viewport:{width:375,height:812}})
 p.setDefaultTimeout(3300)
 p.on('pageerror',e=>{console.error(e);process.exitCode=1})
 let i=0,answer
 await p.route('**/api/v1/**',r=>{
  const path=new URL(r.request().url()).pathname.slice(7)
  if(path.endsWith('/answers')){answer=r.request().postDataJSON().answer;return r.abort()}
  const {spec,prompt,kind,options}=pool[i]
  const data=path==='/me'?{id:'1'}:path==='/auth/csrf'?{token:'test'}:{
    session:{id:'42',courseId:'13',versionId:'13',title:'第13課',status:'IN_PROGRESS',mode:'SHORT',questionCount:1,gradedCount:0},
    selection:{mode:'SHORT',size:3},speaking:[],attempts:[{question:{spec,prompt,kind,options,id:'1'},status:'UNANSWERED'}]}
  return r.fulfill({json:data})
 })
 const click=s=>p.locator(s).first().click()
 for(i=0;i<7;i++){
  const {spec,answers}=pool[i]
  await p.goto(base+'/courses/13/practice/42')
  const submit=p.locator('button[type=submit]')
  await submit.waitFor()
  assert.ok(await submit.isDisabled())
  if(i===0)await click('input[type=radio]')
  else if(i===2){
    await click('[aria-label="空欄 2"]');await click('button:text-is("に")')
    assert.ok(await submit.isDisabled())
    await click('button:text-is("が")')
  }else if(i===5){
    await click('.blocks>button');await click('.line button')
    assert.equal(await p.locator('.line button').count(),0)
    await click('.blocks>button');await click('button:text-is("リセット")')
    for(let n=0;n<5;n++)await p.locator('.blocks>button').nth(n).click()
  }else{
    if(i===6)await p.getByRole('img',{name:spec.alt}).waitFor()
    await p.fill('textarea',answers[0])
  }
  assert.ok(await submit.isEnabled())
  assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth))
  await p.screenshot({path:dir+'/'+spec.type+'.png'})
  await submit.click()
  await p.locator('.practice [role=alert]').waitFor()
  assert.equal(answer,answers[0])
  assert.ok(await submit.isEnabled())
  console.log(spec.type,'OK')
 }
 }finally{await browser.close();server.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
