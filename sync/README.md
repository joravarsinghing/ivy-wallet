# Jvy linked-device sync pilot

A wallet can be owned by Android or by the first browser. No Android device is required for a web-owned wallet. Linked browsers receive eligible ledger changes while their tab is visible. Android syncs while the app is unlocked and in the foreground. Both clients store local edits during an outage. The relay stores encrypted snapshots, revision numbers and device names. Google Drive backups remain a separate recovery workflow.

Android uses its existing ledger controls. Browsers can add accounts and transactions, update account names and balance inclusion, and edit the amount, date, title, notes and category of transactions entered in that browser. Use Android for category management, deletions and native linked transactions. Planning, claims, bill splits and attachments are outside this pilot. Concurrent changes to the same record require a choice before sync continues.

## Restore and owner recovery

Android blocks backup replacement or import while its wallet is linked. Use a separate unlinked installation or profile to inspect and restore the file. The local encrypted sync checkpoint and imported sync rows share a database transaction. A relay upload acknowledges the recorded operation so a retry can distinguish a lost reply from a concurrent device edit.

Keep a dated backup outside the owner device. Owner access is held by the original phone or browser profile. If it is lost, use a backup to start a fresh wallet and enroll it again. Starting a fresh wallet does not revoke credentials for the previous wallet. The relay operator can retire the old wallet after confirming the owner’s request and backup. Configure a distinct optional JVY_SYNC_RETIREMENT_KEY and send DELETE to /sync/v1/retire/<wallet-id> with that key as the bearer token. This deletes the previous relay copy and invalidates all its device credentials and unused invites. Previously downloaded data stays on those devices. Keep this key private and separate from registration or enrollment codes. Ownership transfer and self-service owner recovery are outside this pilot.

Deploy the relay before updating clients. Clients verify the relay advertises durable upload receipts before submitting an encrypted snapshot. An older relay leaves local edits queued.

## Hosting

Use Node 24 or a recent Node 22 with node:sqlite. Generate a 32-byte base64url wallet setup key using Node's crypto.randomBytes(32).toString('base64url'). Store it as a deployment secret.

- JVY_SYNC_REGISTRATION_KEY holds the setup key and authorizes new owner wallets.
- JVY_SYNC_ORIGIN holds the exact web origin, such as https://wallet.example.com.
- JVY_SYNC_DB holds an absolute SQLite path in a protected persistent directory.
- JVY_SYNC_PORT selects the loopback port, defaulting to 8787.

Start the relay with node sync/server.mjs. Serve web/dist on the same HTTPS origin. Route /sync/ to the relay on loopback and strip the /sync prefix. For example, /sync/v1/snapshot should reach /v1/snapshot. Allow request bodies up to 16 MiB and rate-limit link and registration requests at the host. Keep authorization headers out of request logs.

Example Caddy configuration:

    wallet.example.com {
        handle_path /sync/* {
            reverse_proxy 127.0.0.1:8787
        }
        handle {
            root * /srv/jvy-web
            header Content-Security-Policy "frame-ancestors 'none'"
            file_server
        }
    }

In Android, open **Wallet backups → Linked devices → Set up sync**. Enter the HTTPS address ending in /sync and an approved setup code or the operator key. Copy the one-time browser link code. Open **Settings → Linked devices** in an empty browser profile and paste the code within five minutes. You can revoke browser access from Android. The browser retains previously downloaded data.

## Web-only wallet setup

On iPhone or iPad, open the hosted app in Safari, optionally add it to your Home Screen, and create your first account. Local use needs no invitation or sync setup. For optional sync, the host operator makes a single-use setup code by sending a POST to /sync/v1/enrollment with the operator key as an Authorization bearer token. The JSON response contains a code that expires after 24 hours. Give the user this code and keep the operator key private.

In the first browser, open **Settings → Linked devices → Set up sync** and enter the setup code. After the first upload, open **Manage devices → Create link code**. In an empty profile on the second device, use **Link to a wallet**. Web-owned wallets support ordinary ledger entry and editing from linked browsers. Each browser can still keep its own claims and evidence.

The standalone HTML supports local backup import and export. Linked-device sync uses the hosted build and relay. Keep a recent Android Drive backup during the pilot.
