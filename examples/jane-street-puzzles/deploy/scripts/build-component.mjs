import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { copyFile, mkdir, readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { spawn } from 'node:child_process';

const root = fileURLToPath(new URL('../../', import.meta.url));
const deploy = join(root, 'deploy');
const output = join(deploy, 'dist');
const kiso = join(root, 'node_modules/@thinking-functionally/kiso/bin/kiso.js');

function run(command, args) {
  return new Promise((resolve, reject) => {
    const child = spawn(command, args, {
      cwd: root,
      env: { ...process.env, ORTOOLS_WASM_CLOUD_NOTICE: '0' },
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    let stderr = '';
    child.stderr.on('data', (chunk) => { stderr += chunk; });
    child.once('error', reject);
    child.once('close', (code) => {
      if (code === 0) resolve();
      else reject(new Error(`${command} ${args.join(' ')} exited ${code}: ${stderr.slice(-4000)}`));
    });
  });
}

export async function buildDeployment() {
  await mkdir(output, { recursive: true });
  await run(process.execPath, [
    kiso, 'build', 'deploy/src/kernel.cljs', '--worker', '--handler', 'handle',
    '--runtime', 'stub', '--out-dir', output,
  ]);
  await run('wasm-tools', ['strip', 'deploy/dist/kernel.wasm', '-o', 'deploy/dist/kernel.release.wasm']);
  await copyFile(join(output, 'kernel.release.wasm'), join(output, 'kernel.wasm'));
  await run('wasm-tools', ['parse', 'deploy/adapter/env.wat', '-o', 'deploy/dist/env-adapter.wasm']);
  await run('wasm-tools', ['parse', 'deploy/adapter/host.wat', '-o', 'deploy/dist/host-adapter.wasm']);
  await run('wasm-tools', ['parse', 'deploy/adapter/kernel-component.wat', '-o', 'deploy/dist/kernel-wrapper.wasm']);
  await run('wasm-tools', [
    'component', 'embed', 'deploy/wit/kernel.wit', 'deploy/dist/kernel-wrapper.wasm',
    '--world', 'jane-street-kernel', '--dummy-names', 'legacy',
    '-o', 'deploy/dist/kernel-wrapper.embedded.wasm',
  ]);
  await run('wasm-tools', [
    'component', 'new', 'deploy/dist/kernel-wrapper.embedded.wasm',
    '--adapt', 'kernel=deploy/dist/kernel.wasm',
    '--adapt', 'env=deploy/dist/env-adapter.wasm',
    '--adapt', 'host=deploy/dist/host-adapter.wasm',
    '-o', 'deploy/dist/kernel.component.wasm',
  ]);
  await run('wasm-tools', [
    'strip', 'deploy/dist/kernel.component.wasm',
    '-o', 'deploy/dist/kernel.component.release.wasm',
  ]);
  await copyFile(
    join(output, 'kernel.component.release.wasm'),
    join(output, 'kernel.component.wasm'),
  );
  await run('wasm-tools', ['validate', 'deploy/dist/kernel.wasm']);
  await run('wasm-tools', ['validate', 'deploy/dist/kernel.component.wasm']);
  const core = await readFile(join(output, 'kernel.wasm'));
  const component = await readFile(join(output, 'kernel.component.wasm'));
  const source = await readFile(join(deploy, 'src/kernel.cljs'));
  const wit = await readFile(join(deploy, 'wit/kernel.wit'));
  const manifest = {
    schemaVersion: 1,
    apiVersion: '0.1.0',
    target: 'miniflare',
    componentModel: true,
    stripped: true,
    sourceSha256: createHash('sha256').update(source).digest('hex'),
    witSha256: createHash('sha256').update(wit).digest('hex'),
    coreWasmSha256: createHash('sha256').update(core).digest('hex'),
    componentSha256: createHash('sha256').update(component).digest('hex'),
    coreBytes: core.length,
    componentBytes: component.length,
  };
  await writeFile(join(output, 'manifest.json'), `${JSON.stringify(manifest, null, 2)}\n`);
  assert.equal(manifest.apiVersion, '0.1.0');
  return manifest;
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  console.log(JSON.stringify(await buildDeployment(), null, 2));
}
