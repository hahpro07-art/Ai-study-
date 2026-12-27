const {test} = require('node:test');
const assert = require('node:assert/strict');
const {dailyLimit,activeCounts,pacificDay} = require('./budget');
const metric = (unit,n,dimensions={}) => ({metric:'generativelanguage.googleapis.com/generate_content_free_tier_requests',
  consumerQuotaLimits:[{unit,quotaBuckets:[{dimensions,effectiveLimit:String(n)}]}]});
test('daily project requests only and ambiguous limits fail closed', () => {
  const day = '1/d/{project}';
  assert.equal(dailyLimit([metric(day, 100),metric('1/min/{project}',5)]),100);
  assert.equal(dailyLimit([metric(day, 100),metric(day,200)]),null);
  assert.equal(dailyLimit([metric(day, -1)]),null);
  assert.equal(dailyLimit([metric(day, 40,{model:'flash'})],'pro'),null);
  assert.equal(dailyLimit([metric(day, 40,{model:'flash'})],'flash'),40);
});
test('one active UID per day and Pacific rollover', () => {
  assert.deepEqual(activeCounts(['a','a','b','c'],new Map([['b','plus'],['c','pro']])),{freeUsers:1,plusUsers:1,proUsers:1});
  assert.equal(pacificDay(new Date('2026-07-02T06:59:00Z')),'20260701');
  assert.equal(pacificDay(new Date('2026-07-02T07:00:00Z')),'20260702');
});
