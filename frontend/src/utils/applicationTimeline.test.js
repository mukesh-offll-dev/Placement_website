import assert from 'node:assert/strict';
import { describe, it } from 'node:test';
import { eventsForStage } from './applicationTimeline.js';

const ev = (id, stageLabel, status, remarks) => ({ id, stageLabel, status, remarks });

describe('eventsForStage', () => {
  it('keeps every selection round on the interview stage', () => {
    const timeline = [ev(1, 'Application Submitted', 'DONE'), ev(2, 'Shortlisted', 'DONE'),
      ev(3, 'Round 1: Aptitude Test', 'DONE'), ev(4, 'Round 2: Technical Interview', 'DONE'),
      ev(5, 'Round 3: HR Interview', 'UPCOMING'), ev(6, 'Selected', 'DONE')];
    assert.deepEqual(eventsForStage(timeline, 3).map((e) => e.id), [3, 4, 5]);
    assert.deepEqual(eventsForStage(timeline, 4).map((e) => e.id), [6]);
  });

  it('folds a "Not cleared" entry into the round it names', () => {
    const timeline = [ev(3, 'Round 1: Aptitude Test', 'DONE'), ev(4, 'Round 2: Technical Interview', 'FAILED', 'Report at 9:30.'),
      ev(5, 'Not cleared Round 2: Technical Interview', 'FAILED', 'Did not clear.')];
    const rounds = eventsForStage(timeline, 3);
    assert.equal(rounds.length, 2);
    assert.equal(rounds[1].status, 'FAILED');
    assert.equal(rounds[1].remarks, 'Report at 9:30.\nDid not clear.');
  });

  it('keeps a "Not cleared" entry whose round is missing', () => {
    const rounds = eventsForStage([ev(9, 'Not cleared Round 2: Technical Interview', 'FAILED')], 3);
    assert.deepEqual(rounds.map((e) => e.id), [9]);
  });
});
