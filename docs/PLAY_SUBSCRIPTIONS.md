# Knowra subscriptions and reader checks

The Android shell opens SubscriptionScreen through the plans tab or tablet sidebar. PlanMeter remains a read-only AI usage popup. PlaySubscriptions queries Google Play Billing 8.3.0 and passes purchases to the authenticated knowraSubscription callable. The existing quota codebase uses the default Firestore database. Clients may read their planAccounts entry. Only trusted server code should access playReceipts. Keep purchase tokens out of logs.

## Firebase migration

Create the (default) Firestore database in knowra-2007 before distribution. Review the location and retention settings before creating it. Deploy the repository rules and indexes to that project explicitly. Replace the Android configuration for com.knowra.app, the public App Check site key and signing fingerprints. Remove stale XML overrides or update them to (default). No previous cloud records are migrated automatically. Keep the old project intact for rollback. Confirm an authenticated write and a second-account denial in staging.

## Before enabling payments

1. In Play Console select com.knowra.app and offer only knowra_plus and knowra_pro_ai. Each needs two auto-renewing base plans named monthly and yearly with one-month and one-year periods. Set country availability and prices for each. The agreed Pro AI monthly price in Jordan is JOD 5.50; configure that in Play Console (not as a hardcoded app price). The app displays the matching recurring formatted price. Introductory offers are excluded.
2. Plus includes the app with a personal Gemini API key option. Pro includes hosted AI. Legacy products remain recognizable for restoration. Confirm app access rules, terms, regional amounts and existing customer migrations before opening checkout. Do not use preview counters to decide entitlements.
3. Enable Google Play Android Developer API and IAM Service Account Credentials. Grant a dedicated service account app-specific subscription read and management permissions in Play Console. Grant the quota runtime identity Service Account Token Creator on that account only. Set PLAY_SERVICE_ACCOUNT to its email in the quota deployment environment. Keep PLAY_CHECKOUT_ENABLED disabled outside testing until the release checklist passes.
4. Deploy the knowra-quota functions with Firebase App Check configured. Connect Play real-time developer notifications to the knowra-play Pub/Sub topic and give the Google Play notification publisher permission. Verify delivery. Verification binds the purchase to the signed-in account. Acknowledgement follows a successful entitlement write. Confirm the database denies client reads and writes to playReceipts.
5. Use a closed test environment and license testers. Enable PLAY_CHECKOUT_ENABLED=true there. Test both products and both periods, legacy restoration if applicable, cancel, pending completion, wrong account, restore after reinstall, grace period, refunds and expiry. Check token acknowledgement in Play. If a notification is missed, opening plans or restoring purchases rechecks ownership. Manage existing subscriptions via Google Play. In-app plan replacement is disabled while subscribed.
6. Disable new checkout by removing the flag and redeploying. Keep verification and notifications running for existing subscribers.

## Pro AI usage policy

- One internal cost-based budget for project-funded text, OCR, topics, explanations, tests and attachments; no per-feature message limit.
- Monthly base USD 3.60. Cumulative release: USD 0.03 every six hours, USD 0.12/day, USD 0.84/week; unused released capacity stays available within the cycle. The remaining base unlocks in the final six-hour slot to account for month length.
- Carry 35% of unused base for one next cycle, up to USD 1.26; maximum combined monthly budget USD 4.86. Spend the carry first. Existing consumption is preserved during migration.
- Default to Gemini 3.1 Flash-Lite and choose 3.5 Flash-Lite for harder tasks. 80/20 is an operational target, not a guaranteed request split. Meter actual provider usage; use local extraction and cached study results when possible. Validate pricing, actual mix and cost before enabling production checkout.

## Hosted text and OCR rollout

1. In a separate test project confirm the default Firestore database matches Android and quota/index.js. Deploy the rules to that database. Keep preview sync off. Register App Check for the testing build and set up Firebase Auth. Check the exact Gemini model IDs, regional availability, prices and spending alerts on the billing account.
2. Install quota dependencies with `npm install --prefix quota` and use `firebase functions:secrets:set KNOWRA_STUDY_GEMINI_KEY` for a dedicated test secret. Set the Play variables above in the functions environment. Deploy with `firebase deploy --only functions:knowra-quota` after checking the active project. This codebase includes the existing schedule. Set TTL on the operations collection group field expireAt after verifying no unrelated collections share it. Delete meter and operations with the account under the applicable retention policy.
3. All builds now enforce hosted metering. Deploy and verify knowraStudy, knowraSubscription and knowraBackupKey before rollout. Restrict direct project AI access and retire unmetered clients before selling hosted usage.
4. Sign in on two devices with a Play tester. Test requests with and without a personal key. Confirm Plus requires a personal key for AI, hosted requests require active Pro, usage matches across devices after reopening the popup, and a failed response releases its hold. Check signing identity, notification delivery and cancellation with real test purchases. Verify official provider usage against invoices. Server limits are budget estimates. Failed calls can cost the operator even when the student pays nothing.
5. The callable sends selected text and attachments to Gemini and returns complete answers. It never stores course content in the meter. The app uses a personal key directly when supplied. Hosted speech falls back to device speech and scientific image generation needs a personal key. Test large files and explain payload errors before rollout. Check actual quotas, billing, latency and product configuration in staging before enabling production.

## Device checks

On Arabic and English tablets, swap unequal panes, check the header order, three-dot grip, drag direction, PDF position and pen strokes. Confirm no page capsule at file open. Move one page, then another within 2.8 seconds. Check timeout restarts. Minimize and restore the pen during the timeout. Check fullscreen exit remains reachable. Long press each quick tool, toggle night and keep-awake independently, and check both states. Check subject name and color editing preserves legacy descriptions and icons. Check the AI meter in guest and signed-in modes.

## Archive v2 deployment

Keep the original Firebase project and UID mapping. Deploy the callable before installing the new build. Confirm App Check enforcement and that client rules deny backupKeys reads and writes. Restrict administrative access and retain the server-managed keys for the life of each backup. A lost key makes encrypted archives unrecoverable. This is server-managed encryption, not end-to-end encryption.

The next successful upload seals the database and preferences ZIP with streaming AEAD bound to the UID and snapshot. The manifest and incremental document files remain separate. Existing v1 snapshots stay readable by v2. Check preview, upload, failed upload, account switching and second-device restore for both storage providers. For rollback, stop new uploads and keep a v2-capable reader and key service. Never replace an encrypted manifest with an older one or delete the key. Older apps cannot read v2 manifests.

Tutor scope classification adds a provider request and normal usage charges. Test multilingual follow-ups, images, unrelated and mixed prompts with both personal and hosted keys in staging.
