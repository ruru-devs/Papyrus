/**
 * Papyrus Minimal Google Apps Script Backend
 *
 * Stores users, tokens, friendships, group index, and root audit logs in a private Google Sheet.
 * Stores one JSON file per reading group (+ backups) and private .m4a voice notes in Google Drive.
 * Holds OTP hashes, rate limits, presence, and ephemeral 1:1 chat messages in CacheService only.
 */

const PROP_SHEET_ID = 'PAPYRUS_SHEET_ID';
const PROP_FOLDER_ID = 'PAPYRUS_FOLDER_ID';

const SHEET_USERS = 'Users';
const SHEET_TOKENS = 'Tokens';
const SHEET_FRIENDS = 'Friendships';
const SHEET_GROUPS = 'GroupsIndex';
const SHEET_AUDIT = 'RootAuditLog';

const OTP_TTL_SEC = 600;        // 10 minutes
const OTP_MAX_ATTEMPTS = 5;
const OTP_RESEND_SEC = 60;
const DAILY_EMAIL_LIMIT = 95;   // Consumer accounts allow 100/day; leave safety buffer

const TOKEN_TTL_USER_MS = 30 * 24 * 60 * 60 * 1000; // 30 days
const TOKEN_TTL_ROOT_MS = 12 * 60 * 60 * 1000;      // 12 hours (shorter for Root)

const CHAT_TTL_SEC = 60;
const PRESENCE_OFFLINE_MS = 30 * 1000;
const MAX_VOICE_BYTES = 500 * 1024;
const MAX_BODY_CHARS = 900000;

function doGet(e) {
  return jsonOut({
    ok: false,
    errorCode: 'METHOD_NOT_ALLOWED',
    message: 'Use POST with JSON body. Tokens must never be sent in the URL.'
  });
}

function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return jsonOut({ ok: false, errorCode: 'EMPTY_BODY', message: 'Request body is required.' });
    }
    if (e.postData.contents.length > MAX_BODY_CHARS) {
      return jsonOut({ ok: false, errorCode: 'PAYLOAD_TOO_LARGE', message: 'Request exceeds size limit.' });
    }
    const req = JSON.parse(e.postData.contents);
    const action = String(req.action || '').trim();
    if (!action) {
      return jsonOut({ ok: false, errorCode: 'MISSING_ACTION', message: 'Action is required.' });
    }

    // Public endpoints
    switch (action) {
      case 'ping':
        return jsonOut({ ok: true, data: { service: 'papyrus-gas', version: 1, serverTime: Date.now() } });
      case 'request_signup_otp':
        return handleRequestOtp(req, 'signup');
      case 'verify_signup':
        return handleVerifySignup(req);
      case 'request_reset_otp':
        return handleRequestOtp(req, 'reset');
      case 'verify_reset_password':
        return handleVerifyResetPassword(req);
      case 'login':
        return handleLogin(req);
    }

    // Authenticated endpoints (token MUST be in POST JSON body)
    const auth = authenticate(req.token);
    if (!auth.ok) return jsonOut(auth);
    const user = auth.user;

    switch (action) {
      case 'logout':
        return handleLogout(req.token);
      case 'me':
        return jsonOut({ ok: true, data: sanitizeUserSelf(user) });
      case 'update_profile':
        return handleUpdateProfile(user, req);

      // Friends
      case 'friends_list':
        return handleFriendsList(user);
      case 'friend_request':
        return handleFriendRequest(user, req);
      case 'friend_respond':
        return handleFriendRespond(user, req);
      case 'friend_remove':
        return handleFriendRemove(user, req);

      // Groups & Sync
      case 'groups_list':
        return handleGroupsList(user);
      case 'group_create':
        return handleGroupCreate(user, req);
      case 'group_join_code':
        return handleGroupJoinCode(user, req);
      case 'group_invite':
        return handleGroupInvite(user, req);
      case 'group_respond_invite':
        return handleGroupRespondInvite(user, req);
      case 'group_settings':
        return handleGroupSettings(user, req);
      case 'group_remove_member':
        return handleGroupRemoveMember(user, req);
      case 'group_transfer_admin':
        return handleGroupTransferAdmin(user, req);
      case 'group_leave':
        return handleGroupLeave(user, req);
      case 'group_sync':
        return handleGroupSync(user, req);

      // Ephemeral 1:1 Chat (CacheService only)
      case 'chat_poll':
        return handleChatPoll(user);
      case 'chat_send':
        return handleChatSend(user, req);
      case 'chat_ack':
        return handleChatAck(user, req);

      // Phase 6 Voice notes
      case 'voice_upload':
        return handleVoiceUpload(user, req);
      case 'voice_download':
        return handleVoiceDownload(user, req);
      case 'voice_delete':
        return handleVoiceDelete(user, req);

      // Root User endpoints (strict server-side role verification)
      case 'root_list_groups':
      case 'root_list_users':
      case 'root_get_group':
      case 'root_update_group':
      case 'root_delete_group':
      case 'root_remove_item':
      case 'root_user_action':
      case 'root_list_backups':
      case 'root_restore_backup':
        return handleRootAction(user, action, req);

      default:
        return jsonOut({ ok: false, errorCode: 'UNKNOWN_ACTION', message: 'Unknown action: ' + action });
    }
  } catch (err) {
    return jsonOut({ ok: false, errorCode: 'SERVER_ERROR', message: String(err && err.message ? err.message : err) });
  }
}

/**
 * One-time setup helper: run from Apps Script editor after setting Script Properties or let it create Sheet & Folder.
 */
function setupPapyrusBackend() {
  const props = PropertiesService.getScriptProperties();
  let folderId = props.getProperty(PROP_FOLDER_ID);
  if (!folderId) {
    const folder = DriveApp.createFolder('Papyrus_Data');
    folderId = folder.getId();
    props.setProperty(PROP_FOLDER_ID, folderId);
  }
  let sheetId = props.getProperty(PROP_SHEET_ID);
  let ss;
  if (!sheetId) {
    ss = SpreadsheetApp.create('Papyrus_Database');
    sheetId = ss.getId();
    props.setProperty(PROP_SHEET_ID, sheetId);
    DriveApp.getFileById(sheetId).moveTo(DriveApp.getFolderById(folderId));
  } else {
    ss = SpreadsheetApp.openById(sheetId);
  }

  ensureSheet(ss, SHEET_USERS, ['username', 'email', 'passwordSalt', 'passwordHash', 'avatarBase64', 'role', 'disabled', 'createdAt', 'updatedAt']);
  ensureSheet(ss, SHEET_TOKENS, ['tokenHash', 'username', 'expiresAt', 'createdAt']);
  ensureSheet(ss, SHEET_FRIENDS, ['pairKey', 'userA', 'userB', 'status', 'requestedBy', 'updatedAt']);
  ensureSheet(ss, SHEET_GROUPS, ['groupId', 'driveFileId', 'docHash', 'title', 'createdAt', 'updatedAt']);
  ensureSheet(ss, SHEET_AUDIT, ['timestamp', 'actor', 'action', 'target', 'details']);

  Logger.log('Papyrus backend initialized. Sheet ID: ' + sheetId + ', Folder ID: ' + folderId);
}

