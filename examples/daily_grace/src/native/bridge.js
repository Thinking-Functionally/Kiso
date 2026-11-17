// Native bridge: Kiso cannot import npm packages directly, so all Capacitor access
// lives here and is exposed to ClojureScript as `window.dgNative`.
import { Capacitor, SystemBars } from '@capacitor/core';
import { CapacitorSQLite, SQLiteConnection } from '@capacitor-community/sqlite';
import { LocalNotifications } from '@capacitor/local-notifications';
import { Share } from '@capacitor/share';

// Bump when public/assets/databases/bibles.db changes so installed copies are replaced.
const BIBLE_DATA_VERSION = 1;
const VERSION_KEY = 'dg.bibleDataVersion';

const USER_SCHEMA = `
  CREATE TABLE IF NOT EXISTS journal_entries (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    entry_date TEXT NOT NULL,
    ref_label TEXT NOT NULL DEFAULT '',
    translation TEXT NOT NULL DEFAULT '',
    book_id INTEGER,
    chapter INTEGER,
    verse_start INTEGER,
    verse_end INTEGER,
    scripture TEXT NOT NULL DEFAULT '',
    observation TEXT NOT NULL DEFAULT '',
    application TEXT NOT NULL DEFAULT '',
    prayer TEXT NOT NULL DEFAULT '',
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
  );
  CREATE INDEX IF NOT EXISTS idx_journal_date ON journal_entries (entry_date DESC, id DESC);
  CREATE TABLE IF NOT EXISTS plan_done (
    day TEXT NOT NULL,
    slot TEXT NOT NULL,
    PRIMARY KEY (day, slot)
  );
  CREATE TABLE IF NOT EXISTS memo_cards (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ref_label TEXT NOT NULL,
    text TEXT NOT NULL,
    due TEXT NOT NULL,
    interval INTEGER NOT NULL DEFAULT 0,
    ease REAL NOT NULL DEFAULT 2.5
  );
`;

const sqlite = new SQLiteConnection(CapacitorSQLite);
let bibles = null;
let user = null;

async function open(name, readonly) {
  const exists = (await sqlite.isConnection(name, readonly)).result;
  const conn = exists
    ? await sqlite.retrieveConnection(name, readonly)
    : await sqlite.createConnection(name, false, 'no-encryption', 1, readonly);
  await conn.open();
  return conn;
}

async function init() {
  if (!Capacitor.isNativePlatform()) {
    throw new Error('Web storage is not implemented yet. Run on Android or iOS.');
  }
  const installed = Number(localStorage.getItem(VERSION_KEY) || 0);
  await sqlite.copyFromAssets(installed !== BIBLE_DATA_VERSION);
  localStorage.setItem(VERSION_KEY, String(BIBLE_DATA_VERSION));
  bibles = await open('bibles', true);
  user = await open('userdata', false);
  await user.execute(USER_SCHEMA);
  const cols = (await user.query('PRAGMA table_info(journal_entries)')).values || [];
  if (!cols.some((c) => c.name === 'template')) {
    await user.execute("ALTER TABLE journal_entries ADD COLUMN template TEXT NOT NULL DEFAULT 'soap'");
  }
  return true;
}

async function bibleQuery(sql, params) {
  return (await bibles.query(sql, params || [])).values || [];
}

async function userQuery(sql, params) {
  return (await user.query(sql, params || [])).values || [];
}

async function userRun(sql, params) {
  const res = await user.run(sql, params || [], true, 'no');
  return { lastId: res.changes ? res.changes.lastId : null };
}

function setSystemBars(dark) {
  if (!Capacitor.isNativePlatform()) return Promise.resolve();
  return SystemBars.setStyle({ style: dark ? 'DARK' : 'LIGHT' }).catch(() => {});
}

const REMINDER_ID = 1;

// Returns 'granted', 'denied' or 'off'. Schedules a repeating daily notification.
async function setReminder(enabled, hour, minute, title, body) {
  if (!Capacitor.isNativePlatform()) return 'denied';
  await LocalNotifications.cancel({ notifications: [{ id: REMINDER_ID }] });
  if (!enabled) return 'off';
  let perm = await LocalNotifications.checkPermissions();
  if (perm.display !== 'granted') perm = await LocalNotifications.requestPermissions();
  if (perm.display !== 'granted') return 'denied';
  await LocalNotifications.schedule({
    notifications: [{
      id: REMINDER_ID, title, body,
      schedule: { on: { hour, minute }, allowWhileIdle: true },
    }],
  });
  return 'granted';
}

async function shareText(title, text) {
  if (!Capacitor.isNativePlatform()) return false;
  try { await Share.share({ title, text, dialogTitle: title }); return true; } catch (e) { return false; }
}

window.dgNative = { shareText, init, bibleQuery, userQuery, userRun, setSystemBars, setReminder };
