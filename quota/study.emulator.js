// Run via npm run test:meter after installing the quota dependencies.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const {getFirestore} = require('firebase-admin/firestore');

test('callable reserves once, settles valid responses, releases failures and never persists lesson text', async t => {
  assert.match(process.env.FIRESTORE_EMULATOR_HOST || '', /^127\.0\.0\.1:\d+$/);
  process.env.GCLOUD_PROJECT = 'demo-no-project';
  process.env.KNOWRA_STUDY_GEMINI_KEY = 'fake-local';
  const {knowraStudy} = require('./index');
  const db = getFirestore(require('../firebase.json').firestore[0].database);
  const uid = randomUUID();
  const meter = db.doc('studyMeters/' + uid);
  const account = db.doc('planAccounts/' + uid);
  const auth = {uid};
  const data = {id:randomUUID(),parts:[{text:'private-lesson'}],model:'gemini-3.1-flash-lite',maxOutput:512,json:true};
  const call = payload => knowraStudy.run({auth,data:payload});
  await assert.rejects(knowraStudy.run({data}), {code:'unauthenticated'});
  await assert.rejects(call(data), {code:'permission-denied'});
  await account.set({plan:'pro',playId:'test',product:'knowra_pro_ai',expires:Date.now()+28*86400000});
  let ok = true, calls = 0;
  t.mock.method(global, 'fetch', async url => {
    assert.match(url, /^https:\/\/generativelanguage\.googleapis\.com\//);
    if (url.endsWith(':countTokens')) return Response.json({totalTokens:128});
    calls++;
    return Response.json({candidates:[{finishReason:'STOP',content:{parts:[{text:ok ? '{"answer":"private-answer"}' : 'broken'}]}}],
      usageMetadata:{promptTokenCount:128,candidatesTokenCount:40}});
  });
  const results = await Promise.allSettled([call(data),call(data)]);
  assert.equal(results.filter(r => r.status === 'fulfilled').length, 1, JSON.stringify(results));
  assert.equal(results.find(r => r.status === 'rejected').reason.code, 'already-exists');
  assert.equal(calls,1);
  ok = false;
  await assert.rejects(call({...data,id:randomUUID()}), {code:'unavailable'});
  const state = (await meter.get()).data();
  assert.equal(state.spent,184000);
  assert.deepEqual(state.pending,{});
  const receipts = (await meter.collection('operations').get()).docs.map(doc => doc.data());
  assert.equal(receipts.length,2);
  assert.doesNotMatch(JSON.stringify([state, receipts]), /private-/);
  const view = await call({usageOnly:true});
  assert.deepEqual(Object.keys(view).sort(),['daily','monthly','nextDay','nextSlot','nextWeek','renews','sixHour','weekly']);
});

test('backup keys require auth, isolate accounts and survive reinstall', async () => {
  const {knowraBackupKey} = require('./index');
  const auth = {uid:randomUUID()};
  const data = {create:true};
  await assert.rejects(knowraBackupKey.run({data}), {code:'unauthenticated'});
  await assert.rejects(knowraBackupKey.run({auth,data:{}}), {code:'not-found'});
  const key = await knowraBackupKey.run({auth,data});
  assert.equal(Buffer.from(key.key,'base64').length,32);
  assert.deepEqual(await knowraBackupKey.run({auth,data:{}}),key);
  assert.notDeepEqual(await knowraBackupKey.run({auth:{uid:randomUUID()},data:{...data,uid:auth.uid}}),key);
});
require('node:test').after(() => getFirestore().terminate());
