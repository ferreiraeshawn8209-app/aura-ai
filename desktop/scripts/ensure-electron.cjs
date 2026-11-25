#!/usr/bin/env node
'use strict';

/**
 * Makes the documented install path produce a runnable app.
 *
 * The `electron` package downloads its ~150 MB binary from its own `postinstall` hook. When install
 * scripts are disabled (npm `ignore-scripts`, a security wrapper, or a corporate npm policy) that
 * hook is skipped, and `electron .` then fails with "Electron failed to install correctly" until
 * somebody downloads the binary by hand. This script closes that gap: it runs Electron's own
 * installer only when the binary is actually missing, so it is a no-op on a healthy install.
 *
 * Usage:
 *   node scripts/ensure-electron.cjs           download only if missing
 *   node scripts/ensure-electron.cjs --check   report status, download nothing
 *   node scripts/ensure-electron.cjs --force   re-unpack, ignoring the current path.txt
 */

const fs = require('node:fs');
const path = require('node:path');
const { spawnSync } = require('node:child_process');

const desktopDir = path.resolve(__dirname, '..');
const electronDir = path.join(desktopDir, 'node_modules', 'electron');
const installScript = path.join(electronDir, 'install.js');

const flags = new Set(process.argv.slice(2));
const checkOnly = flags.has('--check');
const force = flags.has('--force');

const log = (message) => process.stdout.write(`[electron] ${message}\n`);
const fail = (message) => {
  process.stderr.write(`[electron] ${message}\n`);
  process.exit(1);
};

function installedBinary() {
  let name;
  try {
    name = fs.readFileSync(path.join(electronDir, 'path.txt'), 'utf8').trim();
  } catch {
    return null;
  }
  if (!name) return null;
  const binary = path.join(electronDir, 'dist', name);
  return fs.existsSync(binary) ? binary : null;
}

if (!fs.existsSync(installScript)) {
  fail('node_modules/electron is missing. Run "npm install" in desktop/ first.');
}

if (force) {
  // install.js decides "already installed" from dist/version plus path.txt, so removing path.txt
  // makes it re-unpack from the download cache without touching anything outside node_modules.
  try {
    fs.rmSync(path.join(electronDir, 'path.txt'));
  } catch {
    /* nothing to remove */
  }
}

const binary = installedBinary();
if (binary && !force) {
  log(`ready (${path.relative(desktopDir, binary)})`);
  process.exit(0);
}

if (checkOnly) {
  log('binary missing; run "node scripts/ensure-electron.cjs" to download it.');
  process.exit(1);
}

log('binary missing; downloading Electron (about 150 MB, one time).');
const result = spawnSync(process.execPath, [installScript], {
  cwd: electronDir,
  stdio: 'inherit',
  env: process.env,
});

if (result.error) {
  fail(`could not start Electron's installer: ${result.error.message}`);
}
if (result.status !== 0) {
  fail(
    `Electron download failed (exit ${result.status}). Check the network or proxy and retry.\n` +
      'A mirror can be used, for example:\n' +
      '  ELECTRON_MIRROR=https://npmmirror.com/mirrors/electron/ npm start\n' +
      'Nothing else was changed.'
  );
}

const after = installedBinary();
if (!after) {
  fail(
    "Electron's installer finished but the binary is still missing. " +
      'Delete desktop/node_modules/electron and run "npm install" again.'
  );
}

log(`ready (${path.relative(desktopDir, after)})`);
