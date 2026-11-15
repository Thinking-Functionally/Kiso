// Builds public/assets/databases/bibles.db (read-only Bible texts) from data/source/*.json.
// Sources: midvash/bible-data (KJV, CUV 和合本 Traditional) — see docs/DATA.md.
import { DatabaseSync } from 'node:sqlite';
import { readFileSync, mkdirSync, rmSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const root = new URL('../', import.meta.url);
const outDir = fileURLToPath(new URL('public/assets/databases/', root));
const outFile = outDir + 'bibles.db';

const TRANSLATIONS = [
  { id: 'kjv', short: 'KJV', name: 'King James Version', lang: 'en', source: 'data/source/kjv.json' },
  { id: 'cuv', short: 'CUV', name: '和合本 (Traditional)', lang: 'zh', source: 'data/source/cuv.json' },
];

const ZH_NAMES = [
  '創世記', '出埃及記', '利未記', '民數記', '申命記', '約書亞記', '士師記', '路得記', '撒母耳記上', '撒母耳記下',
  '列王紀上', '列王紀下', '歷代志上', '歷代志下', '以斯拉記', '尼希米記', '以斯帖記', '約伯記', '詩篇', '箴言',
  '傳道書', '雅歌', '以賽亞書', '耶利米書', '耶利米哀歌', '以西結書', '但以理書', '何西阿書', '約珥書', '阿摩司書',
  '俄巴底亞書', '約拿書', '彌迦書', '那鴻書', '哈巴谷書', '西番雅書', '哈該書', '撒迦利亞書', '瑪拉基書',
  '馬太福音', '馬可福音', '路加福音', '約翰福音', '使徒行傳', '羅馬書', '哥林多前書', '哥林多後書', '加拉太書',
  '以弗所書', '腓立比書', '歌羅西書', '帖撒羅尼迦前書', '帖撒羅尼迦後書', '提摩太前書', '提摩太後書', '提多書',
  '腓利門書', '希伯來書', '雅各書', '彼得前書', '彼得後書', '約翰一書', '約翰二書', '約翰三書', '猶大書', '啟示錄',
];

mkdirSync(outDir, { recursive: true });
rmSync(outFile, { force: true });
const db = new DatabaseSync(outFile);

db.exec(`
  PRAGMA journal_mode = DELETE;
  CREATE TABLE translations (
    id TEXT PRIMARY KEY, short_name TEXT NOT NULL, name TEXT NOT NULL, lang TEXT NOT NULL
  );
  CREATE TABLE books (
    book_id INTEGER PRIMARY KEY, osis TEXT NOT NULL, name_en TEXT NOT NULL,
    name_zh TEXT NOT NULL, testament TEXT NOT NULL, chapters INTEGER NOT NULL
  );
  CREATE TABLE verses (
    translation TEXT NOT NULL, book_id INTEGER NOT NULL, chapter INTEGER NOT NULL,
    verse INTEGER NOT NULL, text TEXT NOT NULL,
    PRIMARY KEY (translation, book_id, chapter, verse)
  ) WITHOUT ROWID;
`);

const insTr = db.prepare('INSERT INTO translations VALUES (?, ?, ?, ?)');
const insBook = db.prepare('INSERT OR IGNORE INTO books VALUES (?, ?, ?, ?, ?, ?)');
const insVerse = db.prepare('INSERT INTO verses VALUES (?, ?, ?, ?, ?)');

let total = 0;
db.exec('BEGIN');
for (const t of TRANSLATIONS) {
  const data = JSON.parse(readFileSync(new URL(t.source, root), 'utf8'));
  insTr.run(t.id, t.short, t.name, t.lang);
  for (const b of data.books) {
    insBook.run(b.bookId, b.book, b.englishName, ZH_NAMES[b.bookId - 1], b.testament, b.chapters.length);
    for (const c of b.chapters) {
      for (const v of c.verses) {
        insVerse.run(t.id, b.bookId, c.chapter, v.number, v.text);
        total++;
      }
    }
  }
}
db.exec('COMMIT');
db.exec('PRAGMA user_version = 1; VACUUM;');

const counts = db.prepare('SELECT translation, COUNT(*) n FROM verses GROUP BY translation').all();
console.log('verses:', total, counts.map((r) => `${r.translation}=${r.n}`).join(' '));
db.close();
