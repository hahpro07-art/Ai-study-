const {test} = require('node:test');
const assert = require('node:assert/strict');
const {accountId,entitlement} = require('./subscription');
function sample(productId, basePlanId = 'monthly', state = 'ACTIVE') {
  return {subscriptionState:'SUBSCRIPTION_STATE_' + state,
    externalAccountIdentifiers:{obfuscatedExternalAccountId:accountId('a')},
    lineItems:[{productId,offerDetails:{basePlanId},expiryTime:new Date(2000).toISOString()}]};
}
test('all eight combinations separate app access and AI', () => {
  for (const tier of ['plus','pro']) for (const ai of ['', '_ai']) for (const period of ['monthly','yearly']) {
    const result = entitlement(sample('knowra_' + tier + ai, period), 'a', 1000);
    assert.equal(result.plan, ai ? tier : 'free');
    assert.equal(result.tier, tier);
    assert.equal(result.period, period);
  }
});
test('reject wrong account, expired, held, pending or unknown plans', () => {
  assert.throws(() => entitlement(sample('knowra_plus'),'b',0));
  assert.equal(entitlement(sample('knowra_pro'),'a',2000),null);
  for (const state of ['ON_HOLD','PENDING','EXPIRED','PAUSED'])
    assert.equal(entitlement(sample('knowra_pro','monthly',state),'a',1000),null);
  assert.equal(entitlement(sample('knowra_pro','weekly'),'a',1000),null);
  assert.equal(entitlement(sample('unknown'),'a',1000),null);
});
test('cancellation preserves paid term and grace period remains eligible', () => {
  for (const state of ['CANCELED','IN_GRACE_PERIOD'])
    assert.equal(entitlement(sample('knowra_plus_ai','monthly',state),'a',1000).plan,'plus');
});
