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
    for (const doc of docs) plans.set(doc.id, doc.get('plan'));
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
