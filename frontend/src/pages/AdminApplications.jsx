import { useCallback, useEffect, useMemo, useState } from 'react';
import useLiveRefresh from '../hooks/useLiveRefresh';
import { Link, useSearchParams } from 'react-router-dom';
import {
  Archive,
  ArchiveRestore,
  Briefcase,
  CalendarClock,
  ChevronRight,
  Pencil,
  Layers,
  Loader2,
  RefreshCw,
  Search,
  Trash2,
  Users,
} from 'lucide-react';
import ConfirmDialog from '../components/ConfirmDialog';
import { deleteJob } from '../services/api/jobService';
import {
  archiveJob,
  getRecruitmentBoard,
  getRecruitmentYears,
  unarchiveJob,
} from '../services/api/recruitmentService';
import { toastError, toastSuccess } from '../utils/toast';

// One feature per tab; the active tab is kept in ?tab= so refresh and links keep it.
const TABS = [
  { value: 'current', label: 'Current jobs', icon: Briefcase },
  { value: 'archived', label: 'Archived', icon: Archive },
];

// Pipeline segments of the progress bar. Full class names so Tailwind keeps them.
const SEGMENTS = [
  { key: 'APPLIED', label: 'Applied', bar: 'bg-gray-300' },
  { key: 'UNDER_REVIEW', label: 'Under review', bar: 'bg-amber-400' },
  { key: 'SHORTLISTED', label: 'Shortlisted', bar: 'bg-blue-500' },
  { key: 'INTERVIEW', label: 'In rounds', bar: 'bg-purple-500' },
  { key: 'SELECTED', label: 'Selected', bar: 'bg-emerald-500' },
  { key: 'REJECTED', label: 'Rejected', bar: 'bg-rose-400' },
  { key: 'WITHDRAWN', label: 'Withdrawn', bar: 'bg-slate-300' },
];

const STATUS_CHIP = {
  ACTIVE: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  CLOSING_SOON: 'bg-amber-50 text-amber-700 border-amber-200',
  CLOSED: 'bg-gray-100 text-gray-600 border-gray-200',
  DRAFT: 'bg-slate-50 text-slate-600 border-slate-200',
};

function formatDate(value) {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
}

function deadlineText(job) {
  if (!job.applicationDeadline) return 'No deadline';
  const date = formatDate(job.applicationDeadline);
  if (job.deadlinePassed) return `Closed ${date}`;
  const days = Math.ceil((new Date(job.applicationDeadline) - new Date(new Date().toDateString())) / 86400000);
  if (days <= 0) return 'Closes today';
  return days <= 7 ? `${days} day${days === 1 ? '' : 's'} left` : `Until ${date}`;
}

function PipelineBar({ counts, total }) {
  if (!total) {
    return <div className="h-2 rounded-full bg-gray-100" aria-label="No applicants yet" />;
  }
  return (
    <div className="flex h-2 rounded-full overflow-hidden bg-gray-100 gap-px" role="img"
      aria-label={SEGMENTS.filter((s) => counts?.[s.key]).map((s) => `${s.label} ${counts[s.key]}`).join(', ')}>
      {SEGMENTS.map((s) => {
        const n = counts?.[s.key] || 0;
        return n ? <div key={s.key} className={s.bar} style={{ width: `${(n / total) * 100}%` }} title={`${s.label}: ${n}`} /> : null;
      })}
    </div>
  );
}

