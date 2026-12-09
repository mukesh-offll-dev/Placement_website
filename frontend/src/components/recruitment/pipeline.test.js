import assert from 'node:assert/strict';
import { test } from 'node:test';
import { eligibleFor, filterApplicants, pipelineStages, roundProgress } from './pipeline.js';

const rounds = [
  { id: 10, roundNumber: 1, roundName: 'Aptitude' },
  { id: 11, roundNumber: 2, roundName: 'HR' },
];
const applicants = [
  { applicationId: 1, status: 'APPLIED', studentName: 'Asha', registerNumber: '8301', departmentCode: 'CSE' },
  { applicationId: 2, status: 'INTERVIEW', currentRoundId: 10, studentName: 'Bala', registerNumber: '8302', departmentCode: 'ECE', batch: '2022-2026',
    roundResults: [{ roundId: 10, result: 'PENDING' }] },
  { applicationId: 3, status: 'INTERVIEW', currentRoundId: 11, studentName: 'Chitra', registerNumber: '8303', departmentCode: 'CSE',
    roundResults: [{ roundId: 10, result: 'CLEARED' }, { roundId: 11, result: 'PENDING' }] },
  { applicationId: 4, status: 'REJECTED', studentName: 'Dev', registerNumber: '8304', departmentCode: 'CSE' },
  { applicationId: 5, status: 'INTERVIEW', currentRoundId: null, studentName: 'Ezhil', registerNumber: '8305', departmentCode: 'CSE' },
];

test('pipelineStages counts statuses and the candidates in each round', () => {
  const stages = Object.fromEntries(pipelineStages(applicants, rounds).map((s) => [s.key, s.count]));
  assert.equal(stages.all, 5);
  assert.equal(stages['status:APPLIED'], 1);
  assert.equal(stages['round:10'], 1);
  assert.equal(stages['round:11'], 1);
  assert.equal(stages['round:none'], 1);
  assert.equal(stages['status:REJECTED'], 1);
});

test('filterApplicants by stage, search and department', () => {
  assert.deepEqual(filterApplicants(applicants, { stage: 'round:11' }, rounds).map((a) => a.applicationId), [3]);
  assert.deepEqual(filterApplicants(applicants, { stage: 'round:none' }, rounds).map((a) => a.applicationId), [5]);
  assert.deepEqual(filterApplicants(applicants, { search: '8302' }, rounds).map((a) => a.applicationId), [2]);
  assert.deepEqual(filterApplicants(applicants, { department: 'ECE' }, rounds).map((a) => a.applicationId), [2]);
  assert.equal(filterApplicants(applicants, { stage: 'status:SELECTED' }, rounds).length, 0);
  assert.deepEqual(filterApplicants(applicants, { batch: '2022-2026' }, rounds).map((a) => a.applicationId), [2]);
});

test('eligibleFor lists only applicants the action applies to', () => {
  assert.deepEqual(eligibleFor('CLEAR_ROUND', applicants).map((a) => a.applicationId), [2, 3, 5]);
  assert.deepEqual(eligibleFor('REOPEN', applicants).map((a) => a.applicationId), [4]);
  assert.deepEqual(eligibleFor('UNKNOWN', applicants), []);
});

test('roundProgress gives each round its result in order', () => {
  assert.deepEqual(roundProgress(applicants[2], rounds).map((p) => p.result), ['CLEARED', 'PENDING']);
  assert.deepEqual(roundProgress(applicants[0], rounds).map((p) => p.result), [null, null]);
});