function ensureSheet(ss, name, headers) {
  let sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
    sheet.appendRow(headers);
  } else if (sheet.getLastRow() === 0) {
    sheet.appendRow(headers);
  }
  return sheet;
}

// ==========================================
// Helpers & Crypto
// ==========================================

function jsonOut(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}

function getDb() {
  const props = PropertiesService.getScriptProperties();
  const sheetId = props.getProperty(PROP_SHEET_ID);
  const folderId = props.getProperty(PROP_FOLDER_ID);
  if (!sheetId || !folderId) {
    throw new Error('Backend not initialized. Run setupPapyrusBackend() in Apps Script editor.');
  }
  return {
    ss: SpreadsheetApp.openById(sheetId),
    folder: DriveApp.getFolderById(folderId)
  };
}

function sha256Hex(input) {
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, input, Utilities.Charset.UTF_8);
  return bytes.map(b => ('0' + (b & 0xff).toString(16)).slice(-2)).join('');
}

function slowHashPassword(password, salt) {
  // 1500 iterated SHA-256 rounds (stays fast under GAS limits while preventing fast brute force)
  let acc = salt + ':' + password;
  for (let i = 0; i < 1500; i++) {
    acc = sha256Hex(acc + ':' + salt);
  }
  return acc;
}

function randomTokenHex() {
  return sha256Hex(Utilities.getUuid() + ':' + Date.now() + ':' + Math.random());
}

function generateSixDigitOtp() {
  const hex = sha256Hex(Utilities.getUuid() + ':' + Date.now() + ':' + Math.random());
  const num = parseInt(hex.slice(0, 8), 16) % 1000000;
  return ('000000' + num).slice(-6);
}

function readTable(sheet) {
  const values = sheet.getDataRange().getValues();
  if (values.length < 2) return [];
  const headers = values[0];
  const rows = [];
  for (let r = 1; r < values.length; r++) {
    const rowObj = { _row: r + 1 };
    for (let c = 0; c < headers.length; c++) {
      rowObj[headers[c]] = values[r][c];
    }
    rows.push(rowObj);
  }
  return rows;
}

function normalizeEmail(email) {
  return String(email || '').trim().toLowerCase();
}

function normalizeUsername(username) {
  return String(username || '').trim();
}

function validateUsername(u) {
  return /^[a-zA-Z0-9_.-]{3,24}$/.test(u);
}

function validateEmail(e) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(e) && e.length <= 120;
}

function checkRateLimit(key, maxCount, windowSec) {
  const cache = CacheService.getScriptCache();
  const raw = cache.get('rl_' + key);
  const count = raw ? parseInt(raw, 10) : 0;
  if (count >= maxCount) return false;
  cache.put('rl_' + key, String(count + 1), windowSec);
  return true;
}

// ==========================================
// OTP & Accounts
// ==========================================

function handleRequestOtp(req, purpose) {
  const email = normalizeEmail(req.email);
  if (!validateEmail(email)) {
    return jsonOut({ ok: false, errorCode: 'INVALID_EMAIL', message: 'Enter a valid email address.' });
  }

  const cache = CacheService.getScriptCache();
  const cooldownKey = 'otp_cd_' + purpose + '_' + sha256Hex(email);
  if (cache.get(cooldownKey)) {
    return jsonOut({ ok: false, errorCode: 'OTP_COOLDOWN', message: 'Please wait 60 seconds before requesting another code.' });
  }

  const perEmailDayKey = 'otp_em_day_' + dayStamp() + '_' + sha256Hex(email);
  const perEmailCount = parseInt(cache.get(perEmailDayKey) || '0', 10);
  if (perEmailCount >= 6) {
    return jsonOut({ ok: false, errorCode: 'EMAIL_RATE_LIMIT', message: 'Too many OTP requests for this email today.' });
  }

  const globalDayKey = 'otp_global_' + dayStamp();
  const globalCount = parseInt(cache.get(globalDayKey) || '0', 10);
  if (globalCount >= DAILY_EMAIL_LIMIT) {
    return jsonOut({ ok: false, errorCode: 'DAILY_EMAIL_QUOTA', message: 'Daily verification email limit reached. Please try again tomorrow.' });
  }

  const db = getDb();
  const users = readTable(db.ss.getSheetByName(SHEET_USERS));
  const existingByEmail = users.find(u => normalizeEmail(u.email) === email);

  if (purpose === 'signup') {
    const username = normalizeUsername(req.username);
    if (!validateUsername(username)) {
      return jsonOut({ ok: false, errorCode: 'INVALID_USERNAME', message: 'Username must be 3-24 characters (letters, numbers, _, ., -).' });
    }
    if (existingByEmail) {
      return jsonOut({ ok: false, errorCode: 'EMAIL_EXISTS', message: 'An account with this email already exists.' });
    }
    if (users.find(u => String(u.username).toLowerCase() === username.toLowerCase())) {
      return jsonOut({ ok: false, errorCode: 'USERNAME_TAKEN', message: 'That username is already taken.' });
    }
  } else {
    if (!existingByEmail) {
      return jsonOut({ ok: false, errorCode: 'EMAIL_NOT_FOUND', message: 'No account found with that email.' });
    }
    if (existingByEmail.disabled === true || existingByEmail.disabled === 'true') {
      return jsonOut({ ok: false, errorCode: 'ACCOUNT_DISABLED', message: 'This account is disabled.' });
    }
  }

  const code = generateSixDigitOtp();
  const salt = Utilities.getUuid();
  const otpRecord = {
    salt: salt,
    hash: sha256Hex(salt + ':' + code),
    attempts: 0,
    purpose: purpose,
    createdAt: Date.now()
  };

  const otpKey = 'otp_' + purpose + '_' + sha256Hex(email);
  cache.put(otpKey, JSON.stringify(otpRecord), OTP_TTL_SEC);
  cache.put(cooldownKey, '1', OTP_RESEND_SEC);
  cache.put(perEmailDayKey, String(perEmailCount + 1), 86400);
  cache.put(globalDayKey, String(globalCount + 1), 86400);

  const subject = purpose === 'signup' ? 'Papyrus Verification Code' : 'Papyrus Password Reset Code';
  const body = 'Your Papyrus 6-digit verification code is: ' + code + '\n\nIt expires in 10 minutes and can be used once.';
  MailApp.sendEmail(email, subject, body);

  return jsonOut({ ok: true, data: { expiresInSec: OTP_TTL_SEC, cooldownSec: OTP_RESEND_SEC } });
}

