# KNOWRA plan preview

The UI is observational. Firebase requests are counted after a unary result or the first streamed chunk. Each continuation counts separately. Direct personal keys and cached results bypass this meter. No purchase, credit debit, privilege, or enforcement is enabled.

Local daily counters use Pacific time. To test cloud sync in a staging project, deploy firestore.rules to the app's named database, then set planConfig/preview using the Admin SDK. Use integer fields dailyRequests, freeUsers, plusUsers and proUsers, plus boolean sync. Set dailyRequests to a conservative application budget informed by active model limits in AI Studio. Enter expected active user counts. These are estimates, not live quota discovery. The policy reserves 10% and divides the rest using weights 1, 3 and 6. Defaults are 20, 60 and 120. Sub-minute and model-specific provider limits still apply.

Admin-only planAccounts/{uid} accepts plan (free, plus, pro) and non-negative integer credits. Keep payment details and secrets out of both readable documents. Usage at previewUsage/{uid}/days/{yyyyMMdd} increments only after sync is configured. Local-only periods are not backfilled. For production use server-side accounting, verified receipts, retention and account deletion support before enabling paid plans.
