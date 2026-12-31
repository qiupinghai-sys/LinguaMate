const {chromium}=require('playwright-core'),assert=require('node:assert/strict'),fs=require('fs')
const lessons=require('../../content/starter.json').lessons.map((l,i)=>({...l,id:String(i+1),versionId:String(i+1),status:'NOT_STARTED'}))
const dir='docs/ui/phase3'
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
 let mode=''
 await p.route('**/api/v1/**',r=>{
 let path=new URL(r.request().url()).pathname.slice(7)
 if(path==='/practice-sessions/42')return r.fulfill({json:{
   session:{id:'42',title:'週末の予定',courseId:'13',versionId:'13',status:'IN_PROGRESS',questionCount:10,gradedCount:0},
   attempts:Array.from({length:10},(_,i)=>({status:'UNANSWERED',question:{id:String(i+1),kind:'SENTENCE',prompt:'「〜たいです」を使って、週末の予定を書きましょう。',options:[]}})),speaking:[]}})
 if(path.endsWith('/answers'))return r.abort()
 if(mode==='offline'&&path==='/me')return r.abort()
 if(mode==='error'&&path==='/courses')return r.abort()
 let data=({'/me':{id:'1'},'/auth/csrf':{token:'test'},'/courses':{items:mode==='empty'?[]:lessons,total:mode==='empty'?0:25},'/courses/categories':{items:['初級Ⅰ']},'/courses/13':{course:lessons[12]},'/courses/13/start':{status:'IN_PROGRESS'},'/me/study-progress':null,'/me/progress':{}})[path]??{items:[],total:0}
 return r.fulfill({json:data})
 })
 const go=path=>p.goto(base+path)
 const click=s=>p.locator(s).first().click()
 const wait=s=>p.locator(s).first().waitFor()
 await go('/dashboard')
 await wait('.cta')
 assert.equal(await p.locator('.cta').getAttribute('href'),'/courses/1')
 await click('nav a[href="/courses"]')
 await click('.map a[href="/courses/13"]')
 await click('a[href*="unit=2"]')
 await click('button:text-is("泳ぎ")')
 await wait('text=正解')
 await p.reload()
 await click('.return')
 await wait('a[href*="unit=2"]:has-text("完了")')
 await click('a[href*="unit=2"]')
 await wait('.quiz')
 console.log('navigation & refresh OK')
 await click('button:text-is("中文")')
 await wait('text=我想在河里游泳。')
 await click('.return')
 await click('a[href*="unit=words"]')
 await click('button:has-text("保存")')
 await click('button:has-text("覚えた")')
 await click('button[aria-label="グループ 3"]')
 await p.reload()
 await wait('text=寂しい')
 await click('nav a[href="/review"]')
 await click('a[href="/saved"]')
 await click('.entry')
 await wait('.readingCard')
 assert.equal(await p.locator('.face strong').innerText(),'遊びます')
 await p.addInitScript(()=>{if(location.search.includes('silent'))Object.defineProperty(window,'speechSynthesis',{value:undefined})})
 await go('/courses/13?unit=1&silent')
 await wait('.face strong')
 assert.equal(await p.locator('.readingCard button:has-text("聞く")').count(),0)
 console.log('cards OK')
 const shot=async name=>{
  const overflow=await p.evaluate(()=>document.documentElement.scrollWidth-innerWidth)
  assert.ok(overflow<=0,name+' overflow '+overflow)
  await p.screenshot({path:dir+'/'+name+'.png'})
 }
 for(const [w,h] of [[320,640],[375,812],[390,844],[430,932],[1280,800]]){
  await p.setViewportSize({width:w,height:h})
  for(const [name,url,el] of [['home','/dashboard','.cta'],['map','/courses','.mapItem'],['lesson','/courses/13','.banner'],['grammar','/courses/13?unit=2','.face'],['word','/courses/13?unit=words','.face'],['training','/training','.links'],['review','/review','.reviews'],['profile','/profile','a[href="/settings"]'],['write','/courses/13/practice/42','textarea']]){
   await go(url);await wait(el);await p.evaluate(()=>scrollTo(0,0))
   await shot(w+'-'+name)
  }
  await p.fill('textarea','川で泳ぎたいです')
  if(w<768)await p.setViewportSize({width:w,height:h-280})
  await p.locator('button[type=submit]').evaluate(el=>el.scrollIntoView({block:'end'}))
  const visible=await p.evaluate(()=>['textarea','button[type=submit]'].every(q=>{
    const e=document.querySelector(q),b=e.getBoundingClientRect()
    return b.top>=0&&b.bottom<=innerHeight+1&&e.contains(document.elementFromPoint(b.x+10,b.y+15))
  }))
  assert.ok(visible,w+' input visibility')
  await shot(w+'-input')
  await click('button[type=submit]')
  await wait('.practice [role=alert]')
  assert.equal(await p.inputValue('textarea'),'川で泳ぎたいです')
  await p.fill('textarea','')
  console.log(w,'OK')
 }
 await p.setViewportSize({width:375,height:812})
 for(const status of ['empty','error']){
  mode=status;await go('/dashboard');await wait('[role=alert]');await shot(status)
  mode='';await click('button:has-text("再試行")');await wait('.cta')
 }
 mode='offline'
 await go('/courses/13?unit=2')
 await wait('button:text-is("再接続")')
 await shot('offline')
 mode=''
 await click('button:text-is("再接続")')
 await wait('.face')
 const client=await p.context().newCDPSession(p)
 await client.send('Emulation.setSafeAreaInsetsOverride',{insets:{bottom:34,top:24}})
 await go('/courses/13/practice/42')
 await wait('textarea')
 await p.evaluate(()=>scrollTo(0,document.body.scrollHeight))
 assert.ok(await p.evaluate(()=>parseInt(getComputedStyle(document.querySelector('nav')).paddingBottom)>=34&&
 document.querySelector('button[type=submit]').getBoundingClientRect().bottom<=document.querySelector('nav').getBoundingClientRect().top))
 await shot('safe-area')
 console.log('recovery and safe area OK')
 }finally{await browser.close();server.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
