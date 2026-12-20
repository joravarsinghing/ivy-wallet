# Jvy Wallet Web Beta

Jvy Web uses the Android dashboard, phone dock, and DeX navigation rail as layout references. The rail starts at 600 CSS pixels and widens at 1100. The same customizable destinations drive both layouts. Home and More stay available.

## Open the app

Open the standalone HTML in a desktop browser. Its JavaScript, stylesheet, fonts, and logo are packaged inside the file. A browser that blocks storage for local files requires the hosted build to save a wallet.

For iPhone and iPad, serve `dist/` over HTTPS and open the link in Safari. **Share → Add to Home Screen** installs the hosted site. The service worker caches the hosted build after the first successful online visit. Use a private deployment with access controls for the invite-only beta. iPhone users can create their first account in Safari and use their wallet immediately. The wallet is saved in the browser and works offline after the hosted app has been cached.

For a local server, run `python3 -m http.server 8080 --directory dist` after building, then open [localhost:8080](http://localhost:8080).

## Wallet data

- Import an Android ZIP or JSON, or a Jvy web backup. Confirm the preview before replacing the current wallet.
- Add accounts and record income, expenses, and transfers. Imported Android transactions remain available for review. Balances use the account currency and exclude future entries or unresolved transfers.
- Create browser reimbursement claims, attach images or PDFs, and download evidence under its saved name. CSV exports use the current reimbursement filters and show web evidence plus imported Android receipt filenames. A claim status change leaves the ledger balance untouched.
- Android budgets, payment rules, bill splits, savings goals, loans, and net-worth items open as read-only snapshots where included in the backup.
- Save a web backup to keep browser edits and evidence. The original Android JSON can be downloaded separately. Browser edits do not write back to Android. Android wallet backups preserve optimized receipt images and original PDFs. Opening one here keeps those receipts in your web wallet, web backups preserve them, and you can download them read-only from the claim. Native Android claims stay read-only. The separate reimbursement ZIP export from Android remains available.
- Local files and hosted origins may use different browser storage. Save a web backup before moving to a new copy. Optional linked-device sync uses the Jvy relay. A web-only user can enable it after creating a wallet, using a one-time setup code from the host operator. Setup, linking and revocation are available in web Settings. Claims, evidence and imported Android receipts stay in the browser or its backup. See [sync hosting](../sync/README.md).

## Google Drive setup

1. Enable Google Drive API and add `https://www.googleapis.com/auth/drive.file` under **Google Auth Platform → Data Access**.
2. Add the exact HTTPS address of the deployed web app to the Web OAuth client’s **Authorized JavaScript origins**. Add tester accounts under **Audience** while the project is in Testing.
3. Build with the public Web OAuth client ID as `VITE_JVY_GOOGLE_WEB_CLIENT_ID`. Google Identity Services requests a browser access token for the session. No client secret is used by this build.
4. Open **Settings → Wallet backups → Google Drive backup**. Connect, take a dated backup, or find backups accessible to this connection. If an Android backup does not appear, download its ZIP from Drive and use **Choose backup file**.

The standalone `file:` app supports saving and opening files. Direct Drive controls require an authorized HTTPS origin or a registered localhost origin for development. Each upload saves a separate dated copy. An invite-only deployment needs its own access control in front of the site.

## Backup reminders

Home shows backup actions when the wallet has changes newer than its last confirmed download, restored backup, or verified Drive upload. A download leaves the reminder active until you confirm that you saved the file. You can snooze the reminder for a day or turn off the desktop close-tab warning under Wallet backups. Browsers control the text in this warning. Mobile Safari and installed web apps may close or suspend without displaying it.

The Drive page offers optional automatic uploads for the connected account. It checks while Jvy is open, visible, and online, and uploads changed data at most once every 24 hours. Sign-in expires or ends on reload. Reconnect the same account to resume. Failed automatic uploads pause retries in that session and leave manual upload and download available.

The local wallet, download, and restore use the Jvy origin. Google sign-in and Drive need Google's endpoints and, for sign-in, an account-selection pop-up. When a blocker or privacy setting prevents them from loading, download the JSON and save it in Files or upload it to Drive yourself. Browser storage protection can reduce automatic eviction. Clearing site data, deleting the browser profile, or leaving private browsing can still erase the local wallet. A cached app can open offline after the first visit. Clearing the HTTP cache alone is separate from clearing IndexedDB or site data.

## Hosting security

Serve the wallet on its own HTTPS origin. Browser storage is origin-wide. Use an HTTP `Content-Security-Policy` header with `frame-ancestors 'none'` to prevent embedding. The generated HTML also includes an early meta policy for static hosts and standalone use. The browser contacts Google Identity Services only when a user starts Drive sign-in. Credentials remain in memory.

## Build

From `web/`, use Node 22.12 or later.

```sh
npm ci
npm test
npm run build
node build-standalone.mjs Jvy_Wallet_Web.html
```

Use `dist/` for HTTPS hosting and the generated HTML for a standalone desktop download.
