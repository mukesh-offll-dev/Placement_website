import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ExternalLink, Loader2, Mail, Phone, Send, X } from 'lucide-react';
import { addTimelineNote, getApplicationById } from '../../services/api/adminService';
import { toastError, toastSuccess } from '../../utils/toast';
import { RESULT_DOT, RESULT_LABEL, STATUS_BADGE, STATUS_LABEL, roundProgress } from './pipeline';

const TIMELINE_DOT = {
  DONE: 'bg-emerald-500',
  UPCOMING: 'bg-blue-600',
  PENDING: 'bg-amber-400',
  FAILED: 'bg-rose-500',
  SKIPPED: 'bg-gray-300',
};

function sortTimeline(timeline) {
  return [...(Array.isArray(timeline) ? timeline : [])].sort((a, b) =>
    (a.displayOrder ?? 1e9) - (b.displayOrder ?? 1e9) || String(a.stageDate || '').localeCompare(String(b.stageDate || '')));
}

const fmt = (d) => (d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '');

/** Side panel of one applicant: details, round-by-round progress, full history and notes. Moves happen from the table. */
export default function ApplicantDrawer({ applicant, rounds, readOnly, onClose, refreshKey }) {
  const [detail, setDetail] = useState(null);
  const [loading, setLoading] = useState(true);
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const res = await getApplicationById(applicant.applicationId);
      setDetail(res?.data ?? res);
    } catch (err) {
      toastError(err);
    } finally {
      setLoading(false);
    }
  }, [applicant.applicationId]);

  useEffect(() => { load(); }, [load, refreshKey]);

  useEffect(() => {
    const onKey = (e) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const saveNote = async (e) => {
    e.preventDefault();
    if (!note.trim()) return;
    setSaving(true);
    try {
      await addTimelineNote(applicant.applicationId, { note: note.trim() });
      setNote('');
      toastSuccess('Note added to the timeline');
      load();
    } catch (err) {
      toastError(err);
    } finally {
      setSaving(false);
    }
  };

  const progress = roundProgress(applicant, rounds);

  return (
    <div className="fixed inset-0 z-40 flex justify-end" role="dialog" aria-modal="true" aria-label={`Applicant ${applicant.studentName}`}>
      <div className="absolute inset-0 bg-gray-900/30" onClick={onClose} />
      <aside className="relative w-full max-w-md h-full bg-white shadow-2xl flex flex-col">
        <div className="px-5 py-4 border-b border-gray-100 flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h3 className="font-bold text-gray-900 truncate">{applicant.studentName}</h3>
            <p className="text-xs text-gray-500">{applicant.registerNumber} · {applicant.departmentCode || '—'} · {applicant.batch || '—'}</p>
            <span className={`inline-block mt-2 text-[11px] font-semibold px-2 py-0.5 rounded-full border ${STATUS_BADGE[applicant.status]}`}>
              {STATUS_LABEL[applicant.status] || applicant.status}
            </span>
          </div>
          <button type="button" onClick={onClose} className="p-1.5 rounded-lg hover:bg-gray-100" aria-label="Close"><X className="w-4 h-4" /></button>
        </div>

        <div className="flex-1 overflow-y-auto px-5 py-4 space-y-6">
          <section className="grid grid-cols-3 gap-2 text-center">
            <div className="rounded-xl bg-gray-50 py-2"><p className="font-bold text-gray-900">{applicant.cgpa ?? '—'}</p><p className="text-[11px] text-gray-500">CGPA</p></div>
            <div className="rounded-xl bg-gray-50 py-2"><p className="font-bold text-gray-900">{applicant.activeBacklogs ?? 0}</p><p className="text-[11px] text-gray-500">Backlogs</p></div>
            <div className="rounded-xl bg-gray-50 py-2"><p className="font-bold text-gray-900 text-xs pt-1">{applicant.placementStatus || '—'}</p><p className="text-[11px] text-gray-500">Placement</p></div>
          </section>

          <section className="space-y-1.5 text-sm">
            {applicant.email && <p className="flex items-center gap-2 text-gray-700"><Mail className="w-4 h-4 text-gray-400" /><a href={`mailto:${applicant.email}`} className="hover:underline truncate">{applicant.email}</a></p>}
            {applicant.phone && <p className="flex items-center gap-2 text-gray-700"><Phone className="w-4 h-4 text-gray-400" />{applicant.phone}</p>}
            {applicant.studentId && (
              <Link to={`/admin/students/${applicant.studentId}`} className="inline-flex items-center gap-1.5 text-blue-700 font-semibold text-xs hover:underline">
                Full student profile <ExternalLink className="w-3.5 h-3.5" />
              </Link>
            )}
          </section>

          {rounds.length > 0 && (
            <section>
              <h4 className="text-xs font-bold text-gray-500 uppercase tracking-wider mb-2">Round progress</h4>
              <ol className="space-y-2">
                {progress.map(({ round, result, detail: d }) => (
                  <li key={round.id} className="flex items-start gap-3">
                    <span className={`mt-1.5 w-2.5 h-2.5 rounded-full shrink-0 ${result ? RESULT_DOT[result] : 'bg-gray-200'}`} />
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-medium text-gray-800">Round {round.roundNumber}: {round.roundName}
                        {applicant.status === 'INTERVIEW' && applicant.currentRoundId === round.id && (
                          <span className="ml-2 text-[10px] font-bold text-purple-700 bg-purple-50 px-1.5 py-0.5 rounded">CURRENT</span>
                        )}
                      </p>
                      <p className="text-xs text-gray-500">{result ? RESULT_LABEL[result] : 'Not reached'}{d?.decidedAt ? ` · ${fmt(d.decidedAt)}` : ''}{d?.remarks ? ` · ${d.remarks}` : ''}</p>
                    </div>
                  </li>
                ))}
              </ol>
            </section>
          )}

          <section>
            <h4 className="text-xs font-bold text-gray-500 uppercase tracking-wider mb-3">History</h4>
            {loading ? (
              <p className="text-sm text-gray-500 flex items-center gap-2"><Loader2 className="w-4 h-4 animate-spin" /> Loading…</p>
            ) : (
              <ol className="relative border-l border-gray-200 ml-1.5 space-y-4">
                {sortTimeline(detail?.timeline).map((t) => (
                  <li key={t.id} className="pl-4">
                    <span className={`absolute -left-[5px] mt-1.5 w-2.5 h-2.5 rounded-full ${TIMELINE_DOT[t.status] || 'bg-gray-300'}`} />
                    <p className="text-sm font-medium text-gray-800">{t.stageLabel}</p>
                    <p className="text-xs text-gray-500">{fmt(t.stageDate)}{t.status && t.status !== 'DONE' ? ` · ${t.status.toLowerCase()}` : ''}</p>
                    {t.remarks && <p className="text-xs text-gray-600 mt-0.5 bg-gray-50 rounded-lg px-2 py-1">{t.remarks}</p>}
                  </li>
                ))}
              </ol>
            )}
          </section>
        </div>

        {!readOnly && (
          <form onSubmit={saveNote} className="border-t border-gray-100 px-5 py-3 flex gap-2">
            <input value={note} onChange={(e) => setNote(e.target.value)} maxLength={255} placeholder="Add a note to the timeline (the student sees it)"
              aria-label="Timeline note" className="flex-1 border border-gray-200 rounded-xl px-3 py-2 text-sm" />
            <button type="submit" disabled={saving || !note.trim()} aria-label="Add note"
              className="px-3 rounded-xl bg-blue-600 text-white disabled:opacity-50"><Send className="w-4 h-4" /></button>
          </form>
        )}
      </aside>
    </div>
  );
}
