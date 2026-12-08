Dec 8, 2026 · @Ruri\~

Everything below is the build prompt for Papyrus, ready to give to a coding assistant.

## Role and goal

You are a senior Android engineer. Build Papyrus, an EPUB, PDF and Markdown reader shipped as a sideloaded APK for the creator and a close circle of friends. It is a personal library with optional shared reading: comfortable like [Lithium](https://play.google.com/store/apps/details?id=com.faultexception.reader), organised and linked like [Obsidian](https://obsidian.md/).

Here, "document" means any file Papyrus can open: .epub, .pdf or .md. Every feature, including groups, applies to all three.

Work one phase at a time. Before each phase, state your plan and any assumption. After it, give a runnable build and test steps.

## Non-negotiable rules

- Never modify source documents.
- Reading and private annotation work fully offline and without an account.
- Private annotations never leave the device. Only what the user shares (group items, reading progress, quotes and chat messages) is sent.
- Keep the server minimal: Google Apps Script and the creator's Google Drive.
- Keep the interface calm: no intrusive alerts or gamification.
- No source-document editing

## Tech stack

| Area | Choice |
| --- | --- |
| App | Kotlin, Jetpack Compose, coroutines; minimum Android 9 (API 28) |
| EPUB | [Readium Kotlin toolkit](https://github.com/readium/kotlin-toolkit) |
| PDF | [androidx.pdf](https://developer.android.com/jetpack/androidx/releases/pdf) (beta); Papyrus draws and stores its own highlights |
| Markdown | commonmark-java to HTML, reusing the EPUB reading and annotation layer where possible |
| Local data | Room with full-text search; DataStore for settings |
| Networking | OkHttp and kotlinx.serialization; WorkManager for retrying uploads |
| Chat | Relayed by the Apps Script server and held only briefly in CacheService |

Readium has an [open request for PDF highlight support](https://github.com/readium/kotlin-toolkit/issues/823), so PDF uses a separate renderer.

## Reader and library

- Themes: Paper White, Sepia, AMOLED and custom. Vertical scroll and paginated modes.
- EPUB and Markdown: font, size, line and paragraph spacing, margins and alignment.
- PDF: zoom, margin cropping, fit modes and colour filters. Text-based PDFs only.
- Progress, page or estimated location, time left and word count.
- Resume the exact position per document and the last session on launch.
- Scan user-chosen folders; also import single files and folders.
- Extract cover, title, author and type. Detect duplicates by content hash.
- Bookshelf with Currently Reading, Completed, custom collections, tags, sorting and filters.

## Annotations and knowledge tools

- Multi-colour highlights, text and voice notes, and bookmarks.
- Quote Vault: save a passage with source, author, location, commentary, tags and categories. From the library it shows all quotes with document and tag filters; inside a document it shows that document's quotes. Bookmarks have their own filter.
- Search the current document, library, quotes, bookmarks or notes. Filter by document, type, tag and category, preview results and jump to the passage.
- Dictionary popup on text selection: offline definitions, multiple meanings, context, highlight actions and a Google search button.
- Backlinks between notes and quotes across books, with an optional graph view.
- Statistics: daily and weekly time, books completed, streaks, speed, pages per session and calendar. Exclude idle time.

## Design and screens

Use Lithium's comfortable reading layout and Obsidian's structured, linked organisation. Reading controls stay hidden until the reader taps.

| Screen      | Contents                                                                       |
| ----------- | ------------------------------------------------------------------------------ |
| Library     | Resume card, bookshelf, collections, filters, import                           |
| Reader      | Document, progress, typography and theme controls, annotations, group progress |
| Quote Vault | Saved quotes and bookmarks with filters                                        |
| Search      | All search scopes with previews                                                |
| Friends     | Friend requests, group invitations, chat                                       |
| Statistics  | Reading time, streaks, calendar and history                                    |
| Settings    | Account, folders, themes, backup and restore                                   |

## Companion files

Store one companion package per document in a single Papyrus data folder. It is a zip holding versioned JSON and separate audio files. Save reading position separately so page turns don't rewrite the package. Room indexes the packages and can be rebuilt from them. Offer export and import of the whole folder, since uninstalling can erase app data.

- Identify a document by a permanent ID, path and content hash. If it moved, match by hash; if it changed, suggest a match and ask.
- Anchor each annotation by position (EPUB CFI or Readium locator, PDF page and rectangles, Markdown heading and offset) plus the quoted text and its surroundings.
- If the position fails, search for the quote. List unplaced annotations; never delete them silently.
- Give every item a unique ID, author, created and updated times, and a shared or private flag.

## Accounts, friends and reading groups

### Accounts and friends

- Sign up with email, username and password; verify the email with a 6-digit OTP before the account is created. No invite codes. Never show a user's email to other users.
- Each user has a unique username and a small profile picture.
- Send, accept, reject and remove friend requests.

OTP rules:

- Send codes with Apps Script MailApp. Generate them from a secure random source and store only a hash in CacheService.
- A code expires after 10 minutes, works once and allows 5 attempts.
- Wait 60 seconds before a resend. Limit requests per email and per day overall.
- Consumer accounts can email 100 recipients a day. Show a clear message when the limit is reached.
- "Forgot password" uses the same OTP flow and signs out existing sessions. The Root User can also reset passwords and disable accounts.

### Groups

- A group belongs to one document and can have several members. The creator is the admin by default.
- The admin picks a joining mode and can change it later:
  - **Admin invites (default):** only the admin invites friends, who accept or reject.
  - **Share link:** any member can share a link or code. Any signed-in user who has it can join.
- The admin can reset the link. Switching to admin invites disables it.
- The admin can remove members and transfer ownership. They must transfer it before leaving a group that has other members.
- Members can leave at any time. On leaving, ask whether to keep or remove their shared notes.
- Each member needs their own copy of the document. Match copies by content hash; if editions differ, warn and anchor by quoted text.
- Joining always shares reading progress. Say so clearly before the user accepts.
- Note sharing starts off. A member can keep it off and still read others' notes, with a per-note override.
- Members can send quotes to the group or to a friend in chat.

### Shared notes in the reader

- Mark a passage with small orange dots just above the line, counting users, not notes: one, two, or three for three or more.
- Use a touch target of at least 48 dp, larger than the visible dots.
- Tapping opens a popup listing each user and a truncated preview. It has a maximum height and scrolls.
- Tapping a preview shows the full note and its comments, where members can reply.
- Never hide notes ahead of the reader. Instead, cover their text with a spoiler tag, as Discord and Reddit do; double-tap reveals it. "Ahead" means past the furthest position the reader has reached.
- Authors can edit or delete their own notes and comments.
- Voice notes arrive in a later phase. They are private unless the author chooses to share one.

## Voice notes (phase 6)

- Record on a passage after asking for microphone permission. Allow pause, preview, re-record and delete.
- Use mono AAC in .m4a at about 32 kbps, with a 2-minute limit (under 500 KB).
- Save to the document's companion package. Notes are private by default and work offline.
- Share only when the author chooses it for that note and confirms. The group's note-sharing toggle never shares voice notes automatically.
- Upload through Apps Script as base64. Store each recording as its own private Drive file; the group file holds only its ID, author, anchor, duration and size.
- Download only when a member taps play, then keep a local copy. Check membership on every download and never create public Drive links.
- Shared voice notes use the same dots, popup, comments and spoiler cover as text notes. The preview shows the duration.
- Queue uploads while offline. Enforce size and type limits on the server.
- Unsharing or deleting removes the Drive file and, at the next sync, other members' cached copies. The Root User can remove any shared recording.

## Root User

The app's creator is the single Root User (superuser) and signs in with their own username and password on the normal login screen. This role exists to recover from bugs, crashes and lost or deleted accounts.

### Powers

- View all groups, their member lists and shared companion files, without being a member.
- Change a group's admin or joining mode, including when the admin's account is lost.
- Add or remove members, and reset join links.
- Remove shared notes, comments and quotes, or delete a group.
- Reset passwords, and disable or delete accounts.
- Repair a damaged group file by restoring an earlier backup.

### Safeguards

- Grant the role only by setting it manually in the private Google Sheet. No sign-up or API request can grant it.
- Never hardcode the Root username or password in the APK or script source.
- Check the role on the server for every privileged request. Hiding buttons in the app is not enough.
- Use a long, unique password and a shorter token lifetime for this account.
- Show the tools in a separate Root panel. Confirm destructive actions, and back up the group file before each one.
- Log each Root action with time and target.
- Root access covers server data only, never private annotations or chat history on users' devices.

## Server and sync

Deploy an Apps Script web app that runs as the creator. Keep users, email addresses, friendships and login tokens in a private Google Sheet. Keep one JSON file per group in Drive, holding its member list, admin, joining mode, progress and shared items.

### Authentication

- Login returns a random, expiring token for that user. The server stores only its hash.
- On every fetch and push, identify the user from the token, then check that the group file lists them as a member (the Root User is exempt). Never trust a username sent by the app.
- Only the admin or the Root User can change the joining mode, remove members or transfer ownership.
- Send tokens in the POST body over HTTPS, never in the URL. Leaving or removal ends access at once.
- Salt and slow-hash passwords; never store them in plain text. Rate-limit logins and join codes.
- Validate all input and sizes. Return JSON with a success flag and error code.

### Sync protocol

- Upload changes, not the whole companion file: add, edit or delete one item by ID.
- The server applies changes under LockService, so two members can't overwrite each other. Repeated requests must be harmless.
- Each group has a revision number. Fetch only changes since the client's last revision. Keep deletion markers.
- Sync on open, on close, after posting and about every 60 seconds while the document is visible. Stop in the background.
- Queue changes while offline and retry with increasing delays. Reading never waits for the network.

Apps Script allows [30 simultaneous executions per user and 6 minutes per execution](https://developers.google.com/apps-script/guides/services/quotas), and limits can change. Keep requests short and batch changes.

## Friends chat

- Text only, one to one, between friends. No WebRTC.
- Message history is stored only on the two devices.
- The Apps Script server relays each message. Hold it in CacheService for about 60 seconds, and never write or log its text to Drive or Sheets.
- Remove a message from the cache once the recipient acknowledges it.
- While the app is visible, check for messages about every 20 seconds, and every 3 to 5 seconds with a chat open.
- Both users need the app open. Treat a user not seen for 30 seconds as offline.
- If the recipient is offline or doesn't acknowledge in time, show "Unable to connect to the other device" and keep the message unsent for retry.
- Mark a message delivered only after acknowledgement. Ignore duplicate message IDs.

## Build order

| Phase | Scope | Done when |
| --- | --- | --- |
| 0. Prototypes | PDF selection and highlights, Markdown anchoring, Apps Script round trip, chat relay between two phones | Each works on real phones, including the oldest one in the group |
| 1. Reader | Three formats, themes, typography, resume, library | The app is usable for daily reading |
| 2. Annotations | Companion packages, highlights, notes, bookmarks, backup | Annotations survive a moved file and a restore |
| 3. Retrieval | Quote Vault, search, tags, collections, dictionary | Any saved passage can be found and opened |
| 4. Shared reading | Accounts, friends, groups, sync, dots, comments and Root panel | Two phones sync correctly after offline edits; non-members are refused |
| 5. Chat | Relayed one-to-one text chat | Messages arrive, or fail with a clear error |
| 6. Extras | Voice notes with optional sharing, backlinks, graph, statistics | Links and statistics work across books |

Test anchoring, sync merging and membership checks automatically.
