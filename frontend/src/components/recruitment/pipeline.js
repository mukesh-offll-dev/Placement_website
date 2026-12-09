/**
 * Pure helpers of the recruitment workspace (kept out of the components so node --test covers them).
 */

export const STATUS_LABEL = {
  APPLIED: 'Applied',
  UNDER_REVIEW: 'Under review',
  SHORTLISTED: 'Shortlisted',
  INTERVIEW: 'In rounds',
  SELECTED: 'Selected',
  REJECTED: 'Rejected',
  WITHDRAWN: 'Withdrawn',
};

export const STATUS_BADGE = {
  APPLIED: 'bg-gray-100 text-gray-700 border-gray-200',
  UNDER_REVIEW: 'bg-amber-50 text-amber-700 border-amber-200',
  SHORTLISTED: 'bg-blue-50 text-blue-700 border-blue-200',
  INTERVIEW: 'bg-purple-50 text-purple-700 border-purple-200',
  SELECTED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  REJECTED: 'bg-rose-50 text-rose-700 border-rose-200',
  WITHDRAWN: 'bg-slate-100 text-slate-600 border-slate-200',
};

/** Round result dot colours (full class names so Tailwind keeps them). */
export const RESULT_DOT = {
  PENDING: 'bg-amber-400',
  CLEARED: 'bg-emerald-500',
  NOT_CLEARED: 'bg-rose-500',
  ABSENT: 'bg-slate-400',
};

export const RESULT_LABEL = {
  PENDING: 'In progress',
  CLEARED: 'Cleared',
  NOT_CLEARED: 'Not cleared',
  ABSENT: 'Absent',
};

/**
 * Actions offered on the bulk bar / drawer, with the statuses they apply to (others are skipped by
 * the server with a reason; the UI only greys out buttons that cannot apply to anyone selected).
 */
export const ACTIONS = {
  REVIEW: { label: 'Mark under review', short: 'Review', from: ['APPLIED', 'SHORTLISTED', 'INTERVIEW'], tone: 'neutral' },
  SHORTLIST: { label: 'Shortlist', short: 'Shortlist', from: ['APPLIED', 'UNDER_REVIEW', 'INTERVIEW'], tone: 'blue' },
  MOVE_TO_ROUND: { label: 'Move to round', short: 'Move to round', from: ['APPLIED', 'UNDER_REVIEW', 'SHORTLISTED', 'INTERVIEW'], tone: 'purple', needsRound: true },
  CLEAR_ROUND: { label: 'Cleared current round', short: 'Cleared round', from: ['INTERVIEW'], tone: 'purple' },
  SELECT: { label: 'Select (final offer)', short: 'Select', from: ['APPLIED', 'UNDER_REVIEW', 'SHORTLISTED', 'INTERVIEW'], tone: 'green' },
  REJECT: { label: 'Reject', short: 'Reject', from: ['APPLIED', 'UNDER_REVIEW', 'SHORTLISTED', 'INTERVIEW', 'SELECTED'], tone: 'red' },
  MARK_ABSENT: { label: 'Absent for current round', short: 'Absent', from: ['INTERVIEW'], tone: 'red' },
  REOPEN: { label: 'Reopen for review', short: 'Reopen', from: ['REJECTED'], tone: 'neutral' },
};

/** Applicants an action can apply to, out of the given ones. */
export function eligibleFor(action, applicants) {
  const from = ACTIONS[action]?.from || [];
  return (applicants || []).filter((a) => from.includes(a.status));
}

/**
 * Pipeline filter chips: everyone, each status before the rounds, each round (candidates in it
 * now), then the outcomes. Counts come from the applicants themselves so they always agree.
 */
export function pipelineStages(applicants = [], rounds = []) {
  const list = applicants || [];
  const count = (pred) => list.filter(pred).length;
  const stages = [
    { key: 'all', label: 'All', count: list.length },
    { key: 'status:APPLIED', label: 'Applied', count: count((a) => a.status === 'APPLIED') },
    { key: 'status:UNDER_REVIEW', label: 'Under review', count: count((a) => a.status === 'UNDER_REVIEW') },
    { key: 'status:SHORTLISTED', label: 'Shortlisted', count: count((a) => a.status === 'SHORTLISTED') },
  ];
  (rounds || []).forEach((r) => {
    stages.push({
      key: `round:${r.id}`,
      label: `R${r.roundNumber} · ${r.roundName}`,
      count: count((a) => a.status === 'INTERVIEW' && a.currentRoundId === r.id),
    });
  });
  const unassigned = count((a) => a.status === 'INTERVIEW' && !(rounds || []).some((r) => r.id === a.currentRoundId));
  if (unassigned) stages.push({ key: 'round:none', label: 'Interview (no round)', count: unassigned });
  stages.push(
    { key: 'status:SELECTED', label: 'Selected', count: count((a) => a.status === 'SELECTED') },
    { key: 'status:REJECTED', label: 'Rejected', count: count((a) => a.status === 'REJECTED') },
    { key: 'status:WITHDRAWN', label: 'Withdrawn', count: count((a) => a.status === 'WITHDRAWN') },
  );
  return stages;
}

/** Applicants matching a stage chip, a search text, a department and a batch. */
export function filterApplicants(applicants = [], { stage = 'all', search = '', department = '', batch = '' } = {}, rounds = []) {
  const q = search.trim().toLowerCase();
  return (applicants || []).filter((a) => {
    if (stage.startsWith('status:') && a.status !== stage.slice(7)) return false;
    if (stage === 'round:none') {
      if (a.status !== 'INTERVIEW' || (rounds || []).some((r) => r.id === a.currentRoundId)) return false;
    } else if (stage.startsWith('round:') && (a.status !== 'INTERVIEW' || String(a.currentRoundId) !== stage.slice(6))) {
      return false;
    }
    if (department && a.departmentCode !== department) return false;
    if (batch && a.batch !== batch) return false;
    if (q && !`${a.studentName || ''} ${a.registerNumber || ''} ${a.email || ''}`.toLowerCase().includes(q)) return false;
    return true;
  });
}

/** The result of each round for one applicant, in round order (missing = not reached). */
export function roundProgress(applicant, rounds = []) {
  const byRound = new Map((applicant?.roundResults || []).map((r) => [r.roundId, r]));
  return (rounds || []).map((round) => ({ round, result: byRound.get(round.id)?.result || null, detail: byRound.get(round.id) || null }));
}

/** Ready-made round names for the rounds manager. */
export const ROUND_TEMPLATES = ['Aptitude Test', 'Coding Test', 'Group Discussion', 'Technical Interview', 'HR Interview'];
