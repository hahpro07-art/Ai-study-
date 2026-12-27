'use strict';

// Only project-level daily request limits qualify. Never add model-specific limits together.
function dailyLimit(metrics, model, metricName) {
  const candidates = new Set();
  for (const metric of metrics) {
    if (metricName && metric.metric !== metricName) continue;
    if (!/generate_content.*requests|generatecontent.*requests/i.test(metric.metric)) continue;
    for (const limit of metric.consumerQuotaLimits || []) {
      if (!/^1\/d\/\{project\}(?:\/\{model\})?$/.test(limit.unit)) continue;
      for (const bucket of limit.quotaBuckets || []) {
        const dimensions = bucket.dimensions || {};
        if (Object.keys(dimensions).some(k => k !== 'model')) continue;
        if (dimensions.model && dimensions.model !== model) continue;
        if (limit.unit.includes('{model}') && !dimensions.model) continue;
        const value = Number(bucket.effectiveLimit);
        if (Number.isSafeInteger(value) && value > 0 && value <= 1e9) candidates.add(value);
      }
    }
  }
  return candidates.size === 1 ? [...candidates][0] : null;
}

function activeCounts(users, plans) {
  const counts = {freeUsers: 0, plusUsers: 0, proUsers: 0};
  for (const uid of new Set(users)) {
    const plan = plans.get(uid);
    counts[plan === 'plus' ? 'plusUsers' : plan === 'pro' ? 'proUsers' : 'freeUsers']++;
  }
  return counts;
}

function pacificDay(date) {
  return new Intl.DateTimeFormat('sv-SE', {timeZone: 'America/Los_Angeles'}).format(date).replaceAll('-', '');
}

module.exports = {dailyLimit, activeCounts, pacificDay};