function JobCard({ job, onArchive, onDelete, busy }) {
  const logo = job.companyName?.trim()?.[0]?.toUpperCase() || '?';
  return (
    <div className="group bg-white border border-gray-200 rounded-2xl p-4 md:p-5 shadow-xs hover:shadow-md hover:border-blue-200 transition-all flex flex-col gap-4">
      <div className="flex items-start gap-3">
        {job.companyLogoUrl ? (
          <img src={job.companyLogoUrl} alt="" className="w-11 h-11 rounded-xl object-contain border border-gray-100 bg-white shrink-0" />
        ) : (
          <div className="w-11 h-11 rounded-xl flex items-center justify-center text-white font-bold shrink-0"
            style={{ background: job.companyLogoColor || '#2563eb' }}>{logo}</div>
        )}
        <div className="min-w-0 flex-1">
          <Link to={`/admin/applications/jobs/${job.jobId}`} className="font-semibold text-gray-900 hover:text-blue-700 line-clamp-1">
            {job.jobRole}
          </Link>
          <p className="text-sm text-gray-500 truncate">{job.companyName || 'Company'}{job.ctcText ? ` · ${job.ctcText}` : ''}</p>
        </div>
        <div className="flex flex-col items-end gap-1 shrink-0">
          {job.deleted ? (
            <span className="inline-flex items-center gap-1 text-[11px] font-semibold px-2 py-0.5 rounded-full border bg-rose-50 text-rose-700 border-rose-200">
              <Trash2 className="w-3 h-3" /> Deleted
            </span>
          ) : (
            <span className={`text-[11px] font-semibold px-2 py-0.5 rounded-full border ${STATUS_CHIP[job.status] || STATUS_CHIP.CLOSED}`}>
              {job.archived ? 'Archived' : String(job.status || '').replace('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase())}
            </span>
          )}
          <span className="text-[11px] text-gray-400">{job.academicYear}</span>
        </div>
      </div>

      <div className="grid grid-cols-3 gap-2 text-center">
        <div className="rounded-xl bg-gray-50 py-2">
          <p className="text-lg font-bold text-gray-900 tabular-nums">{job.totalApplicants}</p>
          <p className="text-[11px] text-gray-500">Applicants</p>
        </div>
        <div className="rounded-xl bg-purple-50/60 py-2">
          <p className="text-lg font-bold text-purple-700 tabular-nums">{job.inProgress}</p>
          <p className="text-[11px] text-gray-500">In progress</p>
        </div>
        <div className="rounded-xl bg-emerald-50/70 py-2">
          <p className="text-lg font-bold text-emerald-700 tabular-nums">{job.selected}</p>
          <p className="text-[11px] text-gray-500">Selected</p>
        </div>
      </div>

      <PipelineBar counts={job.statusCounts} total={job.totalApplicants} />

      <div className="flex items-center justify-between gap-2 text-xs text-gray-500">
        <span className="inline-flex items-center gap-1.5"><CalendarClock className="w-3.5 h-3.5" />{deadlineText(job)}</span>
        <span className="inline-flex items-center gap-1.5"><Layers className="w-3.5 h-3.5" />{job.roundCount} round{job.roundCount === 1 ? '' : 's'}</span>
      </div>

      <div className="flex items-center gap-2 pt-1 border-t border-gray-100">
        <Link to={`/admin/applications/jobs/${job.jobId}`}
          className="flex-1 inline-flex items-center justify-center gap-1.5 text-sm font-semibold text-blue-700 hover:bg-blue-50 rounded-xl py-2 transition-colors">
          {job.deleted ? 'View history' : 'Manage applicants'} <ChevronRight className="w-4 h-4" />
        </Link>
        {!job.deleted && !job.archived && (
          <Link to={`/admin/jobs/${job.jobId}/edit`} title="Edit the job post"
            className="p-2 rounded-xl text-gray-500 hover:bg-gray-100" aria-label={`Edit ${job.jobRole}`}>
            <Pencil className="w-4 h-4" />
          </Link>
        )}
        {!job.deleted && (
          <button type="button" disabled={busy} onClick={() => onDelete(job)} title="Delete the job post"
            className="p-2 rounded-xl text-rose-600 hover:bg-rose-50 disabled:opacity-50" aria-label={`Delete ${job.jobRole}`}>
            <Trash2 className="w-4 h-4" />
          </button>
        )}
        {!job.deleted && (job.archived || job.status === 'CLOSED' || job.status === 'DRAFT') && (
          <button type="button" disabled={busy} onClick={() => onArchive(job)}
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-gray-600 hover:bg-gray-100 rounded-xl px-3 py-2 disabled:opacity-50"
            title={job.archived ? 'Move back to current jobs' : 'Move to archived jobs'}>
            {job.archived ? <ArchiveRestore className="w-4 h-4" /> : <Archive className="w-4 h-4" />}
            {job.archived ? 'Restore' : 'Archive'}
          </button>
        )}
      </div>
    </div>
  );
}

function JobBoard({ view }) {
  const [jobs, setJobs] = useState([]);
  const [years, setYears] = useState([]);
  const [search, setSearch] = useState('');
  const [year, setYear] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [busyId, setBusyId] = useState(null);
  const [deleting, setDeleting] = useState(null);

  const load = useCallback(async ({ quiet = false } = {}) => {
    if (!quiet) {
      setLoading(true);
      setError(null);
    }
    try {
      const list = await getRecruitmentBoard({ view: view === 'archived' ? 'ARCHIVED' : 'CURRENT', academicYear: year });
      setJobs(Array.isArray(list) ? list : []);
    } catch (err) {
      if (!quiet) setError(err?.message || 'Could not load jobs');
    } finally {
      if (!quiet) setLoading(false);
    }
  }, [view, year]);
  useLiveRefresh(['applications', 'jobs'], () => load({ quiet: true }));

  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    getRecruitmentYears().then((y) => setYears(Array.isArray(y) ? y : [])).catch(() => {});
  }, []);

  const visible = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return jobs;
    return jobs.filter((j) => `${j.jobRole} ${j.companyName}`.toLowerCase().includes(q));
  }, [jobs, search]);

  const totals = useMemo(() => visible.reduce((acc, j) => ({
    applicants: acc.applicants + j.totalApplicants,
    inProgress: acc.inProgress + j.inProgress,
    selected: acc.selected + j.selected,
  }), { applicants: 0, inProgress: 0, selected: 0 }), [visible]);

  const toggleArchive = async (job) => {
    setBusyId(job.jobId);
    try {
      if (job.archived) {
        await unarchiveJob(job.jobId);
        toastSuccess(`${job.jobRole} moved back to current jobs`);
      } else {
        await archiveJob(job.jobId);
        toastSuccess(`${job.jobRole} archived`);
      }
      await load();
    } catch (err) {
      toastError(err);
    } finally {
      setBusyId(null);
    }
  };

  const confirmDelete = async () => {
    const job = deleting;
    setBusyId(job.jobId);
    try {
      await deleteJob(job.jobId);
      toastSuccess(`${job.jobRole} deleted. Its applicants and placements are kept under Archived.`);
      setDeleting(null);
      await load();
    } catch (err) {
      toastError(err);
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-4">
      {view === 'archived' && (
        <p className="text-xs text-gray-600 bg-gray-50 border border-gray-200 rounded-xl px-3 py-2">
          Archived jobs are finished drives you moved out of the current list (use Restore to bring one back).
          Deleted jobs also appear here, read-only, so their applicants and placement records are never lost.
        </p>
      )}
      <div className="flex flex-col md:flex-row md:items-center gap-3">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search role or company"
            aria-label="Search jobs"
            className="w-full pl-9 pr-3 py-2.5 text-sm bg-white border border-gray-200 rounded-xl focus:outline-none focus:ring-2 focus:ring-blue-500/30 focus:border-blue-400" />
        </div>
        <select value={year} onChange={(e) => setYear(e.target.value)} aria-label="Academic year"
          className="py-2.5 px-3 text-sm bg-white border border-gray-200 rounded-xl">
          <option value="">All academic years</option>
          {years.map((y) => <option key={y} value={y}>{y}</option>)}
        </select>
        <button type="button" onClick={load} disabled={loading}
          className="inline-flex items-center justify-center gap-2 bg-white hover:bg-gray-50 text-gray-700 text-sm font-semibold px-3.5 py-2.5 rounded-xl border border-gray-200 disabled:opacity-60">
          <RefreshCw className={`w-4 h-4 text-blue-600 ${loading ? 'animate-spin' : ''}`} /> Refresh
        </button>
      </div>

      {!loading && !error && visible.length > 0 && (
        <p className="text-xs text-gray-500">
          {visible.length} job{visible.length === 1 ? '' : 's'} · {totals.applicants} applicants · {totals.inProgress} in progress · {totals.selected} selected
        </p>
      )}

      {loading ? (
        <div className="flex items-center justify-center py-20 text-gray-500"><Loader2 className="w-6 h-6 animate-spin mr-2" /> Loading jobs…</div>
      ) : error ? (
        <div className="bg-rose-50 border border-rose-200 text-rose-700 rounded-xl p-4 text-sm">{error}</div>
      ) : visible.length === 0 ? (
        <div className="text-center py-16 bg-white border border-dashed border-gray-200 rounded-2xl">
          <Briefcase className="w-8 h-8 text-gray-300 mx-auto mb-2" />
          <p className="font-semibold text-gray-700">{view === 'archived' ? 'No archived jobs' : 'No current jobs'}</p>
          <p className="text-sm text-gray-500 mt-1">
            {view === 'archived' ? 'Closed jobs you archive, and deleted jobs, are kept here.' : 'Post a job drive to start receiving applications.'}
          </p>
        </div>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {visible.map((job) => (
            <JobCard key={job.jobId} job={job} onArchive={toggleArchive} onDelete={setDeleting} busy={busyId === job.jobId} />
          ))}
        </div>
      )}

      <ConfirmDialog
        open={Boolean(deleting)}
        title={`Delete ${deleting?.jobRole || 'job'}${deleting?.companyName ? ` (${deleting.companyName})` : ''}?`}
        message={deleting ? (
          <>
            Students will no longer see this job or be able to apply.
            {deleting.totalApplicants > 0 && ` Its ${deleting.totalApplicants} applicant${deleting.totalApplicants === 1 ? '' : 's'} and their history stay viewable (read-only) under Archived.`}
            {' '}Placement records made from it are kept. To just tidy up a finished drive, use Archive instead.
          </>
        ) : null}
        confirmLabel="Delete job"
        busy={busyId === deleting?.jobId}
        onCancel={() => setDeleting(null)}
        onConfirm={confirmDelete}
      />
    </div>
  );
}