function dayStamp() {
  return Utilities.formatDate(new Date(), 'UTC', 'yyyyMMdd');
}

function verifyOtpCode(email, purpose, code) {
  const cache = CacheService.getScriptCache();
  const otpKey = 'otp_' + purpose + '_' + sha256Hex(email);
  const raw = cache.get(otpKey);
  if (!raw) {
    return { ok: false, errorCode: 'OTP_EXPIRED', message: 'Verification code expired or not found.' };
  }
  const rec = JSON.parse(raw);
  if (rec.attempts >= OTP_MAX_ATTEMPTS) {
    cache.remove(otpKey);
    return { ok: false, errorCode: 'OTP_MAX_ATTEMPTS', message: 'Too many invalid attempts. Request a new code.' };
  }
  const expected = sha256Hex(rec.salt + ':' + String(code || '').trim());
  if (expected !== rec.hash) {
    rec.attempts += 1;
    cache.put(otpKey, JSON.stringify(rec), OTP_TTL_SEC);
    return { ok: false, errorCode: 'OTP_INVALID', message: 'Invalid verification code.' };
  }
  cache.remove(otpKey);
  return { ok: true };
}

function handleVerifySignup(req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const email = normalizeEmail(req.email);
    const username = normalizeUsername(req.username);
    const password = String(req.password || '');
    const code = String(req.code || '').trim();

    if (!validateEmail(email) || !validateUsername(username)) {
      return jsonOut({ ok: false, errorCode: 'INVALID_INPUT', message: 'Invalid email or username.' });
    }
    if (password.length < 8 || password.length > 128) {
      return jsonOut({ ok: false, errorCode: 'WEAK_PASSWORD', message: 'Password must be 8-128 characters.' });
    }

    const otpCheck = verifyOtpCode(email, 'signup', code);
    if (!otpCheck.ok) return jsonOut(otpCheck);

    const db = getDb();
    const sheet = db.ss.getSheetByName(SHEET_USERS);
    const users = readTable(sheet);
    if (users.find(u => normalizeEmail(u.email) === email)) {
      return jsonOut({ ok: false, errorCode: 'EMAIL_EXISTS', message: 'Email already registered.' });
    }
    if (users.find(u => String(u.username).toLowerCase() === username.toLowerCase())) {
      return jsonOut({ ok: false, errorCode: 'USERNAME_TAKEN', message: 'Username already taken.' });
    }

    const salt = Utilities.getUuid();
    const hash = slowHashPassword(password, salt);
    const now = Date.now();
    sheet.appendRow([username, email, salt, hash, '', 'user', false, now, now]);

    const token = issueToken(db.ss, username, false);
    return jsonOut({
      ok: true,
      data: {
        token: token.rawToken,
        expiresAt: token.expiresAt,
        user: { username: username, avatarBase64: '', role: 'user' }
      }
    });
  } finally {
    lock.releaseLock();
  }
}

function handleVerifyResetPassword(req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    const email = normalizeEmail(req.email);
    const code = String(req.code || '').trim();
    const newPassword = String(req.newPassword || '');
    if (newPassword.length < 8 || newPassword.length > 128) {
      return jsonOut({ ok: false, errorCode: 'WEAK_PASSWORD', message: 'Password must be 8-128 characters.' });
    }

    const otpCheck = verifyOtpCode(email, 'reset', code);
    if (!otpCheck.ok) return jsonOut(otpCheck);

    const db = getDb();
    const sheet = db.ss.getSheetByName(SHEET_USERS);
    const users = readTable(sheet);
    const user = users.find(u => normalizeEmail(u.email) === email);
    if (!user) {
      return jsonOut({ ok: false, errorCode: 'EMAIL_NOT_FOUND', message: 'Account not found.' });
    }

    const salt = Utilities.getUuid();
    const hash = slowHashPassword(newPassword, salt);
    sheet.getRange(user._row, 3, 1, 2).setValues([[salt, hash]]);
    sheet.getRange(user._row, 9).setValue(Date.now());

    revokeUserTokens(db.ss, user.username);
    return jsonOut({ ok: true, data: { reset: true } });
  } finally {
    lock.releaseLock();
  }
}

function handleLogin(req) {
  const identifier = String(req.username || '').trim();
  const password = String(req.password || '');
  if (!identifier || !password) {
    return jsonOut({ ok: false, errorCode: 'MISSING_CREDENTIALS', message: 'Username and password required.' });
  }
  if (!checkRateLimit('login_' + sha256Hex(identifier.toLowerCase()), 10, 300)) {
    return jsonOut({ ok: false, errorCode: 'RATE_LIMITED', message: 'Too many login attempts. Wait a few minutes.' });
  }

  const db = getDb();
  const users = readTable(db.ss.getSheetByName(SHEET_USERS));
  const user = users.find(u => String(u.username).toLowerCase() === identifier.toLowerCase());
  if (!user) {
    return jsonOut({ ok: false, errorCode: 'INVALID_CREDENTIALS', message: 'Invalid username or password.' });
  }
  if (user.disabled === true || user.disabled === 'true') {
    return jsonOut({ ok: false, errorCode: 'ACCOUNT_DISABLED', message: 'Account is disabled.' });
  }

  const hash = slowHashPassword(password, String(user.passwordSalt));
  if (hash !== String(user.passwordHash)) {
    return jsonOut({ ok: false, errorCode: 'INVALID_CREDENTIALS', message: 'Invalid username or password.' });
  }

  const isRoot = String(user.role).toLowerCase() === 'root';
  const token = issueToken(db.ss, user.username, isRoot);
  return jsonOut({
    ok: true,
    data: {
      token: token.rawToken,
      expiresAt: token.expiresAt,
      user: sanitizeUserSelf(user)
    }
  });
}

function issueToken(ss, username, isRoot) {
  const rawToken = randomTokenHex();
  const tokenHash = sha256Hex(rawToken);
  const now = Date.now();
  const expiresAt = now + (isRoot ? TOKEN_TTL_ROOT_MS : TOKEN_TTL_USER_MS);
  ss.getSheetByName(SHEET_TOKENS).appendRow([tokenHash, username, expiresAt, now]);
  return { rawToken, expiresAt };
}

