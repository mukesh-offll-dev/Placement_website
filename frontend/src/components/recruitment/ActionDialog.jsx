import { useState } from 'react';
import { AlertTriangle, CheckCircle2, Loader2 } from 'lucide-react';
import { Field, FormError, Modal } from '../students/Modal';
import { ACTIONS, eligibleFor } from './pipeline';
import { runPipelineAction } from '../../services/api/recruitmentService';

const TONE_BUTTON = {
  neutral: 'bg-gray-800 hover:bg-gray-900',
  blue: 'bg-blue-600 hover:bg-blue-700',
  purple: 'bg-purple-600 hover:bg-purple-700',
  green: 'bg-emerald-600 hover:bg-emerald-700',
  red: 'bg-rose-600 hover:bg-rose-700',
};

/**
 * Confirms a pipeline action for one or many applicants: optional round, date and remarks, and
 * whether students are notified. Shows what was updated and what was skipped (with reasons).
 */
export default function ActionDialog({ jobId, action, applicants, rounds, initialRoundId, onClose, onDone }) {
  const meta = ACTIONS[action];
  const [roundId, setRoundId] = useState(initialRoundId ? String(initialRoundId) : String(rounds?.[0]?.id || ''));
  const [stageDate, setStageDate] = useState('');
  const [remarks, setRemarks] = useState('');
  const [notify, setNotify] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);

  const applicable = eligibleFor(action, applicants);
  const notApplicable = applicants.length - applicable.length;
  const selectedRound = rounds?.find((r) => String(r.id) === roundId);
  const names = new Map(applicants.map((a) => [a.applicationId, a.studentName || a.registerNumber]));

  const submit = async (e) => {
    e.preventDefault();
    if (meta.needsRound && !roundId) {
      setError('Add a selection round first (Rounds tab).');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const res = await runPipelineAction(jobId, {
        applicationIds: applicants.map((a) => a.applicationId),
        action,
        roundId: meta.needsRound ? roundId : undefined,
        stageDate: stageDate || undefined,
        remarks,
        notifyStudents: notify,
      });
      const data = res?.data || { updated: [], skipped: [] };
      onDone?.(data);
      if (!data.skipped?.length) {
        onClose();
      } else {
        setResult(data);
      }
    } catch (err) {
      setError(err?.message || 'The action failed');
    } finally {
      setBusy(false);
    }
  };

  if (result) {
    return (
      <Modal title={`${meta.label}: done`} onClose={onClose}>
        <div className="space-y-4">
          <p className="flex items-center gap-2 text-sm text-emerald-700 font-semibold">
            <CheckCircle2 className="w-4 h-4" /> {result.updated.length} updated
          </p>
          <div>
            <p className="flex items-center gap-2 text-sm text-amber-700 font-semibold mb-2">
              <AlertTriangle className="w-4 h-4" /> {result.skipped.length} left unchanged
            </p>
            <ul className="max-h-60 overflow-y-auto divide-y divide-gray-100 border border-gray-100 rounded-xl text-sm">
              {result.skipped.map((s) => (
                <li key={s.applicationId} className="px-3 py-2">
                  <span className="font-medium text-gray-800">{s.studentName || names.get(s.applicationId) || `#${s.applicationId}`}</span>
                  <span className="text-gray-500"> — {s.reason}</span>
                </li>
              ))}
            </ul>
          </div>
          <div className="flex justify-end">
            <button type="button" onClick={onClose} className="px-4 py-2 rounded-xl bg-gray-900 text-white text-sm font-semibold">Close</button>
          </div>
        </div>
      </Modal>
    );
  }

  return (
    <Modal title={meta.label} locked={busy} onClose={onClose}
      subtitle={applicants.length === 1 ? applicants[0].studentName : `${applicants.length} applicants selected`}>
      <form onSubmit={submit} className="space-y-4">
        {notApplicable > 0 && (
          <p className="text-xs bg-amber-50 border border-amber-200 text-amber-800 rounded-lg px-3 py-2">
            {notApplicable} of the selected cannot take this step from their current status; they will be left unchanged.
          </p>
        )}
        {meta.needsRound && (
          <Field label="Round" htmlFor="action-round">
            {rounds?.length ? (
              <select id="action-round" value={roundId} onChange={(e) => setRoundId(e.target.value)}
                className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm">
                {rounds.map((r) => <option key={r.id} value={r.id}>Round {r.roundNumber}: {r.roundName}</option>)}
              </select>
            ) : (
              <p className="text-sm text-gray-500">This job has no rounds yet. Add them in the Rounds tab.</p>
            )}
          </Field>
        )}
        {(meta.needsRound || action === 'CLEAR_ROUND') && (
          <Field label="Date of the round (optional)" htmlFor="action-date"
            hint={selectedRound?.scheduledOn && meta.needsRound ? `Defaults to the round's date (${selectedRound.scheduledOn})` : 'A future date shows as upcoming to the student'}>
            <input id="action-date" type="date" value={stageDate} onChange={(e) => setStageDate(e.target.value)}
              className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm" />
          </Field>
        )}
        <Field label="Remarks (optional)" htmlFor="action-remarks" hint="Shown to the student in the notification and on their timeline">
          <textarea id="action-remarks" rows={3} maxLength={255} value={remarks} onChange={(e) => setRemarks(e.target.value)}
            className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm resize-none"
            placeholder={action === 'MOVE_TO_ROUND' ? 'e.g. Report to Lab 3 at 9:30 AM with your ID card' : ''} />
        </Field>
        <label className="flex items-center gap-2 text-sm text-gray-700">
          <input type="checkbox" checked={notify} onChange={(e) => setNotify(e.target.checked)} className="rounded border-gray-300" />
          Notify the students (in-app, email and phone)
        </label>
        <FormError message={error} />
        <div className="flex justify-end gap-2 pt-1">
          <button type="button" onClick={onClose} disabled={busy}
            className="px-4 py-2 rounded-xl border border-gray-200 text-sm font-semibold text-gray-700 hover:bg-gray-50">Cancel</button>
          <button type="submit" disabled={busy || applicable.length === 0 || (meta.needsRound && !rounds?.length)}
            className={`inline-flex items-center gap-2 px-4 py-2 rounded-xl text-white text-sm font-semibold disabled:opacity-50 ${TONE_BUTTON[meta.tone]}`}>
            {busy && <Loader2 className="w-4 h-4 animate-spin" />}
            {meta.short}{applicable.length > 1 ? ` ${applicable.length}` : ''}
          </button>
        </div>
      </form>
    </Modal>
  );
}
