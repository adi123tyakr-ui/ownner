#!/usr/bin/env node
'use strict';
// Stops a server started with `npm run server` (reads server/.server.pid).
const fs = require('fs');
const path = require('path');
const pidFile = path.join(__dirname, '.server.pid');
let pid;
try { pid = Number(fs.readFileSync(pidFile, 'utf8').trim()); } catch { console.log('No running server found.'); process.exit(0); }
try {
  process.kill(pid, 'SIGTERM');
  console.log(`Stop signal sent to server (pid ${pid}).`);
} catch (e) {
  console.log(e.code === 'ESRCH' ? 'Server was not running (stale pid file removed).' : `Could not stop pid ${pid}: ${e.message}`);
  try { fs.unlinkSync(pidFile); } catch { /* ignore */ }
}
