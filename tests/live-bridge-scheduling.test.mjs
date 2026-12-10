import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

test('board mutation bursts coalesce without starving scans', () => {
  const kotlin = readFileSync('app/src/main/java/com/example/live/AcasWebBridgeScripts.kt', 'utf8');
  const body = kotlin.match(/function scheduleScan\(\) \{([\s\S]*?)\n          \}/)?.[1];
  assert.ok(body, 'scheduleScan must be present in the shipped injection script');
  let calls = 0;
  let nextId = 1;
  const timers = new Map();
  const context = { window: {}, scanBoard: () => { calls++; }, setTimeout: (callback, delay) => {
    const id = nextId++;
    timers.set(id, { callback, delay });
    return id;
  } };
  const schedule = vm.runInNewContext(`(function scheduleScan() {${body}\n})`, context);
  schedule();
  for (let i = 0; i < 20; i++) schedule();
  assert.equal(timers.size, 1, 'repeated mutations must not defer the first scan');
  const [id, timer] = [...timers][0];
  assert.equal(timer.delay, 80);
  timers.delete(id);
  timer.callback();
  assert.equal(calls, 1);
  schedule();
  assert.equal(timers.size, 1, 'a later burst must schedule another scan');
});
