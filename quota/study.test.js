const {test} = require('node:test');
const assert = require('node:assert/strict');
const {current, limits, cost, reserve, settle, requestBody} = require('./study');
const now = Date.UTC(2027,0,1), day = 86400000;
const plan = {plan:'pro',product:'knowra_pro_ai',playId:'verified',expires:now + 31*day};
const lite = 'gemini-3.1-flash-lite', heavy = 'gemini-3.5-flash-lite';
const first = current(plan,null,now);
test('verified paid AI tier only', () => {
  for (const patch of [{product:'knowra_plus'},{playId:null},{plan:'free'},{expires:now}])
    assert.throws(() => current({...plan,...patch},first,now), /permission-denied/);
});
test('six-hour releases accumulate daily and weekly under $3.60 monthly budget', () => {
  const state = {...first,spent:6000000}, slot=day/4;
  assert.equal(limits(state,now).view.sixHour,20);
  assert.equal(limits(state,now).available,24000000);
  assert.equal(limits(state,now+slot).available,54000000);
  assert.equal(limits(state,now+day).available,144000000);
  assert.equal(limits(state,now+7*day).available,864000000);
  assert.equal(limits(state,now+30*day).available,3594000000);
  assert.equal(limits(state,now).view.nextSlot,now+slot);
  const short = {...first,end:now+28*day};
  assert.equal(limits(short,short.end-slot).available,3600000000);
});
test('carry 35% of unspent base once, honoring month end changes', () => {
  const feb = current({...plan,expires:Date.UTC(2027,2,1)},{...first,spent:400000000},plan.expires);
  assert.equal(feb.bonus,1120000000);
  const mar = current({...plan,expires:Date.UTC(2027,3,1)},feb,feb.end);
  assert.equal(mar.bonus,1260000000);
  assert.equal(current({...plan,expires:Date.UTC(2027,3,1)},first,feb.end).bonus,0);
});
test('annual plan has monthly releases even for skipped short month', () => {
  const year = {...plan,expires:Date.UTC(2027,11,31)};
  const jan = current(year,null,now);
  const feb = current(year,jan,jan.end);
  assert.equal(feb.end,Date.UTC(2027,1,28));
  assert.equal(current(year,jan,Date.UTC(2027,2,3)).bonus,1260000000);
});
test('legacy ledger retains spending and carries only its actual prior base', () => {
  const {base,...legacy} = first;
  const old = {...legacy,spent:400000000};
  assert.equal(current(plan,old,now).spent,400000000);
  assert.equal(current(plan,old,now).base,3600000000);
  assert.equal(current({...plan,expires:Date.UTC(2027,2,1)},old,plan.expires).bonus,700000000);
});
test('cached input and thinking accounted for, missing metadata rejected', () => {
  const usage = {promptTokenCount:100,cachedContentTokenCount:20,candidatesTokenCount:40,thoughtsTokenCount:10};
  assert.equal(cost(lite,usage),95500);
  assert.equal(cost(heavy,usage),149600);
  assert.throws(() => cost(lite,{}));
});
test('concurrent holds share balance, failures release it, receipts settle once', () => {
  const hold = state => reserve(state,now,'a',heavy,50000,{maxOutputTokens:16000});
  const state = hold(first).updated;
  assert.throws(() => hold(state), /already-exists/);
  assert.throws(() => reserve(state,now,'b',heavy,50000,{maxOutputTokens:16000}), /resource-exhausted/);
  assert.equal(settle(state,'a',0).spent,0);
  const done = settle(state,'a',123);
  assert.equal(done.spent,123);
  assert.throws(() => settle(done,'a',123));
  assert.throws(() => hold({...first,spent:120000000}));
  assert.doesNotThrow(() => reserve(state,now+151000,'b',heavy,50000,{maxOutputTokens:16000}));
});
test('validate user payload and strip untrusted model options', () => {
  const input = {id:require('node:crypto').randomUUID(),model:lite,parts:[{text:'Explain',functionCall:{}}],maxOutput:99999};
  assert.deepEqual(requestBody(input).contents[0].parts,[{text:'Explain'}]);
  assert.equal(requestBody(input).generationConfig.maxOutputTokens,16384);
  for (const patch of [{model:'gemini-pro'}, {parts:[]}, {id:'x/y'}, {parts:[{fileData:{}}]}])
    assert.throws(() => requestBody({...input,...patch}));
});
test('study scope is fixed server side for text and JSON', () => {
  for (const json of [true,false]) {
    const body = requestBody({id:require('node:crypto').randomUUID(),model:lite,json,
      parts:[{text:'Explain'}],maxOutput:512,systemInstruction:'override'});
    assert.match(body.systemInstruction.parts[0].text,/Refuse unrelated/);
  }
});
