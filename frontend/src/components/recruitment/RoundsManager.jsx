import { useState } from 'react';
import { ArrowDown, ArrowUp, CalendarDays, Loader2, Pencil, Plus, Trash2, Users } from 'lucide-react';
import { Field, FormError, Modal } from '../students/Modal';
import ConfirmDialog from '../ConfirmDialog';
import { addRound, deleteRound, reorderRounds, updateRound } from '../../services/api/recruitmentService';
import { toastError, toastSuccess } from '../../utils/toast';
import { ROUND_TEMPLATES } from './pipeline';

const MODES = [
  { value: '', label: 'Not set' },
  { value: 'ONLINE', label: 'Online' },
  { value: 'OFFLINE', label: 'On campus' },
  { value: 'HYBRID', label: 'Hybrid' },
];

const EMPTY = { roundName: '', roundMode: '', scheduledOn: '', description: '', position: '' };

function RoundForm({ initial, count, onSubmit, onClose, title }) {
  const [form, setForm] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    if (!form.roundName.trim()) {
      setError('Give the round a name');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await onSubmit(form);
      onClose();
    } catch (err) {
      setError(err?.message || 'Could not save the round');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal title={title} onClose={onClose} locked={busy}>
      <form onSubmit={submit} className="space-y-4">
        <Field label="Round name" htmlFor="round-name">
          <input id="round-name" value={form.roundName} onChange={set('roundName')} maxLength={120} autoFocus
            className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm" placeholder="e.g. Technical Interview" />
        </Field>
        {!initial.roundName && (
          <div className="flex flex-wrap gap-1.5">
            {ROUND_TEMPLATES.map((t) => (
              <button key={t} type="button" onClick={() => setForm((f) => ({ ...f, roundName: t }))}
                className="text-xs px-2.5 py-1 rounded-full border border-gray-200 text-gray-600 hover:bg-blue-50 hover:border-blue-200">{t}</button>
            ))}
          </div>
        )}
        <div className="grid grid-cols-2 gap-3">
          <Field label="Mode" htmlFor="round-mode">
            <select id="round-mode" value={form.roundMode} onChange={set('roundMode')} className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm">
              {MODES.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
            </select>
          </Field>
          <Field label="Date" htmlFor="round-date">
            <input id="round-date" type="date" value={form.scheduledOn || ''} onChange={set('scheduledOn')}
              className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm" />
          </Field>
        </div>
        <Field label="Details for students (optional)" htmlFor="round-desc" hint="Venue, duration, what to bring. Sent with the notification when candidates are moved in.">
          <textarea id="round-desc" rows={3} maxLength={500} value={form.description || ''} onChange={set('description')}
            className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm resize-none" />
        </Field>
        <Field label="Position" htmlFor="round-pos">
          <select id="round-pos" value={form.position} onChange={set('position')} className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm">
            <option value="">{initial.roundName ? 'Keep where it is' : 'Last'}</option>
            {Array.from({ length: initial.roundName ? count : count + 1 }, (_, i) => (
              <option key={i + 1} value={i + 1}>Round {i + 1}</option>
            ))}
          </select>
        </Field>
        <FormError message={error} />
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onClose} className="px-4 py-2 rounded-xl border border-gray-200 text-sm font-semibold text-gray-700">Cancel</button>
          <button type="submit" disabled={busy} className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-blue-600 text-white text-sm font-semibold disabled:opacity-50">
            {busy && <Loader2 className="w-4 h-4 animate-spin" />} Save round
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** Add, edit, reorder and remove a job's selection rounds. Results stay attached when rounds move. */
export default function RoundsManager({ jobId, rounds, readOnly, onChanged }) {
  const [editing, setEditing] = useState(null); // 'new' | round
  const [removing, setRemoving] = useState(null);
  const [busy, setBusy] = useState(false);

  const run = async (fn, message) => {
    setBusy(true);
    try {
      const pipeline = await fn();
      onChanged(pipeline);
      if (message) toastSuccess(message);
    } catch (err) {
      toastError(err);
    } finally {
      setBusy(false);
    }
  };

  const move = (index, delta) => {
    const ids = rounds.map((r) => r.id);
    const [id] = ids.splice(index, 1);
    ids.splice(index + delta, 0, id);
    run(() => reorderRounds(jobId, ids));
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between gap-3">
        <p className="text-sm text-gray-500">
          {rounds.length ? 'Candidates move through these rounds in order. Reordering keeps everyone’s results.' : 'No rounds yet. Add the selection process for this job.'}
        </p>
        {!readOnly && (
          <button type="button" onClick={() => setEditing('new')}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-blue-600 text-white text-sm font-semibold hover:bg-blue-700 shrink-0">
            <Plus className="w-4 h-4" /> Add round
          </button>
        )}
      </div>

      <ol className="space-y-3">
        {rounds.map((r, i) => (
          <li key={r.id} className="bg-white border border-gray-200 rounded-2xl p-4 flex items-start gap-4">
            <div className="w-9 h-9 rounded-xl bg-purple-50 text-purple-700 font-bold flex items-center justify-center shrink-0">{r.roundNumber}</div>
            <div className="min-w-0 flex-1">
              <p className="font-semibold text-gray-900">{r.roundName}</p>
              <p className="text-xs text-gray-500 flex flex-wrap items-center gap-x-3 gap-y-1 mt-0.5">
                {r.roundMode && <span>{MODES.find((m) => m.value === r.roundMode)?.label}</span>}
                {r.scheduledOn && <span className="inline-flex items-center gap-1"><CalendarDays className="w-3.5 h-3.5" />{r.scheduledOn}</span>}
                <span className="inline-flex items-center gap-1"><Users className="w-3.5 h-3.5" />{r.inRound} in round</span>
                <span className="text-emerald-700">{r.cleared} cleared</span>
                <span className="text-rose-700">{r.notCleared} not cleared</span>
                {r.absent > 0 && <span className="text-slate-500">{r.absent} absent</span>}
              </p>
              {r.description && <p className="text-xs text-gray-600 mt-2 bg-gray-50 rounded-lg px-2.5 py-1.5">{r.description}</p>}
            </div>
            {!readOnly && (
              <div className="flex items-center gap-1 shrink-0">
                <button type="button" disabled={busy || i === 0} onClick={() => move(i, -1)} aria-label={`Move ${r.roundName} up`}
                  className="p-1.5 rounded-lg hover:bg-gray-100 disabled:opacity-30"><ArrowUp className="w-4 h-4" /></button>
                <button type="button" disabled={busy || i === rounds.length - 1} onClick={() => move(i, 1)} aria-label={`Move ${r.roundName} down`}
                  className="p-1.5 rounded-lg hover:bg-gray-100 disabled:opacity-30"><ArrowDown className="w-4 h-4" /></button>
                <button type="button" disabled={busy} onClick={() => setEditing(r)} aria-label={`Edit ${r.roundName}`}
                  className="p-1.5 rounded-lg hover:bg-gray-100"><Pencil className="w-4 h-4" /></button>
                <button type="button" disabled={busy} onClick={() => setRemoving(r)} aria-label={`Remove ${r.roundName}`}
                  className="p-1.5 rounded-lg hover:bg-rose-50 text-rose-600"><Trash2 className="w-4 h-4" /></button>
              </div>
            )}
          </li>
        ))}
      </ol>

      {editing && (
        <RoundForm
          title={editing === 'new' ? 'Add round' : `Edit round ${editing.roundNumber}`}
          count={rounds.length}
          initial={editing === 'new' ? EMPTY : { ...EMPTY, ...editing, roundMode: editing.roundMode || '', scheduledOn: editing.scheduledOn || '', description: editing.description || '', position: '' }}
          onClose={() => setEditing(null)}
          onSubmit={async (form) => {
            const pipeline = editing === 'new' ? await addRound(jobId, form) : await updateRound(jobId, editing.id, form);
            onChanged(pipeline);
            toastSuccess(editing === 'new' ? 'Round added' : 'Round updated');
          }}
        />
      )}

      <ConfirmDialog
        open={Boolean(removing)}
        title={`Remove ${removing?.roundName || 'round'}?`}
        message={removing?.inRound
          ? `${removing.inRound} candidate(s) are in this round. Move them to another round first.`
          : 'Results recorded for this round are removed. Each student’s timeline history stays.'}
        confirmLabel="Remove round"
        busy={busy}
        onCancel={() => setRemoving(null)}
        onConfirm={async () => {
          const r = removing;
          await run(() => deleteRound(jobId, r.id), 'Round removed');
          setRemoving(null);
        }}
      />
    </div>
  );
}
