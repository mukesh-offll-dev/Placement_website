import { useCallback, useEffect, useMemo, useState } from 'react';
import useLiveRefresh from '../hooks/useLiveRefresh';
import { useSearchParams } from 'react-router-dom';
import {
  Award,
  BarChart3,
  Building2,
  Download,
  GraduationCap,
  IndianRupee,
  Loader2,
  Pencil,
  Percent,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldOff,
  Table2,
  Trophy,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { ChartCard, Columns, DataTable, Empty, HBars, StatTile } from '../components/placements/Charts';
import { Field, FormError, Modal } from '../components/students/Modal';
import {
  academicYearOf,
  createPlacementRecord,
  exportPlacementRecords,
  formatLpa,
  getPlacementAnalytics,
  getPlacementRecordFilters,
  getPlacementRecords,
  restorePlacementRecord,
  revokePlacementRecord,
  updatePlacementRecord,
} from '../services/api/recruitmentService';
import { downloadBlob } from '../utils/download';
import { toastError, toastSuccess } from '../utils/toast';

// One section per tab, kept in ?tab= (overview is the default).
const TABS = [
  { value: 'overview', label: 'Overview', icon: BarChart3 },
  { value: 'departments', label: 'Departments', icon: GraduationCap },
  { value: 'companies', label: 'Companies', icon: Building2 },
  { value: 'salary', label: 'Salary', icon: IndianRupee },
  { value: 'recruitment', label: 'Recruitment', icon: Award },
  { value: 'records', label: 'Records', icon: Table2 },
];

const lpa = (v) => (v === null || v === undefined ? '—' : `${v} LPA`);
const pct = (v) => (v === null || v === undefined ? '—' : `${v}%`);
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const monthLabel = (ym) => {
  const [y, m] = ym.split('-');
  return `${MONTHS[Number(m) - 1]} ${y.slice(2)}`;
};

function Filters({ filters, value, onChange, withSearch, withStatus, children }) {
  const set = (key) => (e) => onChange({ ...value, [key]: e.target.value });
  const select = 'py-2.5 px-3 text-sm bg-white border border-gray-200 rounded-xl';
  return (
    <div className="flex flex-col lg:flex-row lg:items-center gap-3">
      {withSearch && (
        <div className="relative flex-1 min-w-48">
          <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input value={value.search || ''} onChange={set('search')} placeholder="Search student, register no., company or role"
            aria-label="Search records" className="w-full pl-9 pr-3 py-2.5 text-sm bg-white border border-gray-200 rounded-xl" />
        </div>
      )}
      <div className="flex flex-wrap gap-2">
        <select value={value.academicYear || ''} onChange={set('academicYear')} aria-label="Academic year" className={select}>
          <option value="">All academic years</option>
          {(filters.academicYears || []).map((y) => <option key={y} value={y}>{y}</option>)}
        </select>
        <select value={value.department || ''} onChange={set('department')} aria-label="Department" className={select}>
          <option value="">All departments</option>
          {(filters.departments || []).map((d) => <option key={d} value={d}>{d}</option>)}
        </select>
        {withStatus && (
          <select value={value.status || ''} onChange={set('status')} aria-label="Record status" className={select}>
            <option value="">Confirmed and revoked</option>
            <option value="CONFIRMED">Confirmed</option>
            <option value="REVOKED">Revoked</option>
          </select>
        )}
      </div>
      {children}
    </div>
  );
}

// ── Analytics ───────────────────────────────────────────────────────────────────

const DEPT_TABLE = (rows) => ({
  columns: [{ key: 'department', label: 'Department' }, { key: 'students', label: 'Students', numeric: true },
    { key: 'placed', label: 'Placed', numeric: true }, { key: 'rate', label: 'Placement %', numeric: true },
    { key: 'offers', label: 'Offers', numeric: true }, { key: 'avg', label: 'Avg CTC', numeric: true }, { key: 'max', label: 'Highest CTC', numeric: true }],
  rows: rows.map((d) => ({ department: d.department, students: d.students, placed: d.placed, rate: pct(d.placementRate),
    offers: d.offers, avg: lpa(d.averageCtcLpa), max: lpa(d.highestCtcLpa) })),
});

const COMPANY_TABLE = (rows) => ({
  columns: [{ key: 'company', label: 'Company' }, { key: 'offers', label: 'Offers', numeric: true }, { key: 'students', label: 'Students', numeric: true },
    { key: 'departments', label: 'Departments', numeric: true }, { key: 'avg', label: 'Avg CTC', numeric: true }, { key: 'max', label: 'Highest CTC', numeric: true }],
  rows: rows.map((c) => ({ company: c.company, offers: c.offers, students: c.students, departments: c.departments, avg: lpa(c.averageCtcLpa), max: lpa(c.highestCtcLpa) })),
});

const YEAR_TABLE = (rows) => ({
  columns: [{ key: 'year', label: 'Academic year' }, { key: 'students', label: 'Students', numeric: true }, { key: 'placed', label: 'Placed', numeric: true },
    { key: 'rate', label: 'Placement %', numeric: true }, { key: 'offers', label: 'Offers', numeric: true }, { key: 'companies', label: 'Companies', numeric: true },
    { key: 'avg', label: 'Avg CTC', numeric: true }, { key: 'max', label: 'Highest CTC', numeric: true }],
  rows: rows.map((y) => ({ year: y.academicYear, students: y.students, placed: y.placed, rate: pct(y.placementRate),
    offers: y.offers, companies: y.companies, avg: lpa(y.averageCtcLpa), max: lpa(y.highestCtcLpa) })),
});

/**
 * One analytics section per tab (overview, departments, companies, salary, recruitment). The filters
 * and the loaded figures are shared, so switching tabs keeps them.
 */
function Analytics({ filters, section }) {
  const [query, setQuery] = useState({ academicYear: '', department: '' });
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const load = useCallback(async ({ quiet = false } = {}) => {
    if (!quiet) {
      setLoading(true);
      setError(null);
    }
    try {
      setData(await getPlacementAnalytics(query));
    } catch (err) {
      if (!quiet) setError(err?.message || 'Could not load analytics');
    } finally {
      if (!quiet) setLoading(false);
    }
  }, [query]);
  useLiveRefresh(['placements', 'applications'], () => load({ quiet: true }));
  useEffect(() => { load(); }, [load]);

  const s = data?.summary;
  const funnelTop = data?.funnel?.[0]?.count || 0;

  return (
    <div className="space-y-5">
      <Filters filters={filters} value={query} onChange={setQuery}>
        <button type="button" onClick={load} disabled={loading}
          className="inline-flex items-center justify-center gap-2 bg-white hover:bg-gray-50 text-gray-700 text-sm font-semibold px-3.5 py-2.5 rounded-xl border border-gray-200 disabled:opacity-60 lg:ml-auto">
          <RefreshCw className={`w-4 h-4 text-blue-600 ${loading ? 'animate-spin' : ''}`} /> Refresh
        </button>
      </Filters>

      {error && <div className="bg-rose-50 border border-rose-200 text-rose-700 rounded-xl p-4 text-sm">{error}</div>}
      {loading && !data ? (
        <div className="flex items-center justify-center py-20 text-gray-500"><Loader2 className="w-6 h-6 animate-spin mr-2" /> Loading analytics…</div>
      ) : data && (
        <>
          {section === 'overview' && (
            <>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
                <StatTile icon={Percent} label="Placement rate" value={pct(s.placementRate)} sub={`${s.placedStudents} of ${s.studentsInScope} students`} />
                <StatTile icon={Award} label="Offers" value={s.offers} sub={s.multiOfferStudents ? `${s.multiOfferStudents} with more than one` : 'one per student'} />
                <StatTile icon={Building2} label="Recruiting companies" value={s.companies} />
                <StatTile icon={IndianRupee} label="Highest CTC" value={lpa(s.highestCtcLpa)} sub={s.averageCtcLpa ? `avg ${s.averageCtcLpa} LPA` : 'no CTC recorded'} />
              </div>
              <p className="text-xs text-gray-500">
                {query.academicYear
                  ? `Placement % is measured against the batch graduating in ${query.academicYear}.`
                  : 'Placement % is measured against every student in the selected department.'}
                {' '}Revoked records are not counted.
              </p>
              <ChartCard title="Academic year comparison" note="Placement % of each graduating batch" table={YEAR_TABLE(data.years)}>
                <Columns format={(v) => `${v}%`} emptyText="No placements recorded yet."
                  rows={data.years.map((y) => ({
                    label: y.academicYear, value: y.placementRate ?? 0,
                    tooltip: `${y.academicYear}\n${pct(y.placementRate)} placed (${y.placed}/${y.students})\n${y.offers} offers · ${y.companies} companies${y.averageCtcLpa ? `\navg ${y.averageCtcLpa} LPA` : ''}`,
                  }))} />
              </ChartCard>
            </>
          )}

          {section === 'departments' && (
            <>
              <ChartCard title="Placement % by department" note="Students placed out of each department's students">
                <HBars max={100} format={(v) => `${v}%`} emptyText="No students for these filters."
                  rows={[...data.departments].sort((a, b) => (b.placementRate ?? -1) - (a.placementRate ?? -1)).map((d) => ({
                    label: d.department, value: d.placementRate ?? 0, sub: `${d.placed}/${d.students}`,
                  }))} />
              </ChartCard>
              <ChartCard title="Department details"><DataTable {...DEPT_TABLE(data.departments)} /></ChartCard>
            </>
          )}

          {section === 'companies' && (
            <>
              <ChartCard title="Offers by company" note="Recruiters ranked by offers made">
                <HBars emptyText="No placements recorded yet."
                  rows={data.companies.map((c) => ({ label: c.company, value: c.offers, sub: c.averageCtcLpa ? `avg ${c.averageCtcLpa} LPA` : '' }))} />
              </ChartCard>
              {data.companies.length > 0 && <ChartCard title="Company details"><DataTable {...COMPANY_TABLE(data.companies)} /></ChartCard>}
            </>
          )}

          {section === 'salary' && (
            <>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <StatTile icon={IndianRupee} label="Highest CTC" value={lpa(s.highestCtcLpa)} />
                <StatTile icon={IndianRupee} label="Average CTC" value={lpa(s.averageCtcLpa)} />
                <StatTile icon={IndianRupee} label="Median CTC" value={lpa(s.medianCtcLpa)} />
              </div>
              <ChartCard title="Salary distribution" note="Offers by CTC band (LPA)"
                table={{ columns: [{ key: 'label', label: 'CTC band' }, { key: 'count', label: 'Offers', numeric: true }], rows: data.ctcBands }}>
                <Columns emptyText="No offers recorded yet."
                  rows={data.ctcBands.map((b) => ({ label: b.label === 'Not disclosed' ? 'N/A' : b.label, value: b.count, tooltip: `${b.label}${b.label === 'Not disclosed' ? '' : ' LPA'}: ${b.count} offer${b.count === 1 ? '' : 's'}` }))} />
              </ChartCard>
            </>
          )}

          {section === 'recruitment' && (
            <>
              <div className="grid gap-4 lg:grid-cols-2">
                <ChartCard title="Recruitment funnel" note="Applications to jobs posted in the selected year">
                  {funnelTop ? (
                    <HBars max={funnelTop}
                      rows={data.funnel.map((f) => ({ label: f.label, value: f.count, sub: `${Math.round((f.count / funnelTop) * 100)}%` }))} />
                  ) : <Empty>No applications for these filters.</Empty>}
                </ChartCard>
                <ChartCard title="Offers by month"
                  table={{ columns: [{ key: 'label', label: 'Month' }, { key: 'count', label: 'Offers', numeric: true }], rows: data.monthly.map((m) => ({ label: monthLabel(m.label), count: m.count })) }}>
                  <Columns emptyText="No offers recorded yet." labelEvery={data.monthly.length > 14 ? 3 : 1}
                    rows={data.monthly.map((m) => ({ label: monthLabel(m.label), value: m.count, tooltip: `${monthLabel(m.label)}: ${m.count} offer${m.count === 1 ? '' : 's'}` }))} />
                </ChartCard>
              </div>
              <ChartCard title="Performance by job" note="Jobs with the most selections">
                {data.topJobs.length ? (
                  <DataTable
                    columns={[{ key: 'jobRole', label: 'Job' }, { key: 'company', label: 'Company' }, { key: 'applicants', label: 'Applicants', numeric: true },
                      { key: 'selected', label: 'Selected', numeric: true }, { key: 'conversion', label: 'Conversion', numeric: true }]}
                    rows={data.topJobs.map((j) => ({ ...j, conversion: pct(j.conversionRate) }))} />
                ) : <Empty>No applications for these filters.</Empty>}
              </ChartCard>
            </>
          )}
        </>
      )}
    </div>
  );
}

// ── Records ─────────────────────────────────────────────────────────────────────

const EMPTY_FORM = { registerNumber: '', companyName: '', jobRole: '', employmentType: 'FULL_TIME', ctcLpa: '', ctcText: '', placementDate: '', academicYear: '', recruitmentOutcome: '', remarks: '' };

function RecordForm({ record, onClose, onSaved }) {
  const [form, setForm] = useState(() => record ? {
    ...EMPTY_FORM,
    companyName: record.companyName || '', jobRole: record.jobRole || '', employmentType: record.employmentType || '',
    ctcLpa: record.ctcValue ? String(Number(record.ctcValue) / 100000) : '', ctcText: record.ctcText || '',
    placementDate: record.placementDate || '', academicYear: record.academicYear || '',
    recruitmentOutcome: record.recruitmentOutcome || '', remarks: record.remarks || '',
  } : { ...EMPTY_FORM, placementDate: new Date().toISOString().slice(0, 10) });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));
  const input = 'w-full border border-gray-200 rounded-xl px-3 py-2 text-sm';

  const submit = async (e) => {
    e.preventDefault();
    if (!record && !form.registerNumber.trim()) return setError('Enter the student’s register number');
    if (!form.companyName.trim() || !form.jobRole.trim()) return setError('Company and role are required');
    setBusy(true);
    setError(null);
    try {
      const payload = { ...form };
      if (record) delete payload.registerNumber;
      const saved = record ? await updatePlacementRecord(record.id, payload) : await createPlacementRecord(payload);
      toastSuccess(record ? 'Record updated' : 'Placement recorded');
      onSaved(saved);
    } catch (err) {
      setError(err?.message || 'Could not save the record');
    } finally {
      setBusy(false);
    }
    return undefined;
  };

  return (
    <Modal title={record ? `Edit record · ${record.studentName}` : 'Add placement record'} wide locked={busy} onClose={onClose}
      subtitle={record ? record.registerNumber : 'For off-campus offers or placements made outside the portal. Campus selections are recorded automatically.'}>
      <form onSubmit={submit} className="grid sm:grid-cols-2 gap-4">
        {!record && (
          <Field label="Student register number" htmlFor="rec-reg">
            <input id="rec-reg" value={form.registerNumber} onChange={set('registerNumber')} className={`${input} uppercase`} autoFocus />
          </Field>
        )}
        <Field label="Company" htmlFor="rec-company"><input id="rec-company" value={form.companyName} onChange={set('companyName')} maxLength={150} className={input} /></Field>
        <Field label="Role" htmlFor="rec-role"><input id="rec-role" value={form.jobRole} onChange={set('jobRole')} maxLength={150} className={input} /></Field>
        <Field label="Employment type" htmlFor="rec-type">
          <select id="rec-type" value={form.employmentType} onChange={set('employmentType')} className={input}>
            <option value="">Not set</option><option value="FULL_TIME">Full time</option><option value="INTERNSHIP">Internship</option>
            <option value="PART_TIME">Part time</option><option value="CONTRACT">Contract</option>
          </select>
        </Field>
        <Field label="CTC (LPA)" htmlFor="rec-ctc" hint="e.g. 6.5 for ₹6,50,000 a year">
          <input id="rec-ctc" type="number" min="0" step="0.01" value={form.ctcLpa} onChange={set('ctcLpa')} className={input} />
        </Field>
        <Field label="Placement date" htmlFor="rec-date" hint={form.placementDate ? `Academic year ${academicYearOf(new Date(form.placementDate))}` : ''}>
          <input id="rec-date" type="date" value={form.placementDate} onChange={set('placementDate')} className={input} />
        </Field>
        <Field label="Outcome (optional)" htmlFor="rec-outcome">
          <input id="rec-outcome" value={form.recruitmentOutcome} onChange={set('recruitmentOutcome')} maxLength={500} className={input} placeholder="e.g. Cleared 3 rounds, offer letter received" />
        </Field>
        <Field label="Remarks (optional)" htmlFor="rec-remarks">
          <input id="rec-remarks" value={form.remarks} onChange={set('remarks')} maxLength={500} className={input} />
        </Field>
        <div className="sm:col-span-2 space-y-3">
          <FormError message={error} />
          <div className="flex justify-end gap-2">
            <button type="button" onClick={onClose} className="px-4 py-2 rounded-xl border border-gray-200 text-sm font-semibold text-gray-700">Cancel</button>
            <button type="submit" disabled={busy} className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-blue-600 text-white text-sm font-semibold disabled:opacity-50">
              {busy && <Loader2 className="w-4 h-4 animate-spin" />} {record ? 'Save changes' : 'Add record'}
            </button>
          </div>
        </div>
      </form>
    </Modal>
  );
}

