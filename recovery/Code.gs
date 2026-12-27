// QuietLock | Works in a standalone project or one bound to a private Google Sheet.
// Run setupQuietLock once from the editor. Never put script secrets in the APK.
const TAB = 'Registrations';
const HEADERS = ['Verified email', 'First verified (UTC)', 'Last verified (UTC)', 'Verifications'];
const MINUTE = 60000;

function setupQuietLock() {
  const props = PropertiesService.getScriptProperties();
  const saved = props.getProperty('BOOK');
  const book = saved ? SpreadsheetApp.openById(saved) :
    (SpreadsheetApp.getActiveSpreadsheet() || SpreadsheetApp.create('QuietLock registrations'));
  console.log('Private registration sheet ' + book.getUrl());
  const sheet = book.getSheetByName(TAB) || book.insertSheet(TAB);
  if (!sheet.getLastRow()) {
    sheet.getRange('A1:D1').setValues([HEADERS]);
  }
  checkHeaders_(sheet);
  sheet.setFrozenRows(1);
  sheet.getRange('A1:D1').setBackground('#233F64').setFontColor('#FFFFFF').setFontWeight('bold');
  sheet.setColumnWidth(1,320).setColumnWidths(2,2,200).setColumnWidth(4,145);
  sheet.getRange('A2:C').setNumberFormat('@');
  props.setProperty('BOOK',book.getId());
  if (!props.getProperty('KEY')) props.setProperty('KEY',Utilities.getUuid()+Utilities.getUuid());
  if (!ScriptApp.getProjectTriggers().some(t => t.getHandlerFunction()==='purgeExpired')) {
    ScriptApp.newTrigger('purgeExpired').timeBased().everyHours(1).create();
  }
  MailApp.getRemainingDailyQuota();
}

function checkHeaders_(sheet) {
  if (!sheet || sheet.getRange('A1:D1').getValues()[0].join('|')!==HEADERS.join('|'))
    throw Error('Check the Registrations tab and column names.');
}

function purgeExpired() {
  const lock=LockService.getScriptLock();
  if (!lock.tryLock(5000)) return;
  try {
    const p=PropertiesService.getScriptProperties(), all=p.getProperties();
    for (const k of Object.keys(all)) {
      if (/^(otp|limit):/.test(k) && JSON.parse(all[k]).until<=Date.now()) p.deleteProperty(k);
    }
  } finally {lock.releaseLock();}
}

function reply_(status, id) {
  return ContentService.createTextOutput(JSON.stringify({status:status,id:id||''}))
    .setMimeType(ContentService.MimeType.JSON);
}

function doPost(e) {
  const lock=LockService.getScriptLock();
  try {
    if (!e || !e.postData || e.postData.contents.length>1200) return reply_('invalid');
    const r=JSON.parse(e.postData.contents);
    if (typeof r.email!=='string' || r.email.length>254 ||
        !/^[a-z0-9][a-z0-9._%+'-]{0,63}@[a-z0-9-]+(?:\.[a-z0-9-]+)+$/.test(r.email) ||
        /[\r\n]/.test(r.email) || !['register','reset'].includes(r.purpose) ||
        !['send','verify'].includes(r.action)) return reply_('invalid');
    if (!lock.tryLock(6000)) return reply_('busy');
    const p=PropertiesService.getScriptProperties(), key=p.getProperty('KEY');
    if (!key || !p.getProperty('BOOK')) return reply_('unavailable');
    const mac=s=>Utilities.computeHmacSha256Signature(s,key,Utilities.Charset.UTF_8);
    const hashed=Utilities.base64EncodeWebSafe(mac('email:'+r.email));
    const bucket='otp:'+r.purpose+':'+hashed, now=Date.now();
    const codeFor=id=>{
      const b=mac('code:'+bucket+':'+id);
      const n=b.slice(0,4).reduce((a,v)=>a*256+(v&255),0);
      return String(n%1000000).padStart(6,'0');
    };
    if (r.action==='send') {
      const local='limit:'+hashed, global='limit:all';
      const read=k=>{
        const v=JSON.parse(p.getProperty(k)||'null');
        return v && v.until>now ? v : {until:now+60*MINUTE,count:0,last:0};
      };
      const a=read(local), g=read(global);
      if (a.count>=5 || (a.last && now-a.last<MINUTE) || g.count>=60 ||
          MailApp.getRemainingDailyQuota()<1) return reply_('limited');
      const id=Utilities.getUuid();
      const purpose=r.purpose==='reset'?'reset your QuietLock PIN':'verify your QuietLock email';
      for (const v of [a,g]) {v.count++;v.last=now;}
      p.setProperties({[local]:JSON.stringify(a),[global]:JSON.stringify(g)});
      MailApp.sendEmail({to:r.email,subject:'QuietLock verification code',name:'QuietLock',
        body:'Use '+codeFor(id)+' to '+purpose+'. This code expires in 10 minutes.\n\nDo not share this code. If you did not request it, ignore this email.'});
      p.setProperty(bucket,JSON.stringify({id:id,until:now+10*MINUTE,tries:5,
        record:r.purpose==='register' && r.record===true}));
      return reply_('sent',id);
    }
    const ticket=JSON.parse(p.getProperty(bucket)||'null');
    if (!ticket || ticket.id!==r.id || ticket.until<=now) return reply_('expired');
    if (typeof r.code!=='string' || r.code!==codeFor(ticket.id)) {
      if (--ticket.tries<=0) {p.deleteProperty(bucket);return reply_('expired');}
      p.setProperty(bucket,JSON.stringify(ticket));
      return reply_('wrong');
    }
    p.deleteProperty(bucket);
    if (ticket.record) record_(p.getProperty('BOOK'),r.email,now);
    return reply_('verified',ticket.id);
  } catch (_) {
    return reply_('unavailable');
  } finally {
    if (lock.hasLock()) lock.releaseLock();
  }
}

function record_(book,email,now) {
  const sheet=SpreadsheetApp.openById(book).getSheetByName(TAB);
  checkHeaders_(sheet);
  const last=sheet.getLastRow();
  const found=last>1 && sheet.getRange(2,1,last-1,1).createTextFinder(email)
    .useRegularExpression(false).matchEntireCell(true).findNext();
  const stamp=new Date(now).toISOString();
  if (found) {
    const row=found.getRow();
    sheet.getRange(row,3,1,2).setValues([[stamp,Number(sheet.getRange(row,4).getValue())+1]]);
  } else sheet.appendRow([email,stamp,stamp,1]);
  SpreadsheetApp.flush();
}
