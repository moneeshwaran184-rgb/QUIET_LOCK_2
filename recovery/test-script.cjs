// Run locally with Node. No outbound requests or real mail.
const fs=require('node:fs'),vm=require('node:vm'),crypto=require('node:crypto'),assert=require('node:assert/strict');
const props={KEY:crypto.randomUUID(),BOOK:'test'},mail=[],rows=[];
let now=Date.now();
class Clock extends Date {static now(){return now}}
const sheet={
 getRange:(r,c)=>({
  getValues:()=>[['Verified email','First verified (UTC)','Last verified (UTC)','Verifications']],
  createTextFinder:email=>({useRegularExpression(){return this},matchEntireCell(){return this},findNext(){
   const i=rows.findIndex(row=>row[0]===email);
   return i<0?null:{getRow:()=>i+2};
  }}),
  getValue:()=>rows[r-2][c-1],
  setValues:values=>rows[r-2].splice(c-1,2,...values[0])
 }),
 getLastRow:()=>rows.length+1,appendRow:row=>rows.push(row)
};
const ctx={
 Date:Clock,
 PropertiesService:{getScriptProperties:()=>({
  getProperty:k=>props[k],setProperty:(k,v)=>props[k]=v,setProperties:v=>Object.assign(props,v),
  deleteProperty:k=>delete props[k],getProperties:()=>({...props})
 })},
 Utilities:{getUuid:crypto.randomUUID,Charset:{UTF_8:'utf8'},
  computeHmacSha256Signature:(s,k)=>Array.from(crypto.createHmac('sha256',k).update(s).digest()),
  base64EncodeWebSafe:b=>Buffer.from(b).toString('base64url')},
 LockService:{getScriptLock:()=>({tryLock:()=>true,hasLock:()=>true,releaseLock(){}})},
 ContentService:{MimeType:{JSON:'json'},createTextOutput:s=>({setMimeType:()=>JSON.parse(s)})},
 MailApp:{getRemainingDailyQuota:()=>100,sendEmail:m=>mail.push(m)},
 SpreadsheetApp:{openById:()=>({getSheetByName:()=>sheet}),flush(){}}
};
vm.runInNewContext(fs.readFileSync(__dirname+'/Code.gs','utf8'),ctx);
const post=r=>ctx.doPost({postData:{contents:JSON.stringify(r)}});
const base={purpose:'register',email:'first@example.org',record:true,action:'send'};
const send=changes=>post({...base,...changes});
const check=(ticket,changes)=>post({...base,action:'verify',id:ticket.id,code:mail.at(-1).body.match(/\d{6}/)[0],...changes});
assert.equal(send({email:'=formula@example.org'}).status,'invalid');
const first=send();
assert.equal(first.status,'sent');
assert.equal(send().status,'limited');
assert.equal(rows.length,0);
assert.equal(check(first,{purpose:'reset'}).status,'expired');
assert.equal(check(first,{email:'second@example.org'}).status,'expired');
assert.equal(check(first).status,'verified');
assert.equal(check(first).status,'expired');
assert.equal(rows.length,1);
now+=61000;
assert.equal(check(send()).status,'verified');
assert.equal(rows[0][3],2);
now+=61000;
assert.equal(check(send({purpose:'reset'}),{purpose:'reset'}).status,'verified');
assert.equal(rows[0][3],2);
now+=61000;
assert.equal(check(send({record:false})).status,'verified');
assert.equal(rows[0][3],2);
now+=61000;
const fifth=send();
for(let i=0;i<5;i++)assert.equal(check(fifth,{code:'invalid'}).status,i===4?'expired':'wrong');
assert.equal(check(fifth).status,'expired');
now+=61000;
assert.equal(send().status,'limited');
now+=3600000;
const old=send();
now+=61000;
const replacement=send();
assert.equal(check(old).status,'expired');
now+=600001;
assert.equal(check(replacement).status,'expired');
now+=3600000;
ctx.purgeExpired();
assert.deepEqual(Object.keys(props).sort(),['BOOK','KEY']);
console.log('Passed: delivery mock, binding, replay, throttling, attempt limits, expiry, opt-in, deduplication, cleanup.');