function revokeUserTokens(ss, username) {
  const sheet = ss.getSheetByName(SHEET_TOKENS);
  const rows = readTable(sheet);
  for (let i = rows.length - 1; i >= 0; i--) {
    if (rows[i].username === username) {
      sheet.deleteRow(rows[i]._row);
    }
  }
}

function authenticate(rawToken) {
  if (!rawToken || typeof rawToken !== 'string') {
    return { ok: false, errorCode: 'UNAUTHORIZED', message: 'Missing auth token.' };
  }
  const db = getDb();
  const tokenHash = sha256Hex(rawToken);
  const tokens = readTable(db.ss.getSheetByName(SHEET_TOKENS));
  const tok = tokens.find(t => t.tokenHash === tokenHash);
  if (!tok) {
    return { ok: false, errorCode: 'UNAUTHORIZED', message: 'Invalid session token.' };
  }
  if (Number(tok.expiresAt) < Date.now()) {
    db.ss.getSheetByName(SHEET_TOKENS).deleteRow(tok._row);
    return { ok: false, errorCode: 'TOKEN_EXPIRED', message: 'Session expired. Please sign in again.' };
  }
  const users = readTable(db.ss.getSheetByName(SHEET_USERS));
  const user = users.find(u => u.username === tok.username);
  if (!user || user.disabled === true || user.disabled === 'true') {
    return { ok: false, errorCode: 'ACCOUNT_DISABLED', message: 'Account unavailable.' };
  }
  return { ok: true, user: user };
}

function handleLogout(rawToken) {
  const db = getDb();
  const sheet = db.ss.getSheetByName(SHEET_TOKENS);
  const tokenHash = sha256Hex(rawToken);
  const tokens = readTable(sheet);
  const tok = tokens.find(t => t.tokenHash === tokenHash);
  if (tok) sheet.deleteRow(tok._row);
  return jsonOut({ ok: true, data: { loggedOut: true } });
}

function sanitizeUserSelf(u) {
  return {
    username: u.username,
    avatarBase64: u.avatarBase64 || '',
    role: String(u.role || 'user').toLowerCase() === 'root' ? 'root' : 'user'
  };
}

function handleUpdateProfile(user, req) {
  const avatar = String(req.avatarBase64 || '');
  if (avatar.length > 60000) {
    return jsonOut({ ok: false, errorCode: 'AVATAR_TOO_LARGE', message: 'Profile picture is too large.' });
  }
  const db = getDb();
  const sheet = db.ss.getSheetByName(SHEET_USERS);
  sheet.getRange(user._row, 5).setValue(avatar);
  sheet.getRange(user._row, 9).setValue(Date.now());
  return jsonOut({ ok: true, data: { username: user.username, avatarBase64: avatar } });
}

// ==========================================
// Friends
// ==========================================

function pairKey(a, b) {
  return a < b ? a + '::' + b : b + '::' + a;
}

function handleFriendsList(user) {
  const db = getDb();
  const users = readTable(db.ss.getSheetByName(SHEET_USERS));
  const avatarMap = {};
  users.forEach(u => { avatarMap[u.username] = u.avatarBase64 || ''; });

  const rows = readTable(db.ss.getSheetByName(SHEET_FRIENDS));
  const friends = [];
  const incoming = [];
  const outgoing = [];

  rows.forEach(r => {
    if (r.userA !== user.username && r.userB !== user.username) return;
    const other = r.userA === user.username ? r.userB : r.userA;
    if (r.status === 'accepted') {
      friends.push({ username: other, avatarBase64: avatarMap[other] || '' });
    } else if (r.status === 'pending') {
      if (r.requestedBy === user.username) {
        outgoing.push({ username: other, avatarBase64: avatarMap[other] || '' });
      } else {
        incoming.push({ username: other, avatarBase64: avatarMap[other] || '' });
      }
    }
  });

  return jsonOut({ ok: true, data: { friends, incoming, outgoing } });
}

function handleFriendRequest(user, req) {
  const targetName = normalizeUsername(req.targetUsername);
  if (!targetName || targetName === user.username) {
    return jsonOut({ ok: false, errorCode: 'INVALID_TARGET', message: 'Cannot add yourself.' });
  }
  const db = getDb();
  const users = readTable(db.ss.getSheetByName(SHEET_USERS));
  const target = users.find(u => String(u.username).toLowerCase() === targetName.toLowerCase());
  if (!target || target.disabled === true || target.disabled === 'true') {
    return jsonOut({ ok: false, errorCode: 'USER_NOT_FOUND', message: 'User not found.' });
  }

  const key = pairKey(user.username, target.username);
  const sheet = db.ss.getSheetByName(SHEET_FRIENDS);
  const rows = readTable(sheet);
  const existing = rows.find(r => r.pairKey === key);
  if (existing) {
    if (existing.status === 'accepted') {
      return jsonOut({ ok: false, errorCode: 'ALREADY_FRIENDS', message: 'Already friends.' });
    }
    if (existing.requestedBy !== user.username) {
      // Mutual request accepts immediately
      sheet.getRange(existing._row, 4).setValue('accepted');
      sheet.getRange(existing._row, 6).setValue(Date.now());
      return jsonOut({ ok: true, data: { status: 'accepted', username: target.username } });
    }
    return jsonOut({ ok: true, data: { status: 'pending', username: target.username } });
  }

  const sorted = [user.username, target.username].sort();
  sheet.appendRow([key, sorted[0], sorted[1], 'pending', user.username, Date.now()]);
  return jsonOut({ ok: true, data: { status: 'pending', username: target.username } });
}

function handleFriendRespond(user, req) {
  const other = normalizeUsername(req.username);
  const accept = Boolean(req.accept);
  const db = getDb();
  const sheet = db.ss.getSheetByName(SHEET_FRIENDS);
  const key = pairKey(user.username, other);
  const rows = readTable(sheet);
  const existing = rows.find(r => r.pairKey === key && r.status === 'pending' && r.requestedBy !== user.username);
  if (!existing) {
    return jsonOut({ ok: false, errorCode: 'REQUEST_NOT_FOUND', message: 'Friend request not found.' });
  }
  if (accept) {
    sheet.getRange(existing._row, 4).setValue('accepted');
    sheet.getRange(existing._row, 6).setValue(Date.now());
    return jsonOut({ ok: true, data: { status: 'accepted' } });
  } else {
    sheet.deleteRow(existing._row);
    return jsonOut({ ok: true, data: { status: 'rejected' } });
  }
}

