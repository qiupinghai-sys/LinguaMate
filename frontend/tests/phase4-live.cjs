// Run from the repository root with TEST_DB_USER and TEST_DB_PASSWORD for localhost MySQL.
const {chromium}=require('playwright-core')
const assert=require('node:assert/strict'),fs=require('node:fs'),crypto=require('node:crypto')
const {spawn,execFileSync}=require('node:child_process')
const db='lm_p4_'+crypto.randomBytes(5).toString('hex')
const dir='.local/'+db
fs.mkdirSync(dir,{recursive:true})
const book=require('../../content/starter.json'),lesson=book.lessons[12]
lesson.questions=require('../../backend/src/test/resources/phase4-pool.json')
lesson.plan=require('../../backend/src/test/resources/phase2-plan.json')
lesson.plan.links=lesson.questions.map(q=>[q.spec.type==='SINGLE'?'hoshii':'tai'])
fs.mkdirSync('docs/ui/phase4',{recursive:true})
lesson.plan.tasks=[]
lesson.plan.assets=[]
book.lessons=[lesson]
fs.writeFileSync(dir+'/book.json',JSON.stringify(book))
assert.ok(process.env.TEST_DB_USER&&process.env.TEST_DB_PASSWORD)
const env={...process.env,SPRING_DATASOURCE_USERNAME:process.env.TEST_DB_USER,
 SPRING_DATASOURCE_PASSWORD:process.env.TEST_DB_PASSWORD,
 SPRING_DATASOURCE_URL:'jdbc:mysql://127.0.0.1:3306/'+db+'?createDatabaseIfNotExist=true'}
const jar=['-jar','backend/target/linguamate-0.1.0-SNAPSHOT.jar','--spring.profiles.active=dev','--app.mail.mode=local','--server.address=127.0.0.1','--DEV_SKIP_EMAIL_VERIFICATION=true']
const log=fs.openSync(dir+'/server.log','a')
const options={env,stdio:['ignore',log,log],windowsHide:true}
console.log('Fixture schema:',db)
execFileSync('java',[...jar,'--spring.main.web-application-type=none','--catalog.publish=true','--catalog.file='+dir+'/book.json'],options)
const server=spawn('java',[...jar,'--server.port=0'],options)
;(async()=>{
 let web,browser
 try{
  let port
  for(let i=0;i<90&&!port;i++){
   await new Promise(r=>setTimeout(r,500))
   port=fs.readFileSync(dir+'/server.log','utf8').match(/Tomcat started on port (\d+)/)?.[1]
   if(server.exitCode!==null)break
  }
  assert.ok(port,'See '+dir+'/server.log')
  const {preview}=await import('vite')
  web=await preview({root:'frontend',configFile:false,preview:{host:'127.0.0.1',port:0,proxy:{'/api':'http://127.0.0.1:'+port}}})
  const base='http://127.0.0.1:'+web.httpServer.address().port
  browser=await chromium.launch({channel:'chrome',headless:true})
  const p=await browser.newPage({viewport:{width:390,height:844}})
  p.setDefaultTimeout(5000)
  const get=async path=>{
    const r=await p.request.get(base+'/api/v1'+path)
    assert.ok(r.ok(),path+' '+r.status())
    return r.json()
  }
  const auth=async (path,data)=>{
    const {token}=await get('/auth/csrf')
    const r=await p.request.post(base+'/api/v1/auth/'+path,{data,headers:{'X-CSRF-Token':token}})
    assert.ok(r.ok(),path+' '+r.status())
  }
  const account={email:'pilot@example.invalid',password:'Aa1'+crypto.randomUUID()}
  await auth('register',account);await auth('login',account)
  const course=(await get('/courses')).items[0]
  const home=base+'/courses/'+course.id
  const click=t=>p.getByRole('button',{name:t}).first().click()
  const enter=async t=>{await p.fill('textarea',t);await click('回答する')}
  p.on('pageerror',e=>{console.error(e);process.exitCode=1})
  await p.goto(home)
  await click('作文トレーニング')
  await enter('コーヒーがほしいです')
  await click('もう一度解く')
  await enter('コーヒーが飲みたいです')
  await p.locator('.summary').waitFor()
  assert.match(await p.locator('.summary').innerText(),/初回正解\s*0 \/ 1/)
  assert.match(await p.locator('.mastery').innerText(),/1 \/ 1/)
  await p.locator('.mastery').getByText(/たいです/).waitFor()
  await p.screenshot({path:'docs/ui/phase4/skill-result.png'})
  console.log('retry and independent score OK')
  await p.goto(home)
  await click('ミニ練習')
  await p.locator('.exerciseInput').waitFor()
  const short=p.url()
  await p.goto(home);await click('ミニ練習');await p.locator('.exerciseInput').waitFor()
  assert.equal(p.url(),short)
  console.log('short resume OK')
  await p.goto(home);await click('総合テスト')
  await enter('たいです')
  await p.locator('article>small').filter({hasText:'2 / 10'}).waitFor()
  const exam=p.url()
  await auth('logout',{});await auth('login',account)
  await p.goto(base+'/dashboard');await p.locator('.cta').click()
  await p.locator('article>small').filter({hasText:'2 / 10'}).waitFor()
  assert.equal(p.url(),exam)
  for(let n=2;n<=10;n++){
    await p.locator('article>small').filter({hasText:n+' / 10'}).waitFor()
    await enter('たいです')
  }
  await p.locator('.summary').waitFor()
  await click('レッスンを完了')
  await p.locator('.summary').getByText(/このレッスンは完了/).waitFor()
  await p.reload()
  await p.locator('.summary').waitFor()
  await p.locator('.mastery').getByText(/たいです/).waitFor()
  await p.screenshot({path:'docs/ui/phase4/exam-result.png'})
  console.log('10 questions, same account sign-in, completion, results OK')
 }finally{
  if(browser)await browser.close()
  if(web)web.httpServer.close()
  server.kill()
 }
})().catch(e=>{console.error(e);process.exitCode=1})
