import { useCallback, useEffect, useMemo, useState } from 'react';
import useLiveRefresh from '../hooks/useLiveRefresh';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowLeft,
  ChevronDown,
  Download,
  Layers,
  Loader2,
  Lock,
  RefreshCw,
  Search,
  Users,
  X,
} from 'lucide-react';
import ActionDialog from '../components/recruitment/ActionDialog';
import ApplicantDrawer from '../components/recruitment/ApplicantDrawer';
import RoundsManager from '../components/recruitment/RoundsManager';
import {
  ACTIONS,
  RESULT_DOT,
  RESULT_LABEL,
  STATUS_BADGE,
  STATUS_LABEL,
  eligibleFor,
  filterApplicants,
  pipelineStages,
  roundProgress,
} from '../components/recruitment/pipeline';
import { exportJobApplicants, getJobPipeline } from '../services/api/recruitmentService';
import { downloadBlob } from '../utils/download';
import { toastError, toastSuccess } from '../utils/toast';

const TABS = [
  { value: 'candidates', label: 'Candidates', icon: Users },
  { value: 'rounds', label: 'Rounds', icon: Layers },
];

const BULK_ORDER = ['SHORTLIST', 'MOVE_TO_ROUND', 'CLEAR_ROUND', 'SELECT', 'REJECT', 'REVIEW', 'MARK_ABSENT', 'REOPEN'];
const PRIMARY = new Set(['SHORTLIST', 'MOVE_TO_ROUND', 'CLEAR_ROUND', 'SELECT', 'REJECT']);

