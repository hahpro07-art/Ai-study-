'use strict';
const {createHash} = require('node:crypto');
const digest = value => createHash('sha256').update(value).digest('hex');
const accountId = uid => digest('knowra-play-v1:' + uid);

function entitlement(data, uid, now = Date.now()) {
  if (data.externalAccountIdentifiers?.obfuscatedExternalAccountId !== accountId(uid))
    throw new Error('Account mismatch');
  const valid = ['SUBSCRIPTION_STATE_ACTIVE', 'SUBSCRIPTION_STATE_IN_GRACE_PERIOD',
    'SUBSCRIPTION_STATE_CANCELED'].includes(data.subscriptionState);
  const item = data.lineItems?.find(i => /^knowra_(plus|pro)(_ai)?$/.test(i.productId) &&
    ['monthly', 'yearly'].includes(i.offerDetails?.basePlanId) && Date.parse(i.expiryTime) > now);
  if (!valid || !item) return null;
  const [, tier, ai] = item.productId.split('_');
  return {product: item.productId, tier, period: item.offerDetails.basePlanId,
    plan: ai === 'ai' ? tier : 'free', expires: Date.parse(item.expiryTime)};
}
module.exports = {digest, accountId, entitlement};