function handleFriendRemove(user, req) {
  const other = normalizeUsername(req.username);
  const db = getDb();
  const sheet = db.ss.getSheetByName(SHEET_FRIENDS);
  const key = pairKey(user.username, other);
  const rows = readTable(sheet);
  const existing = rows.find(r => r.pairKey === key);
  if (existing) sheet.deleteRow(existing._row);
  return jsonOut({ ok: true, data: { removed: true } });
}

function areFriends(db, u1, u2) {
  const rows = readTable(db.ss.getSheetByName(SHEET_FRIENDS));
  const key = pairKey(u1, u2);
  return rows.some(r => r.pairKey === key && r.status === 'accepted');
}

// ==========================================
// Groups & Revision Sync (LockService)
// ==========================================

function loadGroupFile(driveFileId) {
  const file = DriveApp.getFileById(driveFileId);
  return { file, data: JSON.parse(file.getBlob().getDataAsString('UTF-8')) };
}

function saveGroupFile(file, groupObj) {
  file.setContent(JSON.stringify(groupObj));
}

function isMember(group, username) {
  return Array.isArray(group.members) && group.members.some(m => m.username === username);
}

function isRoot(user) {
  return String(user.role || '').toLowerCase() === 'root';
}

function handleGroupsList(user) {
  const db = getDb();
  const indexRows = readTable(db.ss.getSheetByName(SHEET_GROUPS));
  const joined = [];
  const invites = [];

  indexRows.forEach(row => {
    try {
      const { data: g } = loadGroupFile(row.driveFileId);
      if (isMember(g, user.username)) {
        joined.push(summarizeGroup(g));
      } else if (Array.isArray(g.pendingInvites) && g.pendingInvites.includes(user.username)) {
        invites.push(summarizeGroup(g));
      }
    } catch (e) {
      // Skip missing Drive files gracefully
    }
  });

  return jsonOut({ ok: true, data: { groups: joined, invites } });
}

function summarizeGroup(g) {
  return {
    groupId: g.groupId,
    title: g.title,
    docHash: g.docHash,
    docType: g.docType,
    admin: g.admin,
    joiningMode: g.joiningMode,
    joinCode: g.joiningMode === 'share_link' ? g.joinCode : '',
    revision: g.revision,
    members: g.members || [],
    updatedAt: g.updatedAt
  };
}

