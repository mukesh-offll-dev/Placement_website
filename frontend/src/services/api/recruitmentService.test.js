import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  academicYearOf,
  buildActionPayload,
  buildRecordPayload,
  buildRoundPayload,
  cleanParams,
  formatLpa,
} from './recruitmentService.js';

test('cleanParams drops blanks and "All"', () => {
  assert.deepEqual(cleanParams({ view: 'CURRENT', search: '  ', academicYear: 'All', page: 0, x: null, q: ' tcs ' }),
    { view: 'CURRENT', page: 0, q: 'tcs' });
});

test('buildActionPayload de-duplicates ids and drops empty extras', () => {
  assert.deepEqual(buildActionPayload({ applicationIds: ['3', 3, 'x', 7], action: 'shortlist' }),
    { applicationIds: [3, 7], action: 'SHORTLIST', notifyStudents: true });
  assert.deepEqual(buildActionPayload({ applicationIds: [1], action: 'MOVE_TO_ROUND', roundId: '9', remarks: '  Lab 2 ', stageDate: '2026-12-20', notifyStudents: false }),
    { applicationIds: [1], action: 'MOVE_TO_ROUND', notifyStudents: false, roundId: 9, remarks: 'Lab 2', stageDate: '2026-12-20' });
});

test('buildRoundPayload trims and keeps only set fields', () => {
  assert.deepEqual(buildRoundPayload({ roundName: ' HR ', roundMode: '', description: ' ' }), { roundName: 'HR' });
  assert.deepEqual(buildRoundPayload({ roundName: 'Tech', roundMode: 'ONLINE', scheduledOn: '2026-12-01', description: 'x', position: '2' }),
    { roundName: 'Tech', roundMode: 'ONLINE', scheduledOn: '2026-12-01', description: 'x', position: 2 });
});

test('buildRecordPayload converts LPA to rupees and upper-cases the register number', () => {
  const p = buildRecordPayload({ registerNumber: ' 830123ab ', companyName: ' TCS ', jobRole: 'SDE', ctcLpa: '6.5', placementDate: '2026-02-01' });
  assert.equal(p.registerNumber, '830123AB');
  assert.equal(p.companyName, 'TCS');
  assert.equal(p.ctcValue, 650000);
  assert.equal(buildRecordPayload({ ctcLpa: '' }).ctcValue, undefined);
  assert.equal(buildRecordPayload({ ctcLpa: '-1' }).ctcValue, undefined);
});

test('academicYearOf runs June to May', () => {
  assert.equal(academicYearOf(new Date(2026, 5, 1)), '2026-27');
  assert.equal(academicYearOf(new Date(2027, 4, 31)), '2026-27');
  assert.equal(academicYearOf(new Date(2099, 11, 1)), '2099-00');
});

test('formatLpa', () => {
  assert.equal(formatLpa(650000), '6.5 LPA');
  assert.equal(formatLpa(1200000), '12 LPA');
  assert.equal(formatLpa(350000), '3.5 LPA');
  assert.equal(formatLpa(0), null);
  assert.equal(formatLpa(null), null);
});