function RevokeDialog({ record, onClose, onDone }) {
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const submit = async (e) => {
    e.preventDefault();
    if (!reason.trim()) return setError('Give a reason; it is kept with the record');
    setBusy(true);
    try {
      await revokePlacementRecord(record.id, reason);
      toastSuccess('Record revoked');
      onDone();
    } catch (err) {
      setError(err?.message || 'Could not revoke');
    } finally {
      setBusy(false);
    }
    return undefined;
  };
  return (
    <Modal title={`Revoke placement · ${record.studentName}`} subtitle={`${record.companyName} · ${record.jobRole}`} locked={busy} onClose={onClose}>
      <form onSubmit={submit} className="space-y-4">
        <p className="text-sm text-gray-600">The record is kept (marked revoked) and can be restored. It stops counting in statistics, and the student is no longer shown as placed unless they have another confirmed record.</p>
        <Field label="Reason" htmlFor="revoke-reason">
          <input id="revoke-reason" value={reason} onChange={(e) => setReason(e.target.value)} maxLength={255} autoFocus
            className="w-full border border-gray-200 rounded-xl px-3 py-2 text-sm" placeholder="e.g. Offer declined by student" />
        </Field>
        <FormError message={error} />
        <div className="flex justify-end gap-2">
          <button type="button" onClick={onClose} className="px-4 py-2 rounded-xl border border-gray-200 text-sm font-semibold text-gray-700">Cancel</button>
          <button type="submit" disabled={busy} className="inline-flex items-center gap-2 px-4 py-2 rounded-xl bg-rose-600 text-white text-sm font-semibold disabled:opacity-50">
            {busy && <Loader2 className="w-4 h-4 animate-spin" />} Revoke
          </button>
        </div>
      </form>
    </Modal>
  );
}