const fmt = (d) => (d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' }) : '—');

export default function AdminRecruitmentJob() {
  const { jobId } = useParams();
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = searchParams.get('tab') === 'rounds' ? 'rounds' : 'candidates';
  const selectTab = (value) => setSearchParams(value === 'candidates' ? {} : { tab: value }, { replace: true });

  const [pipeline, setPipeline] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [stage, setStage] = useState('all');
  const [search, setSearch] = useState('');
  const [department, setDepartment] = useState('');
  const [batch, setBatch] = useState('');
  const [selected, setSelected] = useState(() => new Set());
  const [dialog, setDialog] = useState(null); // { action, applicants, roundId }
  const [drawer, setDrawer] = useState(null); // applicationId
  const [drawerKey, setDrawerKey] = useState(0);
  const [moreOpen, setMoreOpen] = useState(false);

  const load = useCallback(async ({ quiet = false } = {}) => {
    if (!quiet) {
      setLoading(true);
      setError(null);
    }
    try {
      setPipeline(await getJobPipeline(jobId));
    } catch (err) {
      if (!quiet) setError(err?.message || 'Could not load this job');
    } finally {
      if (!quiet) setLoading(false);
    }
  }, [jobId]);
  useLiveRefresh(['applications', 'jobs'], () => load({ quiet: true }));

  useEffect(() => { load(); }, [load]);

  const applicants = useMemo(() => pipeline?.applicants || [], [pipeline]);
  const rounds = useMemo(() => pipeline?.rounds || [], [pipeline]);
  const readOnly = Boolean(pipeline?.readOnly);
  const stages = useMemo(() => pipelineStages(applicants, rounds), [applicants, rounds]);
  const visible = useMemo(() => filterApplicants(applicants, { stage, search, department, batch }, rounds),
    [applicants, stage, search, department, batch, rounds]);
  const departments = useMemo(() => [...new Set(applicants.map((a) => a.departmentCode).filter(Boolean))].sort(), [applicants]);
  const batches = useMemo(() => [...new Set(applicants.map((a) => a.batch).filter(Boolean))].sort().reverse(), [applicants]);
  const chosen = useMemo(() => applicants.filter((a) => selected.has(a.applicationId)), [applicants, selected]);
  const drawerApplicant = applicants.find((a) => a.applicationId === drawer);

  const allVisibleSelected = visible.length > 0 && visible.every((a) => selected.has(a.applicationId));
  const toggleAll = () => setSelected((prev) => {
    const next = new Set(prev);
    if (allVisibleSelected) visible.forEach((a) => next.delete(a.applicationId));
    else visible.forEach((a) => next.add(a.applicationId));
    return next;
  });
  const toggle = (id) => setSelected((prev) => {
    const next = new Set(prev);
    if (next.has(id)) next.delete(id); else next.add(id);
    return next;
  });

  const openAction = (action, list) => {
    setMoreOpen(false);
    const roundId = stage.startsWith('round:') && stage !== 'round:none' ? Number(stage.slice(6)) : undefined;
    // "Move to round" from a round's view defaults to the next round.
    const nextRound = roundId ? rounds.find((r) => r.roundNumber === (rounds.find((x) => x.id === roundId)?.roundNumber || 0) + 1) : null;
    setDialog({ action, applicants: list, roundId: action === 'MOVE_TO_ROUND' ? (nextRound?.id || rounds[0]?.id) : undefined });
  };

  const afterAction = (result) => {
    if (result?.updated?.length) {
      toastSuccess(`${result.updated.length} updated${result.notified ? ` · ${result.notified} notified` : ''}`);
    }
    setSelected(new Set());
    setDrawerKey((k) => k + 1);
    load();
  };

  const exportCsv = async () => {
    try {
      const blob = await exportJobApplicants(jobId);
      downloadBlob(blob, `job_${jobId}_applicants_${new Date().toISOString().slice(0, 10)}.csv`);
    } catch (err) {
      toastError(err);
    }
  };

  if (loading && !pipeline) {
    return <main className="flex-1 flex items-center justify-center py-24 text-gray-500"><Loader2 className="w-6 h-6 animate-spin mr-2" /> Loading…</main>;
  }
  if (error && !pipeline) {
    return (
      <main className="flex-1 px-4 md:px-8 py-6">
        <Link to="/admin/applications" className="inline-flex items-center gap-1.5 text-sm text-gray-600 hover:text-gray-900 mb-4"><ArrowLeft className="w-4 h-4" /> Applications</Link>
        <div className="bg-rose-50 border border-rose-200 text-rose-700 rounded-xl p-4 text-sm">{error}</div>
      </main>
    );
  }

  const job = pipeline.job;

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <Link to={job.deleted || job.archived ? '/admin/applications?tab=archived' : '/admin/applications'}
        className="inline-flex items-center gap-1.5 text-sm text-gray-600 hover:text-gray-900 mb-3">
        <ArrowLeft className="w-4 h-4" /> All jobs
      </Link>

      <div className="flex flex-col md:flex-row md:items-start md:justify-between gap-4 mb-4">
        <div className="min-w-0">
          <h2 className="text-xl md:text-2xl font-bold tracking-tight text-gray-900">{job.jobRole}</h2>
          <p className="text-sm text-gray-500 mt-0.5">
            {job.companyName}{job.ctcText ? ` · ${job.ctcText}` : ''} · {job.academicYear}
            {job.applicationDeadline && ` · deadline ${new Date(job.applicationDeadline).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}${job.deadlinePassed ? ' (passed)' : ''}`}
          </p>
        </div>
        <div className="flex items-center gap-2 shrink-0">
          <button type="button" onClick={exportCsv}
            className="inline-flex items-center gap-2 bg-white hover:bg-gray-50 text-gray-700 text-sm font-semibold px-3.5 py-2 rounded-xl border border-gray-200">
            <Download className="w-4 h-4 text-blue-600" /> Export
          </button>
          <button type="button" onClick={load} disabled={loading} aria-label="Refresh"
            className="inline-flex items-center gap-2 bg-white hover:bg-gray-50 text-gray-700 text-sm font-semibold px-3 py-2 rounded-xl border border-gray-200 disabled:opacity-60">
            <RefreshCw className={`w-4 h-4 text-blue-600 ${loading ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {readOnly && (
        <div className="flex items-center gap-2 bg-slate-50 border border-slate-200 text-slate-700 rounded-xl px-4 py-3 text-sm mb-4">
          <Lock className="w-4 h-4 shrink-0" /> This job was deleted. Its applicants and history are kept read-only; placements made from it stay in Placement Records.
        </div>
      )}

      <div role="tablist" aria-label="Job recruitment" className="flex gap-1 border-b border-gray-200 mb-5">
        {TABS.map(({ value, label, icon: Icon }) => (
          <button key={value} type="button" role="tab" id={`tab-${value}`} aria-selected={tab === value} aria-controls={`panel-${value}`}
            onClick={() => selectTab(value)}
            className={`inline-flex items-center gap-2 px-4 py-2.5 text-sm font-semibold border-b-2 -mb-px transition-colors ${
              tab === value ? 'border-blue-600 text-blue-700' : 'border-transparent text-gray-500 hover:text-gray-800'}`}>
            <Icon className="w-4 h-4" /> {label}
            <span className="text-xs font-bold text-gray-400">{value === 'candidates' ? applicants.length : rounds.length}</span>
          </button>
        ))}
      </div>

      {tab === 'rounds' ? (
        <section id="panel-rounds" role="tabpanel" aria-labelledby="tab-rounds">
          <RoundsManager jobId={jobId} rounds={rounds} readOnly={readOnly} onChanged={(p) => p && setPipeline(p)} />
        </section>
      ) : (
        <section id="panel-candidates" role="tabpanel" aria-labelledby="tab-candidates" className="space-y-4">
          {/* Pipeline strip: each chip filters the table */}
          <div className="flex gap-2 overflow-x-auto pb-1" aria-label="Pipeline stages">
            {stages.filter((s) => s.key === 'all' || s.count > 0 || s.key.startsWith('round:')).map((s) => {
              const active = stage === s.key;
              return (
                <button key={s.key} type="button" onClick={() => { setStage(s.key); setSelected(new Set()); }} aria-pressed={active}
                  className={`shrink-0 inline-flex items-center gap-2 px-3 py-2 rounded-xl border text-sm font-medium transition-colors ${
                    active ? 'bg-gray-900 border-gray-900 text-white' : 'bg-white border-gray-200 text-gray-700 hover:border-gray-300'}`}>
                  {s.label}
                  <span className={`text-xs font-bold tabular-nums px-1.5 rounded-md ${active ? 'bg-white/20' : 'bg-gray-100 text-gray-600'}`}>{s.count}</span>
                </button>
              );
            })}
          </div>

          <div className="flex flex-col sm:flex-row gap-3">
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search name, register no. or email" aria-label="Search applicants"
                className="w-full pl-9 pr-3 py-2.5 text-sm bg-white border border-gray-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/30" />
            </div>
            {departments.length > 1 && (
              <select value={department} onChange={(e) => setDepartment(e.target.value)} aria-label="Department"
                className="py-2.5 px-3 text-sm bg-white border border-gray-200 rounded-xl">
                <option value="">All departments</option>
                {departments.map((d) => <option key={d} value={d}>{d}</option>)}
              </select>
            )}
            {batches.length > 1 && (
              <select value={batch} onChange={(e) => setBatch(e.target.value)} aria-label="Batch"
                className="py-2.5 px-3 text-sm bg-white border border-gray-200 rounded-xl">
                <option value="">All batches</option>
                {batches.map((b) => <option key={b} value={b}>{b}</option>)}
              </select>
            )}
          </div>

          {!readOnly && chosen.length === 0 && visible.length > 0 && (
            <p className="text-xs text-gray-500">
              Tick one or more students, then choose what happens next: shortlist, move to a round, cleared round, select or reject.
              Click a row to see that student’s history.
            </p>
          )}

          {/* Bulk action bar */}
          {!readOnly && chosen.length > 0 && (
            <div className="sticky top-2 z-20 bg-gray-900 text-white rounded-2xl px-4 py-3 flex flex-wrap items-center gap-2 shadow-lg">
              <span className="text-sm font-semibold mr-2">{chosen.length} selected</span>
              {BULK_ORDER.filter((a) => PRIMARY.has(a)).map((a) => {
                const n = eligibleFor(a, chosen).length;
                return (
                  <button key={a} type="button" disabled={n === 0 || (a === 'MOVE_TO_ROUND' && !rounds.length)} onClick={() => openAction(a, chosen)}
                    className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-sm font-medium disabled:opacity-35">
                    {ACTIONS[a].short}
                  </button>
                );
              })}
              <div className="relative">
                <button type="button" onClick={() => setMoreOpen((o) => !o)} aria-expanded={moreOpen}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/20 text-sm font-medium">
                  More <ChevronDown className="w-3.5 h-3.5" />
                </button>
                {moreOpen && (
                  <div className="absolute left-0 top-full mt-1 bg-white text-gray-800 rounded-xl shadow-xl border border-gray-100 py-1 min-w-48 z-30">
                    {BULK_ORDER.filter((a) => !PRIMARY.has(a)).map((a) => (
                      <button key={a} type="button" disabled={eligibleFor(a, chosen).length === 0} onClick={() => openAction(a, chosen)}
                        className="block w-full text-left px-3 py-2 text-sm hover:bg-gray-50 disabled:opacity-40">{ACTIONS[a].label}</button>
                    ))}
                  </div>
                )}
              </div>
              <button type="button" onClick={() => setSelected(new Set())} className="ml-auto p-1.5 rounded-lg hover:bg-white/10" aria-label="Clear selection">
                <X className="w-4 h-4" />
              </button>
            </div>
          )}

          {visible.length === 0 ? (
            <div className="text-center py-14 bg-white border border-dashed border-gray-200 rounded-2xl text-sm text-gray-500">
              {applicants.length ? 'No applicants match these filters.' : 'No one has applied to this job yet.'}
            </div>
          ) : (
            <div className="bg-white border border-gray-200 rounded-2xl overflow-hidden">
              <div className="overflow-x-auto">
                <table className="w-full text-sm">
                  <thead className="bg-gray-50 text-xs text-gray-500 uppercase tracking-wider">
                    <tr>
                      {!readOnly && (
                        <th className="pl-4 py-3 w-8">
                          <input type="checkbox" checked={allVisibleSelected} onChange={toggleAll} aria-label="Select all shown" className="rounded border-gray-300" />
                        </th>
                      )}
                      <th className="px-4 py-3 text-left font-semibold">Student</th>
                      <th className="px-4 py-3 text-left font-semibold hidden md:table-cell">Dept · Batch</th>
                      <th className="px-4 py-3 text-right font-semibold hidden sm:table-cell">CGPA</th>
                      <th className="px-4 py-3 text-left font-semibold">Status</th>
                      {rounds.length > 0 && <th className="px-4 py-3 text-left font-semibold hidden lg:table-cell">Rounds</th>}
                      <th className="px-4 py-3 text-left font-semibold hidden md:table-cell">Applied</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {visible.map((a) => (
                      <tr key={a.applicationId} className={`hover:bg-blue-50/40 cursor-pointer ${selected.has(a.applicationId) ? 'bg-blue-50/60' : ''}`}
                        onClick={() => setDrawer(a.applicationId)}>
                        {!readOnly && (
                          <td className="pl-4 py-3" onClick={(e) => e.stopPropagation()}>
                            <input type="checkbox" checked={selected.has(a.applicationId)} onChange={() => toggle(a.applicationId)}
                              aria-label={`Select ${a.studentName}`} className="rounded border-gray-300" />
                          </td>
                        )}
                        <td className="px-4 py-3">
                          <p className="font-semibold text-gray-900">{a.studentName}</p>
                          <p className="text-xs text-gray-500">{a.registerNumber}{a.placementStatus === 'PLACED' && a.status !== 'SELECTED' ? ' · already placed' : ''}</p>
                        </td>
                        <td className="px-4 py-3 text-gray-600 hidden md:table-cell">{a.departmentCode || '—'} · {a.batch || '—'}</td>
                        <td className="px-4 py-3 text-right tabular-nums text-gray-700 hidden sm:table-cell">{a.cgpa ?? '—'}</td>
                        <td className="px-4 py-3">
                          <span className={`inline-block text-[11px] font-semibold px-2 py-0.5 rounded-full border ${STATUS_BADGE[a.status]}`}>{STATUS_LABEL[a.status]}</span>
                          <p className="text-xs text-gray-500 mt-1 max-w-56 truncate" title={a.currentStage}>{a.currentStage}</p>
                        </td>
                        {rounds.length > 0 && (
                          <td className="px-4 py-3 hidden lg:table-cell">
                            <div className="flex items-center gap-1">
                              {roundProgress(a, rounds).map(({ round, result }) => (
                                <span key={round.id} title={`R${round.roundNumber} ${round.roundName}: ${result ? RESULT_LABEL[result] : 'not reached'}`}
                                  className={`w-2.5 h-2.5 rounded-full ${result ? RESULT_DOT[result] : 'bg-gray-200'}`} />
                              ))}
                            </div>
                          </td>
                        )}
                        <td className="px-4 py-3 text-gray-500 hidden md:table-cell">{fmt(a.appliedOn)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {rounds.length > 0 && (
            <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-gray-500">
              {Object.entries(RESULT_LABEL).map(([k, label]) => (
                <span key={k} className="inline-flex items-center gap-1.5"><span className={`w-2.5 h-2.5 rounded-full ${RESULT_DOT[k]}`} />{label}</span>
              ))}
              <span className="inline-flex items-center gap-1.5"><span className="w-2.5 h-2.5 rounded-full bg-gray-200" />Not reached</span>
            </p>
          )}
          {!readOnly && rounds.length === 0 && applicants.length > 0 && (
            <p className="flex items-center gap-2 text-xs text-amber-700"><AlertTriangle className="w-4 h-4" />
              This job has no selection rounds. <button type="button" className="underline font-semibold" onClick={() => selectTab('rounds')}>Add rounds</button> to track candidates round by round.
            </p>
          )}
        </section>
      )}

      {drawerApplicant && (
        <ApplicantDrawer applicant={drawerApplicant} rounds={rounds} readOnly={readOnly} refreshKey={drawerKey}
          onClose={() => setDrawer(null)} />
      )}
      {dialog && (
        <ActionDialog jobId={jobId} action={dialog.action} applicants={dialog.applicants} rounds={rounds}
          initialRoundId={dialog.roundId} onClose={() => setDialog(null)} onDone={afterAction} />
      )}
    </main>
  );
}