function handleGroupCreate(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const title = String(req.title || '').trim().slice(0, 120);
    const docHash = String(req.docHash || '').trim();
    const docType = String(req.docType || 'epub').trim();
    if (!title || !docHash) {
      return jsonOut({ ok: false, errorCode: 'INVALID_GROUP', message: 'Title and document hash are required.' });
    }
    const db = getDb();
    const groupId = 'grp_' + Utilities.getUuid().replace(/-/g, '').slice(0, 16);
    const now = Date.now();
    const groupObj = {
      groupId: groupId,
      title: title,
      docHash: docHash,
      docType: docType,
      admin: user.username,
      joiningMode: 'admin_invites',
      joinCode: '',
      revision: 1,
      members: [{ username: user.username, joinedAt: now, progress: 0.0, progressLabel: '' }],
      pendingInvites: [],
      items: [],       // shared notes, comments, quotes, voice note metadata
      processedMutations: [],
      createdAt: now,
      updatedAt: now
    };
    const file = db.folder.createFile('group_' + groupId + '.json', JSON.stringify(groupObj), MimeType.PLAIN_TEXT);
    db.ss.getSheetByName(SHEET_GROUPS).appendRow([groupId, file.getId(), docHash, title, now, now]);
    return jsonOut({ ok: true, data: { group: summarizeGroup(groupObj) } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupJoinCode(user, req) {
  const code = String(req.joinCode || '').trim();
  if (!code) {
    return jsonOut({ ok: false, errorCode: 'INVALID_CODE', message: 'Join code is required.' });
  }
  if (!checkRateLimit('join_' + user.username, 15, 300)) {
    return jsonOut({ ok: false, errorCode: 'RATE_LIMITED', message: 'Too many join attempts.' });
  }

  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const indexRows = readTable(db.ss.getSheetByName(SHEET_GROUPS));
    for (let i = 0; i < indexRows.length; i++) {
      const { file, data: g } = loadGroupFile(indexRows[i].driveFileId);
      if (g.joiningMode === 'share_link' && g.joinCode && g.joinCode === code) {
        if (!isMember(g, user.username)) {
          g.members.push({ username: user.username, joinedAt: Date.now(), progress: 0.0, progressLabel: '' });
          g.pendingInvites = (g.pendingInvites || []).filter(u => u !== user.username);
          g.revision += 1;
          g.updatedAt = Date.now();
          saveGroupFile(file, g);
        }
        return jsonOut({ ok: true, data: { group: summarizeGroup(g) } });
      }
    }
    return jsonOut({ ok: false, errorCode: 'CODE_NOT_FOUND', message: 'Invalid or disabled join code.' });
  } finally {
    lock.releaseLock();
  }
}

function findGroupRow(db, groupId) {
  const rows = readTable(db.ss.getSheetByName(SHEET_GROUPS));
  return rows.find(r => r.groupId === groupId);
}

function handleGroupInvite(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    if (g.admin !== user.username) {
      return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Only the group admin can invite members.' });
    }
    const target = normalizeUsername(req.targetUsername);
    if (!areFriends(db, user.username, target)) {
      return jsonOut({ ok: false, errorCode: 'NOT_FRIENDS', message: 'You can only invite friends.' });
    }
    if (isMember(g, target)) {
      return jsonOut({ ok: true, data: { alreadyMember: true } });
    }
    g.pendingInvites = g.pendingInvites || [];
    if (!g.pendingInvites.includes(target)) {
      g.pendingInvites.push(target);
      g.updatedAt = Date.now();
      saveGroupFile(file, g);
    }
    return jsonOut({ ok: true, data: { invited: target } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupRespondInvite(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    const pending = g.pendingInvites || [];
    if (!pending.includes(user.username)) {
      return jsonOut({ ok: false, errorCode: 'INVITE_NOT_FOUND', message: 'Invitation not found.' });
    }
    g.pendingInvites = pending.filter(u => u !== user.username);
    if (req.accept && !isMember(g, user.username)) {
      g.members.push({ username: user.username, joinedAt: Date.now(), progress: 0.0, progressLabel: '' });
      g.revision += 1;
    }
    g.updatedAt = Date.now();
    saveGroupFile(file, g);
    return jsonOut({ ok: true, data: { accepted: Boolean(req.accept), group: summarizeGroup(g) } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupSettings(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    if (g.admin !== user.username) {
      return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Only admin can change group settings.' });
    }
    if (req.joiningMode === 'admin_invites') {
      g.joiningMode = 'admin_invites';
      g.joinCode = '';
    } else if (req.joiningMode === 'share_link') {
      g.joiningMode = 'share_link';
      if (!g.joinCode || req.resetJoinCode) {
        g.joinCode = sha256Hex(Utilities.getUuid() + ':' + g.groupId).slice(0, 10).toUpperCase();
      }
    } else if (req.resetJoinCode && g.joiningMode === 'share_link') {
      g.joinCode = sha256Hex(Utilities.getUuid() + ':' + g.groupId).slice(0, 10).toUpperCase();
    }
    g.revision += 1;
    g.updatedAt = Date.now();
    saveGroupFile(file, g);
    return jsonOut({ ok: true, data: { group: summarizeGroup(g) } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupRemoveMember(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    if (g.admin !== user.username) {
      return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Only admin can remove members.' });
    }
    const target = normalizeUsername(req.targetUsername);
    if (target === g.admin) {
      return jsonOut({ ok: false, errorCode: 'CANNOT_REMOVE_ADMIN', message: 'Transfer admin before removing yourself.' });
    }
    g.members = g.members.filter(m => m.username !== target);
    g.revision += 1;
    g.updatedAt = Date.now();
    saveGroupFile(file, g);
    return jsonOut({ ok: true, data: { group: summarizeGroup(g) } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupTransferAdmin(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    if (g.admin !== user.username) {
      return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Only admin can transfer ownership.' });
    }
    const target = normalizeUsername(req.newAdmin);
    if (!isMember(g, target)) {
      return jsonOut({ ok: false, errorCode: 'NOT_A_MEMBER', message: 'Target user must be a member.' });
    }
    g.admin = target;
    g.revision += 1;
    g.updatedAt = Date.now();
    saveGroupFile(file, g);
    return jsonOut({ ok: true, data: { group: summarizeGroup(g) } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupLeave(user, req) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);
    if (!isMember(g, user.username)) {
      return jsonOut({ ok: false, errorCode: 'NOT_A_MEMBER', message: 'You are not a member of this group.' });
    }
    if (g.admin === user.username && g.members.length > 1) {
      return jsonOut({ ok: false, errorCode: 'TRANSFER_REQUIRED', message: 'Transfer admin ownership before leaving.' });
    }

    const keepNotes = req.keepNotes !== false;
    g.members = g.members.filter(m => m.username !== user.username);
    if (!keepNotes) {
      const now = Date.now();
      g.revision += 1;
      g.items.forEach(item => {
        if (item.author === user.username && !item.deleted) {
          item.deleted = true;
          item.deletedAt = now;
          item.updatedAt = now;
          item.revision = g.revision;
          if (item.voiceDriveFileId) {
            try { DriveApp.getFileById(item.voiceDriveFileId).setTrashed(true); } catch (e) {}
          }
        }
      });
    } else {
      g.revision += 1;
    }
    g.updatedAt = Date.now();
    saveGroupFile(file, g);
    return jsonOut({ ok: true, data: { left: true } });
  } finally {
    lock.releaseLock();
  }
}

function handleGroupSync(user, req) {
  const groupId = String(req.groupId || '');
  const lastRevision = Number(req.lastRevision || 0);
  const mutations = Array.isArray(req.mutations) ? req.mutations : [];
  const progressUpdate = req.progressUpdate || null;

  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const db = getDb();
    const row = findGroupRow(db, groupId);
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { file, data: g } = loadGroupFile(row.driveFileId);

    if (!isMember(g, user.username)) {
      return jsonOut({ ok: false, errorCode: 'NOT_A_MEMBER', message: 'Membership required.' });
    }

    let changed = false;
    g.processedMutations = g.processedMutations || [];
    const seenMuts = new Set(g.processedMutations);

    if (progressUpdate && typeof progressUpdate.progress === 'number') {
      const member = g.members.find(m => m.username === user.username);
      if (member) {
        const clamped = Math.max(0, Math.min(1, progressUpdate.progress));
        if (member.progress !== clamped || member.progressLabel !== String(progressUpdate.progressLabel || '')) {
          member.progress = clamped;
          member.progressLabel = String(progressUpdate.progressLabel || '').slice(0, 80);
          member.furthestPosition = Math.max(Number(member.furthestPosition || 0), clamped);
          member.updatedAt = Date.now();
          changed = true;
        }
      }
    }

    mutations.forEach(mut => {
      if (!mut || !mut.mutationId || !mut.itemId) return;
      if (seenMuts.has(mut.mutationId)) return; // Idempotent retry
      seenMuts.add(mut.mutationId);
      g.processedMutations.push(mut.mutationId);
      if (g.processedMutations.length > 500) {
        g.processedMutations = g.processedMutations.slice(-300);
      }

      const now = Date.now();
      const idx = g.items.findIndex(it => it.id === mut.itemId);
      if (mut.op === 'delete') {
        if (idx >= 0 && g.items[idx].author === user.username) {
          g.revision += 1;
          g.items[idx].deleted = true;
          g.items[idx].deletedAt = now;
          g.items[idx].updatedAt = now;
          g.items[idx].revision = g.revision;
          changed = true;
        }
      } else if (mut.op === 'upsert' && mut.item) {
        if (idx >= 0) {
          if (g.items[idx].author !== user.username) return; // Only author can edit
          g.revision += 1;
          g.items[idx] = Object.assign({}, g.items[idx], mut.item, {
            id: mut.itemId,
            author: user.username,
            updatedAt: now,
            revision: g.revision,
            deleted: false
          });
        } else {
          g.revision += 1;
          g.items.push(Object.assign({}, mut.item, {
            id: mut.itemId,
            author: user.username,
            createdAt: mut.item.createdAt || now,
            updatedAt: now,
            revision: g.revision,
            deleted: false
          }));
        }
        changed = true;
      }
    });

    if (changed) {
      g.updatedAt = Date.now();
      saveGroupFile(file, g);
    }

    const deltaItems = g.items.filter(it => Number(it.revision || 0) > lastRevision);
    return jsonOut({
      ok: true,
      data: {
        group: summarizeGroup(g),
        revision: g.revision,
        items: deltaItems
      }
    });
  } finally {
    lock.releaseLock();
  }
}

// ==========================================
// Ephemeral 1:1 Chat Relay (CacheService only)
// ==========================================

function chatInboxKey(username) {
  return 'chat_inbox_' + sha256Hex(username);
}

function presenceKey(username) {
  return 'chat_pres_' + sha256Hex(username);
}

function handleChatPoll(user) {
  const cache = CacheService.getScriptCache();
  cache.put(presenceKey(user.username), String(Date.now()), CHAT_TTL_SEC);
  const raw = cache.get(chatInboxKey(user.username));
  const messages = raw ? JSON.parse(raw) : [];
  return jsonOut({ ok: true, data: { messages } });
}

function handleChatSend(user, req) {
  const to = normalizeUsername(req.toUsername);
  const messageId = String(req.messageId || '').trim();
  const text = String(req.text || '');
  const quotePayload = req.quotePayload || null;

  if (!to || !messageId || (!text && !quotePayload)) {
    return jsonOut({ ok: false, errorCode: 'INVALID_CHAT', message: 'Recipient, messageId and text are required.' });
  }
  if (text.length > 4000) {
    return jsonOut({ ok: false, errorCode: 'MESSAGE_TOO_LONG', message: 'Message exceeds 4000 characters.' });
  }

  const db = getDb();
  if (!areFriends(db, user.username, to)) {
    return jsonOut({ ok: false, errorCode: 'NOT_FRIENDS', message: 'You can only chat with friends.' });
  }

  const cache = CacheService.getScriptCache();
  cache.put(presenceKey(user.username), String(Date.now()), CHAT_TTL_SEC);

  const lastSeenRaw = cache.get(presenceKey(to));
  if (!lastSeenRaw || (Date.now() - Number(lastSeenRaw)) > PRESENCE_OFFLINE_MS) {
    return jsonOut({ ok: false, errorCode: 'RECIPIENT_OFFLINE', message: 'Unable to connect to the other device' });
  }

  const lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    const key = chatInboxKey(to);
    const raw = cache.get(key);
    const list = raw ? JSON.parse(raw) : [];
    if (!list.some(m => m.messageId === messageId)) {
      list.push({
        messageId: messageId,
        from: user.username,
        text: text,
        quotePayload: quotePayload,
        sentAt: Date.now()
      });
      cache.put(key, JSON.stringify(list), CHAT_TTL_SEC);
    }
    return jsonOut({ ok: true, data: { relayed: true, messageId } });
  } finally {
    lock.releaseLock();
  }
}

function handleChatAck(user, req) {
  const ids = Array.isArray(req.messageIds) ? req.messageIds : [];
  const cache = CacheService.getScriptCache();
  cache.put(presenceKey(user.username), String(Date.now()), CHAT_TTL_SEC);

  const lock = LockService.getScriptLock();
  lock.waitLock(5000);
  try {
    const key = chatInboxKey(user.username);
    const raw = cache.get(key);
    if (raw) {
      const idSet = new Set(ids);
      const remaining = JSON.parse(raw).filter(m => !idSet.has(m.messageId));
      if (remaining.length === 0) {
        cache.remove(key);
      } else {
        cache.put(key, JSON.stringify(remaining), CHAT_TTL_SEC);
      }
    }
    return jsonOut({ ok: true, data: { acked: ids.length } });
  } finally {
    lock.releaseLock();
  }
}

// ==========================================
// Phase 6: Voice Notes (Private Drive files)
// ==========================================

function handleVoiceUpload(user, req) {
  const groupId = String(req.groupId || '');
  const noteId = String(req.noteId || '');
  const base64Data = String(req.base64Data || '');
  if (!groupId || !noteId || !base64Data) {
    return jsonOut({ ok: false, errorCode: 'INVALID_VOICE', message: 'Missing voice payload.' });
  }
  const bytes = Utilities.base64Decode(base64Data);
  if (bytes.length === 0 || bytes.length > MAX_VOICE_BYTES) {
    return jsonOut({ ok: false, errorCode: 'VOICE_SIZE_LIMIT', message: 'Voice note must be under 500 KB.' });
  }
  const db = getDb();
  const row = findGroupRow(db, groupId);
  if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
  const { data: g } = loadGroupFile(row.driveFileId);
  if (!isMember(g, user.username)) {
    return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Membership required.' });
  }

  const blob = Utilities.newBlob(bytes, 'audio/mp4', 'voice_' + noteId + '.m4a');
  const file = db.folder.createFile(blob);
  return jsonOut({ ok: true, data: { driveFileId: file.getId(), sizeBytes: bytes.length } });
}

function handleVoiceDownload(user, req) {
  const groupId = String(req.groupId || '');
  const driveFileId = String(req.driveFileId || '');
  const db = getDb();
  const row = findGroupRow(db, groupId);
  if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
  const { data: g } = loadGroupFile(row.driveFileId);
  if (!isMember(g, user.username) && !isRoot(user)) {
    return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Membership required.' });
  }
  const item = (g.items || []).find(it => it.voiceDriveFileId === driveFileId && !it.deleted);
  if (!item) {
    return jsonOut({ ok: false, errorCode: 'VOICE_NOT_FOUND', message: 'Recording not found or deleted.' });
  }
  const file = DriveApp.getFileById(driveFileId);
  const b64 = Utilities.base64Encode(file.getBlob().getBytes());
  return jsonOut({ ok: true, data: { base64Data: b64 } });
}

function handleVoiceDelete(user, req) {
  const groupId = String(req.groupId || '');
  const driveFileId = String(req.driveFileId || '');
  const db = getDb();
  const row = findGroupRow(db, groupId);
  if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
  const { data: g } = loadGroupFile(row.driveFileId);
  const item = (g.items || []).find(it => it.voiceDriveFileId === driveFileId);
  if (!item) return jsonOut({ ok: false, errorCode: 'VOICE_NOT_FOUND', message: 'Not found.' });
  if (item.author !== user.username && g.admin !== user.username && !isRoot(user)) {
    return jsonOut({ ok: false, errorCode: 'FORBIDDEN', message: 'Not authorized to delete recording.' });
  }
  try { DriveApp.getFileById(driveFileId).setTrashed(true); } catch (e) {}
  return jsonOut({ ok: true, data: { deleted: true } });
}

// ==========================================
// Root User Privileged Actions
// ==========================================

function logRootAction(db, actor, action, target, details) {
  db.ss.getSheetByName(SHEET_AUDIT).appendRow([
    new Date().toISOString(),
    actor.username,
    action,
    target || '',
    details || ''
  ]);
}

function backupGroupFile(db, groupObj) {
  const name = 'backup_group_' + groupObj.groupId + '_' + Date.now() + '.json';
  const file = db.folder.createFile(name, JSON.stringify(groupObj), MimeType.PLAIN_TEXT);
  return file.getId();
}

function handleRootAction(user, action, req) {
  if (!isRoot(user)) {
    return jsonOut({ ok: false, errorCode: 'ROOT_REQUIRED', message: 'Root privileges required.' });
  }
  const db = getDb();

  if (action === 'root_list_groups') {
    const rows = readTable(db.ss.getSheetByName(SHEET_GROUPS));
    const list = rows.map(r => {
      try {
        const { data: g } = loadGroupFile(r.driveFileId);
        return summarizeGroup(g);
      } catch (e) {
        return { groupId: r.groupId, title: r.title, error: 'Missing Drive file' };
      }
    });
    logRootAction(db, user, action, 'all', 'Listed ' + list.length + ' groups');
    return jsonOut({ ok: true, data: { groups: list } });
  }

  if (action === 'root_list_users') {
    const users = readTable(db.ss.getSheetByName(SHEET_USERS)).map(u => ({
      username: u.username,
      role: u.role,
      disabled: u.disabled === true || u.disabled === 'true',
      createdAt: u.createdAt
    }));
    logRootAction(db, user, action, 'all', 'Listed ' + users.length + ' users');
    return jsonOut({ ok: true, data: { users } });
  }

  if (action === 'root_get_group') {
    const row = findGroupRow(db, String(req.groupId || ''));
    if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
    const { data: g } = loadGroupFile(row.driveFileId);
    logRootAction(db, user, action, g.groupId, 'Viewed group file');
    return jsonOut({ ok: true, data: { group: g } });
  }

  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    if (action === 'root_update_group') {
      const row = findGroupRow(db, String(req.groupId || ''));
      if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
      const { file, data: g } = loadGroupFile(row.driveFileId);
      backupGroupFile(db, g);
      if (req.newAdmin) g.admin = String(req.newAdmin);
      if (req.joiningMode === 'admin_invites' || req.joiningMode === 'share_link') {
        g.joiningMode = req.joiningMode;
        if (g.joiningMode === 'admin_invites') g.joinCode = '';
      }
      if (req.resetJoinCode) {
        g.joinCode = sha256Hex(Utilities.getUuid()).slice(0, 10).toUpperCase();
      }
      if (req.addMember && !isMember(g, req.addMember)) {
        g.members.push({ username: req.addMember, joinedAt: Date.now(), progress: 0, progressLabel: '' });
      }
      if (req.removeMember) {
        g.members = g.members.filter(m => m.username !== req.removeMember);
      }
      g.revision += 1;
      g.updatedAt = Date.now();
      saveGroupFile(file, g);
      logRootAction(db, user, action, g.groupId, JSON.stringify(req));
      return jsonOut({ ok: true, data: { group: summarizeGroup(g) } });
    }

    if (action === 'root_remove_item') {
      const row = findGroupRow(db, String(req.groupId || ''));
      if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
      const { file, data: g } = loadGroupFile(row.driveFileId);
      backupGroupFile(db, g);
      const item = (g.items || []).find(it => it.id === req.itemId);
      if (item) {
        g.revision += 1;
        item.deleted = true;
        item.deletedAt = Date.now();
        item.updatedAt = Date.now();
        item.revision = g.revision;
        if (item.voiceDriveFileId) {
          try { DriveApp.getFileById(item.voiceDriveFileId).setTrashed(true); } catch (e) {}
        }
        saveGroupFile(file, g);
      }
      logRootAction(db, user, action, req.groupId, 'Removed item ' + req.itemId);
      return jsonOut({ ok: true, data: { removed: true } });
    }

    if (action === 'root_delete_group') {
      const row = findGroupRow(db, String(req.groupId || ''));
      if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
      const { file, data: g } = loadGroupFile(row.driveFileId);
      backupGroupFile(db, g);
      file.setTrashed(true);
      db.ss.getSheetByName(SHEET_GROUPS).deleteRow(row._row);
      logRootAction(db, user, action, req.groupId, 'Deleted group');
      return jsonOut({ ok: true, data: { deleted: true } });
    }

    if (action === 'root_user_action') {
      const targetName = normalizeUsername(req.targetUsername);
      const sheet = db.ss.getSheetByName(SHEET_USERS);
      const users = readTable(sheet);
      const target = users.find(u => u.username === targetName);
      if (!target) return jsonOut({ ok: false, errorCode: 'USER_NOT_FOUND', message: 'User not found.' });
      if (req.op === 'disable') {
        sheet.getRange(target._row, 7).setValue(true);
        revokeUserTokens(db.ss, targetName);
      } else if (req.op === 'enable') {
        sheet.getRange(target._row, 7).setValue(false);
      } else if (req.op === 'reset_password' && req.newPassword) {
        const salt = Utilities.getUuid();
        const hash = slowHashPassword(String(req.newPassword), salt);
        sheet.getRange(target._row, 3, 1, 2).setValues([[salt, hash]]);
        revokeUserTokens(db.ss, targetName);
      } else if (req.op === 'delete') {
        revokeUserTokens(db.ss, targetName);
        sheet.deleteRow(target._row);
      }
      logRootAction(db, user, action, targetName, 'op=' + req.op);
      return jsonOut({ ok: true, data: { applied: true } });
    }

    if (action === 'root_list_backups') {
      const prefix = 'backup_group_' + String(req.groupId || '') + '_';
      const files = db.folder.getFiles();
      const backups = [];
      while (files.hasNext()) {
        const f = files.next();
        if (f.getName().startsWith(prefix)) {
          backups.push({ fileId: f.getId(), name: f.getName(), updated: f.getLastUpdated().getTime() });
        }
      }
      return jsonOut({ ok: true, data: { backups } });
    }

    if (action === 'root_restore_backup') {
      const row = findGroupRow(db, String(req.groupId || ''));
      if (!row) return jsonOut({ ok: false, errorCode: 'GROUP_NOT_FOUND', message: 'Group not found.' });
      const { file, data: current } = loadGroupFile(row.driveFileId);
      backupGroupFile(db, current);
      const backupFile = DriveApp.getFileById(String(req.backupFileId || ''));
      const restored = JSON.parse(backupFile.getBlob().getDataAsString('UTF-8'));
      restored.revision = Math.max(Number(current.revision || 0), Number(restored.revision || 0)) + 1;
      restored.updatedAt = Date.now();
      saveGroupFile(file, restored);
      logRootAction(db, user, action, req.groupId, 'Restored backup ' + req.backupFileId);
      return jsonOut({ ok: true, data: { group: summarizeGroup(restored) } });
    }
  } finally {
    lock.releaseLock();
  }
  return jsonOut({ ok: false, errorCode: 'UNKNOWN_ROOT_ACTION', message: 'Unsupported root action.' });
}