export default function AdminApplications() {
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = TABS.some((t) => t.value === searchParams.get('tab')) ? searchParams.get('tab') : 'current';
  const selectTab = (value) => setSearchParams(value === 'current' ? {} : { tab: value }, { replace: true });

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <div className="mb-5">
        <h2 className="text-xl md:text-2xl font-bold tracking-tight text-gray-900 flex items-center gap-2.5">
          <Users className="w-6 h-6 text-blue-600" /> Applications
        </h2>
        <p className="text-gray-500 text-xs md:text-sm mt-0.5">
          Open a job to set its rounds and move applicants through them. Deadlines only stop students; you can keep managing after them.
        </p>
      </div>

      <div role="tablist" aria-label="Applications" className="flex gap-1 border-b border-gray-200 mb-5 overflow-x-auto overflow-y-hidden">
        {TABS.map(({ value, label, icon: Icon }) => {
          const active = tab === value;
          return (
            <button key={value} type="button" role="tab" id={`tab-${value}`} aria-selected={active} aria-controls={`panel-${value}`}
              onClick={() => selectTab(value)}
              className={`inline-flex items-center gap-2 px-4 py-2.5 text-sm font-semibold border-b-2 -mb-px whitespace-nowrap transition-colors ${
                active ? 'border-blue-600 text-blue-700' : 'border-transparent text-gray-500 hover:text-gray-800'}`}>
              <Icon className="w-4 h-4" /> {label}
            </button>
          );
        })}
      </div>

      <section id={`panel-${tab}`} role="tabpanel" aria-labelledby={`tab-${tab}`}>
        <JobBoard key={tab} view={tab} />
      </section>
    </main>
  );
}
