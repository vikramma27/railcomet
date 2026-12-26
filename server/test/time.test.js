import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as c from '../src/check.js';
import { monthWindow } from '../src/quota.js';
import * as t from '../src/time.js';

test('dates turn over at midnight in India, not in UTC', () => {
  const before = Date.parse('2026-12-31T18:29:59Z'), after = Date.parse('2026-12-31T18:30:00Z');
  assert.equal(t.istDate(before), '2026-12-31');
  assert.equal(t.istDate(after), '2027-01-01');
  assert.equal(t.istMinute(before), 1439);
  assert.equal(t.istMinute(after), 0);
  assert.equal(t.ist(after), '2027-01-01T00:00:00+05:30');
  assert.equal(t.midnight('2027-01-01'), after);
});

test('instants need an offset and are given in IST', () => {
  assert.equal(t.toIst('2026-12-27T12:12:00Z'), '2026-12-27T17:42:00+05:30');
  assert.equal(t.toIst('2026-12-27T17:42:00.123+05:30'), '2026-12-27T17:42:00+05:30');
  assert.equal(t.toIst('2026-10-01T10:34:23.288000'), null);
  assert.equal(t.toIst('yesterday'), null);
  assert.equal(t.at('2026-12-31', 1445), '2027-01-01T00:05:00+05:30');
});

test('impossible dates and times are refused', () => {
  for (const d of ['2026-02-30', '2026-13-01', '26-01-01', '', null, 5]) assert.equal(t.isDate(d), false);
  assert.equal(t.isDate('2028-02-29'), true);
  assert.equal(t.fromDmy('31-02-2026'), null);
  assert.equal(t.fromDmy('31-01-2027'), '2027-01-31');
  for (const h of ['24:00', '7:05', '12:60', '', null]) assert.equal(t.clock(h), null);
  assert.equal(t.clock('08:25'), 505);
});

test('a monthly allowance may start on any day of the month', () => {
  assert.deepEqual(monthWindow('2026-12-27', 1), { from: '2026-12-01', until: '2027-01-01' });
  assert.deepEqual(monthWindow('2026-12-27', 27), { from: '2026-12-27', until: '2027-01-27' });
  assert.deepEqual(monthWindow('2026-12-26', 27), { from: '2026-11-27', until: '2026-12-27' });
  assert.deepEqual(monthWindow('2027-02-28', 31), { from: '2027-02-28', until: '2027-03-31' });
  assert.deepEqual(monthWindow('2027-02-27', 31), { from: '2027-01-31', until: '2027-02-28' });
  assert.deepEqual(monthWindow('2027-01-05', 10), { from: '2026-12-10', until: '2027-01-10' });
});

test('route times pass midnight and never run backwards', () => {
  const row = (c, a, d, day, km) => ({ c, a, d, day, km });
  const out = c.unroll([row('A', null, 1350, 1, 0), row('B', 1439, 4, 1, 50), row('C', 100, 105, 2, 90), row('D', 1430, null, 2, 400)], 'x');
  assert.deepEqual(out.map((s) => [s.a, s.d]), [[null, 1350], [1439, 1444], [1540, 1545], [2870, null]]);
  // The same halt, by a source that numbers the day it leaves.
  const other = c.unroll([row('A', null, 1350, 1, 0), row('B', 1439, 4, 2, 50), row('C', 100, 105, 2, 90)], 'x');
  assert.deepEqual([other[1].a, other[1].d], [1439, 1444]);
  assert.throws(() => c.unroll([row('A', null, 600, 1, 0), row('B', 500, 505, 1, 50)], 'x'), c.BadData);
  assert.throws(() => c.unroll([row('A', null, 600, 1, 80), row('B', 700, 705, 1, 50)], 'x'), c.BadData);
  assert.throws(() => c.unroll([row('A', null, 600, 1, 0)], 'x'), c.BadData);
});

test('running days read Monday first and can move on by a day', () => {
  assert.equal(c.week(['MON', 'WED'], 'd'), '1010000');
  assert.equal(c.week(['Mon', 'Sun'], 'd', 1), '1100000');
  assert.throws(() => c.week(['Funday'], 'd'), c.BadData);
  assert.throws(() => c.week([], 'd'), c.BadData);
});

test('kinds of train become the contract codes', () => {
  const cases = { SF: 'SF', SUPERFAST: 'SF', 'Superfast Express': 'SF', MAIL_EXPRESS: 'EXP', 'Mail/Express': 'EXP', VANDE_BHARAT: 'VB', DURONTO: 'DUR', RAJDHANI: 'RAJ', SUBURBAN: 'SUB', MEMU: 'MEMU', PASSENGER: 'PAS', 'Jan Shatabdi': 'JS', Shatabdi: 'OTH', 'Something new': 'OTH' };
  for (const [raw, want] of Object.entries(cases)) assert.equal(c.trainType(raw), want, raw);
  assert.equal(c.trainType(null), null);
});
