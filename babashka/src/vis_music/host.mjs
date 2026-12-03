// File operations and native audio setup run in the session jail.
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { copyFile, link, mkdir, mkdtemp, readFile, rename, rm, stat, writeFile } from 'node:fs/promises';
import { basename, dirname, join } from 'node:path';

// Keep these versions and checksums in sync with js/package-lock.json.
const packages = {
  'node-web-audio-api': ['2.3.0', 'pMt4Lozrg2jSiAdWpttAIFey2SH0W+dFr2o8yWWF2FjUbpc1NLyyax2W815re6vL/rfbDc9J1Y4XiLEr7144LQ=='],
  caller: ['1.1.0', 'n+21IZC3j06YpCWaxmUy5AnVqhmCIM2bQtqQyy00HJlmStRt6kwDX5F9Z97pqwAB+G/tgSz6q/kUBbNyQzIubw=='],
  'webidl-conversions': ['8.0.1', 'BMhLD/Sw+GbJC21C/UgyaZX41nPt8bUTg+jWyDeg7e7YN4xOM05YPSIXceACnXVtqyEw/LMClUQMtMZ+PGGpqQ=='],
};

async function fileStat(path) {
  if (!path) return null;
  try {
    return await stat(path);
  } catch (e) {
    if (e.code === 'ENOENT' || e.code === 'ENOTDIR' || e.code === 'ENAMETOOLONG') return null;
    throw e;
  }
}

const nativeName = `node-web-audio-api.${process.platform}-${process.arch}.node`;
const installed = async (dir) => (await Promise.all([
  nativeName,
  'package.json',
  'node_modules/caller/package.json',
  'node_modules/webidl-conversions/package.json',
].map((file) => fileStat(join(dir, file))))).every((file) => file?.isFile());

async function webaudio(cache) {
  const [version] = packages['node-web-audio-api'];
  const home = join(cache, 'webaudio', version);
  if (await installed(home)) return home;
  await mkdir(dirname(home), { recursive: true });
  const work = await mkdtemp(join(dirname(home), '.download-'));
  const fresh = join(work, 'audio');
  try {
    for (const [name, [version, digest]] of Object.entries(packages)) {
      const target = name === 'node-web-audio-api' ? fresh : join(fresh, 'node_modules', name);
      await mkdir(target, { recursive: true });
      const url = `https://registry.npmjs.org/${name}/-/${name}-${version}.tgz`;
      const response = await fetch(url, { signal: AbortSignal.timeout(120_000) });
      if (!response.ok) throw new Error(`cannot download ${name} ${version}: HTTP ${response.status}`);
      const bytes = Buffer.from(await response.arrayBuffer());
      if (createHash('sha512').update(bytes).digest('base64') !== digest) {
        throw new Error(`the ${name} ${version} download does not match its checksum`);
      }
      const tarball = join(work, `${name}.tgz`);
      await writeFile(tarball, bytes);
      const args = ['-xzf', tarball, '--strip-components', '1', '-C', target];
      const tar = spawnSync('tar', args, { encoding: 'utf8' });
      if (tar.error?.code === 'ENOENT') throw new Error('install tar to set up Web Audio');
      if (tar.status !== 0) throw new Error(`cannot unpack ${name} ${version}: ${tar.stderr || tar.error}`);
    }
    if (!await installed(fresh)) throw new Error(`node-web-audio-api has no binary for ${process.platform}-${process.arch}`);
    try {
      await rename(fresh, home);
    } catch (e) {
      // A concurrent installer can have completed the same cache first.
      if (!await installed(home)) throw e;
    }
    return home;
  } finally {
    await rm(work, { recursive: true, force: true });
  }
}

const ops = {
  webaudio: ({ path }) => webaudio(path),
  exists: async ({ path }) => !!await fileStat(path),
  read: async ({ path }) => (await fileStat(path))?.isFile()
    ? new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(await readFile(path))
    : null,
  write: async ({ path, code, overwrite }) => {
    await mkdir(dirname(path), { recursive: true });
    const work = await mkdtemp(join(dirname(path), `.${basename(path)}.partial-`));
    try {
      const partial = join(work, basename(path));
      await writeFile(partial, code, 'utf8');
      if (overwrite) await rename(partial, path);
      else await link(partial, path);
    } finally {
      await rm(work, { recursive: true, force: true });
    }
    return true;
  },
  'render-dir': async ({ path }) => mkdtemp(join(path, 'music-render-')),
  'encode-dir': async ({ path }) => {
    await mkdir(dirname(path), { recursive: true });
    return mkdtemp(join(dirname(path), '.music-encode-'));
  },
  remove: async ({ path }) => { await rm(path, { recursive: true, force: true }); return true; },
  copy: async ({ from, path }) => { await copyFile(from, path); return true; },
  replace: async ({ from, path }) => { await rename(from, path); return (await stat(path)).size; },
};

let text = '';
process.stdin.setEncoding('utf8');
for await (const chunk of process.stdin) text += chunk;
try {
  const { op, ...args } = JSON.parse(text);
  const value = await ops[op](args);
  process.stdout.write(JSON.stringify({ value }));
} catch (e) {
  process.stdout.write(JSON.stringify({ error: e.message, code: e.code }));
}
