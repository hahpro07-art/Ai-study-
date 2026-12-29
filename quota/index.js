'use strict';
const {onSchedule} = require('firebase-functions/v2/scheduler');
const {initializeApp, applicationDefault} = require('firebase-admin/app');
const {getFirestore, FieldValue} = require('firebase-admin/firestore');
const {dailyLimit, activeCounts, pacificDay} = require('./budget');
const credential = applicationDefault();
const app = initializeApp({credential});
const db = getFirestore(app, 'ai-studio-android-aistudy-a3321980-094a-4876-9933-4571184c008b');

async function googleDailyLimit(config) {
  const project = process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT;
  if (!project) throw new Error('Missing project');
  const {access_token} = await credential.getAccessToken();
  const headers = {Authorization: 'Bearer ' + access_token};
  const meta = await fetch('https://cloudresourcemanager.googleapis.com/v3/projects/' + encodeURIComponent(project), {headers});
  if (!meta.ok) throw new Error('Project metadata HTTP ' + meta.status);
  const {name} = await meta.json();
  if (!/^projects\/\d+$/.test(name)) throw new Error('Invalid project metadata');
  const metrics = [];
  let token;
  do {
    const url = new URL('https://serviceusage.googleapis.com/v1beta1/' + name + '/services/generativelanguage.googleapis.com/consumerQuotaMetrics');
    url.searchParams.set('view', 'FULL');
    if (token) url.searchParams.set('pageToken', token);
    const response = await fetch(url, {headers, signal: AbortSignal.timeout(15000)});
    if (!response.ok) throw new Error('Service Usage HTTP ' + response.status);
    const data = await response.json();
    metrics.push(...(data.metrics || []));
    token = data.nextPageToken;
  } while (token);
  return dailyLimit(metrics, config.model, config.metric);
}

exports.refreshKnowraPreview = onSchedule({schedule: 'every 60 minutes', maxInstances: 1, timeoutSeconds: 300}, async () => {
  const ref = db.doc('planConfig/preview');
  const snapshot = await ref.get();
  const config = snapshot.data() || {};
  if (config.sync !== true) return;
  const today = pacificDay(new Date());
  const active = await db.collectionGroup('days').where('day', '==', today).select('used').get();
  const users = active.docs.filter(d => d.ref.path.startsWith('previewUsage/') && d.ref.path.split('/').length === 4 &&
    d.id === today && d.get('used') > 0).map(d => d.ref.parent.parent.id);
  const plans = new Map();
  for (let i = 0; i < users.length; i += 200) {
    const docs = await db.getAll(...users.slice(i, i + 200).map(uid => db.collection('planAccounts').doc(uid)));
    for (const doc of docs) plans.set(doc.id, (doc.get('expires') ?? Infinity) > Date.now() ? doc.get('plan') : 'free');
  }
  let limit = null;
  try { limit = await googleDailyLimit(config); }
  catch (error) { console.warn('Quota unavailable', error.message); }
  const update = {checkedAt: FieldValue.serverTimestamp(), activeDay: today,
    activeUsers: users.length, quotaVerified: limit !== null};
  if (users.length) Object.assign(update, activeCounts(users, plans));
  if (limit !== null) Object.assign(update, {dailyRequests: limit, verifiedAt: FieldValue.serverTimestamp()});
  await ref.update(update, {lastUpdateTime: snapshot.updateTime});
});

const {onCall, HttpsError} = require('firebase-functions/v2/https');
const {onMessagePublished} = require('firebase-functions/v2/pubsub');
const {digest, accountId, entitlement} = require('./subscription');
const packageName = 'com.aistudio.studycompanion.kxmvrt';
const publisher = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' + packageName;

// Mint a short-lived token for a dedicated Play service account. No key files in the app.
async function playRequest(path, acknowledge = false) {
  const service = process.env.PLAY_SERVICE_ACCOUNT;
  if (!service) throw new HttpsError('failed-precondition', 'Play unavailable');
  const {access_token} = await credential.getAccessToken();
  const auth = await fetch('https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' +
    encodeURIComponent(service) + ':generateAccessToken', {
    method: 'POST', headers: {Authorization: 'Bearer ' + access_token, 'Content-Type': 'application/json'},
    body: JSON.stringify({scope: ['https://www.googleapis.com/auth/androidpublisher']}),
    signal: AbortSignal.timeout(10000)
  });
  if (!auth.ok) throw new Error('Play identity unavailable');
  const {accessToken} = await auth.json();
  const response = await fetch(publisher + path, {
    method: acknowledge ? 'POST' : 'GET', body: acknowledge ? '{}' : undefined,
    headers: {Authorization: 'Bearer ' + accessToken, 'Content-Type': 'application/json'},
    signal: AbortSignal.timeout(12000)
  });
  if (!response.ok) throw new Error('Publisher HTTP ' + response.status);
  if (!acknowledge) return response.json();
}

async function reconcile(uid, token) {
  const id = digest(token);
  const record = db.collection('playReceipts').doc(id);
  const account = db.collection('planAccounts').doc(uid);
  const encoded = encodeURIComponent(token);
  const data = await playRequest('/purchases/subscriptionsv2/tokens/' + encoded);
  const grant = entitlement(data, uid);
  await db.runTransaction(async tx => {
    const [receipt, current] = await Promise.all([tx.get(record), tx.get(account)]);
    if (receipt.exists && receipt.get('uid') !== uid) throw new Error('Invalid receipt owner');
    if (!grant) {
      if (current.get('playId') === id) tx.set(account, {plan:'free', playId:null, product:null,
        tier:null, period:null, expires:0}, {merge:true});
      return;
    }
    if (current.get('playId') && current.get('playId') !== id && current.get('expires') > Date.now() &&
        (!data.linkedPurchaseToken || digest(data.linkedPurchaseToken) !== current.get('playId')))
      throw new Error('Conflicting subscription');
    tx.set(record, {uid, token});
    tx.set(account, {...grant, playId:id}, {merge:true});
  });
  if (grant && data.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_PENDING') {
    await playRequest('/purchases/subscriptions/' + grant.product + '/tokens/' + encoded + ':acknowledge', true);
  }
  return grant?.product || null;
}

exports.knowraSubscription = onCall({enforceAppCheck:true}, async request => {
  const uid = request.auth?.uid;
  if (!uid) throw new HttpsError('unauthenticated', 'Sign in');
  const token = request.data?.token;
  const account = accountId(uid);
  if (token != null) {
    if (typeof token !== 'string' || !token || token.length > 4096)
      throw new HttpsError('invalid-argument', 'Invalid purchase');
    return {account, product: await reconcile(uid, token)};
  }
  const current = await db.collection('planAccounts').doc(uid).get();
  if (current.get('playId')) {
    const receipt = await db.collection('playReceipts').doc(current.get('playId')).get();
    const product = await reconcile(uid, receipt.get('token'));
    if (product) return {account, product};
  }
  if (process.env.PLAY_CHECKOUT_ENABLED !== 'true' || !process.env.PLAY_SERVICE_ACCOUNT)
    throw new HttpsError('failed-precondition', 'Checkout unavailable');
  return {account, product:null};
});

exports.knowraPlayUpdates = onMessagePublished({topic:'knowra-play', retry:true}, async event => {
  const notice = event.data.message.json;
  const token = notice.subscriptionNotification?.purchaseToken;
  if (!token || notice.packageName !== packageName) return;
  const receipt = await db.collection('playReceipts').doc(digest(token)).get();
  if (receipt.exists) await reconcile(receipt.get('uid'), token);
});
