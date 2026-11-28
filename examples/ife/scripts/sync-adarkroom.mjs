import { cpSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const project = fileURLToPath(new URL('..', import.meta.url));
const source = resolve(project, 'docs/reference/adarkroom');
const target = resolve(project, 'public/adarkroom');

if (!existsSync(source)) {
  throw new Error(`A Dark Room reference is missing: ${source}`);
}

rmSync(target, { recursive: true, force: true });
mkdirSync(dirname(target), { recursive: true });
cpSync(source, target, { recursive: true });

const indexPath = resolve(target, 'index.html');
const index = readFileSync(indexPath, 'utf8');
const offline = index
  .replace(
    /<script src="https:\/\/ajax\.googleapis\.com\/ajax\/libs\/jquery\/1\.10\.1\/jquery\.min\.js"><\/script>\s*<script>\s*if\(!window\.jQuery\) \{\s*document\.write\('<script src="lib\/jquery\.min\.js"><\\\/script>'\)\s*\}\s*<\/script>/,
    '<script src="lib/jquery.min.js"></script>',
  )
  .replace(
    /\s*<script async src="https:\/\/www\.googletagmanager\.com\/gtag\/js[^"]*"><\/script>[\s\S]*?<script>\s*window\.dataLayer = window\.dataLayer \|\| \[\];[\s\S]*?<\/script>/,
    '',
  )
  .replace(
    '</head>',
    `  <style>
    .ife-theme-switch {
      position: fixed;
      right: 10px;
      bottom: 10px;
      z-index: 100;
      color: #666;
      font-size: 13px;
      text-decoration: none;
    }
    .ife-theme-switch:hover { color: #111; text-decoration: underline; }
  </style>
</head>`,
  )
  .replace(
    '</body>',
    '  <a class="ife-theme-switch" href="../ember.html">ember theme</a>\n</body>',
  );

writeFileSync(indexPath, offline);
console.log(`Synced complete A Dark Room runtime to ${target}`);