const SOURCE_LABEL = { CAMPUS: 'Campus', MANUAL: 'Manual', LEGACY: 'Imported' };

function Records({ filters, isAdmin, onChanged }) {
  const [query, setQuery] = useState({ search: '', academicYear: '', department: '', status: '' });
  const [page, setPage] = useState(0);
  const [result, setResult] = useState(null);
  const [loading, setLoading] = useState(true);
  const [editing, setEditing] = useState(null); // 'new' | record
  const [revoking, setRevoking] = useState(null);

  const load = useCallback(async ({ quiet = false } = {}) => {
    if (!quiet) setLoading(true);
    try {
      setResult(await getPlacementRecords({ ...query, page, size: 25 }));
    } catch (err) {
      if (!quiet) toastError(err);
    } finally {
      if (!quiet) setLoading(false);
    }
  }, [query, page]);
  useLiveRefresh('placements', () => load({ quiet: true }));

  useEffect(() => {
    const t = setTimeout(load, query.search ? 300 : 0);
    return () => clearTimeout(t);
  }, [load, query.search]);

  const changeQuery = (q) => { setQuery(q); setPage(0); };
  const refresh = () => { load(); onChanged(); };

  const restore = async (record) => {
    try {
      await restorePlacementRecord(record.id);
      toastSuccess('Record restored');
      refresh();
    } catch (err) {
      toastError(err);
    }
  };

  const exportCsv = async () => {
    try {
      const blob = await exportPlacementRecords(query);
      downloadBlob(blob, `placement_records_${new Date().toISOString().slice(0, 10)}.csv`);
    } catch (err) {
      toastError(err);
    }
  };

  const rows = result?.content || [];
  const totalPages = result?.totalPages || 0;

  return (
    <div className="space-y-4">
      <Filters filters={filters} value={query} onChange={changeQuery} withSearch withStatus>
        <div className="flex gap-2 lg:ml-auto">
          <button type="button" onClick={exportCsv}
            className="inline-flex items-center gap-2 bg-white hover:bg-gray-50 text-gray-700 text-sm font-semibold px-3.5 py-2.5 rounded-xl border border-gray-200">
            <Download className="w-4 h-4 text-blue-600" /> Export
          </button>
          <button type="button" onClick={() => setEditing('new')}
            className="inline-flex items-center gap-2 bg-blue-600 hover:bg-blue-700 text-white text-sm font-semibold px-3.5 py-2.5 rounded-xl">
            <Plus className="w-4 h-4" /> Add record
          </button>
        </div>
      </Filters>

      <div className="bg-white border border-gray-200 rounded-2xl overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="bg-gray-50 text-xs text-gray-500 uppercase tracking-wider">
              <tr>
                <th className="px-4 py-3 text-left font-semibold">Student</th>
                <th className="px-4 py-3 text-left font-semibold">Company · Role</th>
                <th className="px-4 py-3 text-right font-semibold">CTC</th>
                <th className="px-4 py-3 text-left font-semibold hidden md:table-cell">Date · Year</th>
                <th className="px-4 py-3 text-left font-semibold">Status</th>
                <th className="px-4 py-3 text-right font-semibold"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {loading && !rows.length ? (
                <tr><td colSpan={6} className="py-12 text-center text-gray-500"><Loader2 className="w-5 h-5 animate-spin inline mr-2" />Loading…</td></tr>
              ) : rows.length === 0 ? (
                <tr><td colSpan={6} className="py-12 text-center text-gray-500">No placement records match these filters.</td></tr>
              ) : rows.map((r) => (
                <tr key={r.id} className={r.status === 'REVOKED' ? 'bg-gray-50/60 text-gray-400' : ''}>
                  <td className="px-4 py-3">
                    <p className={`font-semibold ${r.status === 'REVOKED' ? 'text-gray-500 line-through' : 'text-gray-900'}`}>{r.studentName}</p>
                    <p className="text-xs text-gray-500">{r.registerNumber} · {r.departmentCode || '—'} · {r.batch || '—'}</p>
                  </td>
                  <td className="px-4 py-3">
                    <p className="text-gray-800">{r.companyName}</p>
                    <p className="text-xs text-gray-500">{r.jobRole}</p>
                  </td>
                  <td className="px-4 py-3 text-right tabular-nums text-gray-800">{formatLpa(r.ctcValue) || r.ctcText || '—'}</td>
                  <td className="px-4 py-3 text-gray-600 hidden md:table-cell">
                    {r.placementDate}<p className="text-xs text-gray-400">{r.academicYear} · {SOURCE_LABEL[r.source] || r.source}</p>
                  </td>
                  <td className="px-4 py-3">
                    {r.status === 'REVOKED' ? (
                      <span className="inline-flex items-center gap-1 text-[11px] font-semibold px-2 py-0.5 rounded-full border bg-rose-50 text-rose-700 border-rose-200" title={r.revokeReason || ''}>
                        <ShieldOff className="w-3 h-3" /> Revoked
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-[11px] font-semibold px-2 py-0.5 rounded-full border bg-emerald-50 text-emerald-700 border-emerald-200">
                        <Trophy className="w-3 h-3" /> Confirmed
                      </span>
                    )}
                    {r.status === 'REVOKED' && r.revokeReason && <p className="text-xs text-gray-400 mt-1 max-w-48 truncate" title={r.revokeReason}>{r.revokeReason}</p>}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex justify-end gap-1">
                      <button type="button" onClick={() => setEditing(r)} className="p-1.5 rounded-lg hover:bg-gray-100 text-gray-600" aria-label={`Edit record of ${r.studentName}`}><Pencil className="w-4 h-4" /></button>
                      {isAdmin && (r.status === 'REVOKED' ? (
                        <button type="button" onClick={() => restore(r)} className="p-1.5 rounded-lg hover:bg-emerald-50 text-emerald-700" aria-label={`Restore record of ${r.studentName}`} title="Restore"><RotateCcw className="w-4 h-4" /></button>
                      ) : (
                        <button type="button" onClick={() => setRevoking(r)} className="p-1.5 rounded-lg hover:bg-rose-50 text-rose-600" aria-label={`Revoke record of ${r.studentName}`} title="Revoke"><ShieldOff className="w-4 h-4" /></button>
                      ))}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {totalPages > 1 && (
          <div className="flex items-center justify-between px-4 py-3 border-t border-gray-100 text-sm">
            <span className="text-gray-500">{result.totalElements} records</span>
            <div className="flex gap-2">
              <button type="button" disabled={page === 0} onClick={() => setPage((p) => p - 1)} className="px-3 py-1.5 rounded-lg border border-gray-200 disabled:opacity-40">Previous</button>
              <span className="px-2 py-1.5 text-gray-500">{page + 1} / {totalPages}</span>
              <button type="button" disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)} className="px-3 py-1.5 rounded-lg border border-gray-200 disabled:opacity-40">Next</button>
            </div>
          </div>
        )}
      </div>
      {!isAdmin && <p className="text-xs text-gray-500">Only an admin can revoke or restore a record. Records are never deleted.</p>}

      {editing && <RecordForm record={editing === 'new' ? null : editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); refresh(); }} />}
      {revoking && <RevokeDialog record={revoking} onClose={() => setRevoking(null)} onDone={() => { setRevoking(null); refresh(); }} />}
    </div>
  );
}

