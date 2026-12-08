# Papyrus Google Apps Script Backend

Minimal serverless backend running on **Google Apps Script + Google Sheets + Google Drive + CacheService**.

## Setup Steps

1. Go to [script.google.com](https://script.google.com/) and create a **New Project** named `Papyrus Backend`.
2. Replace `Code.gs` with the contents of [`Code.gs`](./Code.gs).
3. In the Apps Script editor, select **`setupPapyrusBackend`** from the function dropdown and click **Run**.
   - Grant the requested permissions (Sheets, Drive, MailApp).
   - This creates a private `Papyrus_Data` folder in your Google Drive and a private `Papyrus_Database` Google Sheet inside it, and saves their IDs in Script Properties.
4. *(Root User setup)* Open `Papyrus_Database` → `Users` sheet after creating your account in the app, and manually change your row's `role` column from `user` to `root`.
   - Never hardcode Root credentials in the APK or script.
5. Click **Deploy → New deployment → Web app**:
   - **Execute as**: `Me`
   - **Who has access**: `Anyone` (authentication is enforced via expiring tokens sent in the POST body).
6. Copy the deployed Web App URL (`https://script.google.com/macros/s/.../exec`) and paste it into Papyrus under **Settings → Server URL** (or the Phase 0 Prototype Lab).

## Security Notes
- Tokens are always sent in the HTTPS `POST` JSON body (`token`), never in the URL.
- Passwords are salted and slow-hashed (1,500 iterated SHA-256 rounds) on the server.
- OTP codes are stored only as salted SHA-256 hashes in `CacheService` for 10 minutes.
- 1:1 chat messages live exclusively in `CacheService` for ~60 seconds and are deleted upon recipient `chat_ack`—never written to Drive or Sheets.
- Voice notes are stored as private Drive files with no public links; membership is checked on every download.
