import axiosClient from './axiosClient.js';

/**
 * Recruitment workspace and placement records API.
 * Maps to backend:
 * - AdminRecruitmentController     (/api/admin/recruitment/**)
 * - AdminPlacementRecordController (/api/admin/placement-records/**, /api/admin/placement-analytics)
 */

const data = (response) => (response?.data !== undefined ? response.data : response);

/** Drops empty values so the backend treats them as "any". */
export function cleanParams(params = {}) {
  const out = {};
  Object.entries(params).forEach(([key, value]) => {
    if (value === undefined || value === null) return;
    if (typeof value === 'string' && (value.trim() === '' || value === 'All')) return;
    out[key] = typeof value === 'string' ? value.trim() : value;
  });
  return out;
}

/**
 * Body of a bulk pipeline action. Ids are de-duplicated numbers; blank remarks/date are dropped.
 * @param {{applicationIds: Array, action: string, roundId?: any, remarks?: string, stageDate?: string, notifyStudents?: boolean}} input
 */
export function buildActionPayload({ applicationIds, action, roundId, remarks, stageDate, notifyStudents = true }) {
  const ids = [...new Set((applicationIds || []).map(Number).filter((n) => Number.isFinite(n) && n > 0))];
  const payload = { applicationIds: ids, action: String(action || '').toUpperCase(), notifyStudents: notifyStudents !== false };
  if (roundId !== undefined && roundId !== null && roundId !== '') payload.roundId = Number(roundId);
  if (remarks && remarks.trim()) payload.remarks = remarks.trim().slice(0, 255);
  if (stageDate) payload.stageDate = stageDate;
  return payload;
}

/** Body of a round create/edit. position is 1-based (omit to add last). */
export function buildRoundPayload({ roundName, roundMode, scheduledOn, description, position }) {
  const payload = { roundName: String(roundName || '').trim() };
  if (roundMode) payload.roundMode = roundMode;
  if (scheduledOn) payload.scheduledOn = scheduledOn;
  if (description && description.trim()) payload.description = description.trim();
  if (position) payload.position = Number(position);
  return payload;
}

/** Body of a manual placement record create/edit; CTC accepted in LPA (lakhs) and sent in rupees. */
export function buildRecordPayload(form) {
  const payload = {};
  const text = (v) => (typeof v === 'string' ? v.trim() : v);
  if (form.studentId) payload.studentId = Number(form.studentId);
  if (text(form.registerNumber)) payload.registerNumber = text(form.registerNumber).toUpperCase();
  if (form.companyId) payload.companyId = Number(form.companyId);
  if (text(form.companyName)) payload.companyName = text(form.companyName);
  if (text(form.jobRole)) payload.jobRole = text(form.jobRole);
  if (form.employmentType) payload.employmentType = form.employmentType;
  if (form.ctcLpa !== undefined && form.ctcLpa !== null && String(form.ctcLpa).trim() !== '') {
    const lpa = Number(form.ctcLpa);
    if (Number.isFinite(lpa) && lpa >= 0) payload.ctcValue = Math.round(lpa * 100000);
  }
  if (text(form.ctcText) !== undefined) payload.ctcText = text(form.ctcText) || '';
  if (form.placementDate) payload.placementDate = form.placementDate;
  if (text(form.academicYear)) payload.academicYear = text(form.academicYear);
  if (form.recruitmentOutcome !== undefined) payload.recruitmentOutcome = text(form.recruitmentOutcome) || '';
  if (form.remarks !== undefined) payload.remarks = text(form.remarks) || '';
  return payload;
}

/** "2026-27" style academic year (June to May) of a date. */
export function academicYearOf(date = new Date()) {
  const d = date instanceof Date ? date : new Date(date);
  const start = d.getMonth() >= 5 ? d.getFullYear() : d.getFullYear() - 1;
  return `${start}-${String((start + 1) % 100).padStart(2, '0')}`;
}

/** CTC in rupees -> "6.5 LPA" (null when absent). */
export function formatLpa(value) {
  const n = Number(value);
  if (value === null || value === undefined || !Number.isFinite(n) || n <= 0) return null;
  const lpa = n / 100000;
  return `${lpa >= 10 ? lpa.toFixed(1).replace(/\.0$/, '') : lpa.toFixed(2).replace(/\.?0+$/, '')} LPA`;
}

// ── recruitment board / pipeline ───────────────────────────────────────────────

export const getRecruitmentBoard = async (params = {}) =>
  data(await axiosClient.get('/admin/recruitment/jobs', { params: cleanParams(params) }));

export const getRecruitmentYears = async () => data(await axiosClient.get('/admin/recruitment/academic-years'));

export const getJobPipeline = async (jobId) => data(await axiosClient.get(`/admin/recruitment/jobs/${jobId}`));

export const addRound = async (jobId, round) =>
  data(await axiosClient.post(`/admin/recruitment/jobs/${jobId}/rounds`, buildRoundPayload(round)));

export const updateRound = async (jobId, roundId, round) =>
  data(await axiosClient.put(`/admin/recruitment/jobs/${jobId}/rounds/${roundId}`, buildRoundPayload(round)));

export const deleteRound = async (jobId, roundId) =>
  data(await axiosClient.delete(`/admin/recruitment/jobs/${jobId}/rounds/${roundId}`));

export const reorderRounds = async (jobId, roundIds) =>
  data(await axiosClient.put(`/admin/recruitment/jobs/${jobId}/rounds/order`, { roundIds: roundIds.map(Number) }));

/** Returns the whole envelope so callers can show its message ("3 updated, 1 skipped"). */
export const runPipelineAction = async (jobId, input) =>
  axiosClient.post(`/admin/recruitment/jobs/${jobId}/actions`, buildActionPayload(input));

export const archiveJob = async (jobId) => data(await axiosClient.post(`/admin/recruitment/jobs/${jobId}/archive`));

export const unarchiveJob = async (jobId) => data(await axiosClient.post(`/admin/recruitment/jobs/${jobId}/unarchive`));

export const exportJobApplicants = async (jobId) =>
  axiosClient.get(`/admin/recruitment/jobs/${jobId}/export`, { responseType: 'blob' });

// ── placement records / analytics ──────────────────────────────────────────────

export const getPlacementRecords = async (params = {}) =>
  data(await axiosClient.get('/admin/placement-records', { params: cleanParams(params) }));

export const getPlacementRecordFilters = async () => data(await axiosClient.get('/admin/placement-records/filters'));

export const createPlacementRecord = async (form) =>
  data(await axiosClient.post('/admin/placement-records', buildRecordPayload(form)));

export const updatePlacementRecord = async (id, form) =>
  data(await axiosClient.put(`/admin/placement-records/${id}`, buildRecordPayload(form)));

export const revokePlacementRecord = async (id, reason) =>
  data(await axiosClient.post(`/admin/placement-records/${id}/revoke`, { reason: String(reason || '').trim() }));

export const restorePlacementRecord = async (id) =>
  data(await axiosClient.post(`/admin/placement-records/${id}/restore`));

export const exportPlacementRecords = async (params = {}) =>
  axiosClient.get('/admin/placement-records/export', { params: cleanParams(params), responseType: 'blob' });

export const getPlacementAnalytics = async (params = {}) =>
  data(await axiosClient.get('/admin/placement-analytics', { params: cleanParams(params) }));