export default function AdminPlacements() {
  const { role } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = TABS.some((t) => t.value === searchParams.get('tab')) ? searchParams.get('tab') : 'overview';
  const selectTab = (value) => setSearchParams(value === 'overview' ? {} : { tab: value }, { replace: true });
  const [filters, setFilters] = useState({});

  const loadFilters = useCallback(() => {
    getPlacementRecordFilters().then((f) => setFilters(f || {})).catch(() => {});
  }, []);
  useEffect(() => { loadFilters(); }, [loadFilters]);

  const tabs = useMemo(() => TABS, []);

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <div className="mb-5">
        <h2 className="text-xl md:text-2xl font-bold tracking-tight text-gray-900 flex items-center gap-2.5">
          <GraduationCap className="w-6 h-6 text-blue-600" /> Placement Records &amp; Analytics
        </h2>
        <p className="text-gray-500 text-xs md:text-sm mt-0.5">
          The permanent placement history. Records stay even when the job drive is deleted.
        </p>
      </div>

      <div role="tablist" aria-label="Placements" className="flex gap-1 border-b border-gray-200 mb-5 overflow-x-auto overflow-y-hidden">
        {tabs.map(({ value, label, icon: Icon }) => (
          <button key={value} type="button" role="tab" id={`tab-${value}`} aria-selected={tab === value} aria-controls={`panel-${value}`}
            onClick={() => selectTab(value)}
            className={`inline-flex items-center gap-2 px-4 py-2.5 text-sm font-semibold border-b-2 -mb-px whitespace-nowrap transition-colors ${
              tab === value ? 'border-blue-600 text-blue-700' : 'border-transparent text-gray-500 hover:text-gray-800'}`}>
            <Icon className="w-4 h-4" /> {label}
          </button>
        ))}
      </div>

      <section id={`panel-${tab}`} role="tabpanel" aria-labelledby={`tab-${tab}`}>
        {tab === 'records'
          ? <Records filters={filters} isAdmin={role === 'ADMIN'} onChanged={loadFilters} />
          : <Analytics filters={filters} section={tab} />}
      </section>
    </main>
  );
}
