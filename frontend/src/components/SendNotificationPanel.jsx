import { useEffect, useState } from 'react';
import { AlertCircle, Loader2, Mail, Send, Users } from 'lucide-react';
import { previewNotification, sendNotification } from '../services/api/adminService';
import { getDepartments } from '../services/api/departmentService';
import { getAllJobs } from '../services/api/jobService';
import { toastError, toastSuccess } from '../utils/toast';

const EMPTY = {
  audience: 'STUDENTS',
  department: '',
  batch: '',
  jobId: '',
  applicationStatus: '',
  registerNumber: '',
  title: '',
  message: '',
  sendEmail: false,
};

const STATUSES = [
  ['', 'All applicants (except withdrawn)'],
  ['APPLIED', 'Applied'],
  ['UNDER_REVIEW', 'Under review'],
  ['SHORTLISTED', 'Shortlisted'],
  ['INTERVIEW', 'Interview'],
  ['SELECTED', 'Selected'],
  ['REJECTED', 'Rejected'],
];

const inputClass = 'mt-1 w-full border border-gray-300 rounded-lg px-3 py-2 text-sm bg-white focus:outline-none focus:ring-2 focus:ring-blue-500 disabled:opacity-60';

/**
 * Write a notification and send it to students (all, or one department and/or batch) or to the
 * applicants of one job drive. It always appears in-app; "Also send by email" emails it too.
 * The recipient count updates as the filters change, and sending asks for confirmation.
 */
export default function SendNotificationPanel() {
  const [form, setForm] = useState(EMPTY);
  const [departments, setDepartments] = useState([]);
  const [jobs, setJobs] = useState([]);
  const [preview, setPreview] = useState({ status: 'idle', count: 0, emailable: 0, names: [], message: '' });
  const [errors, setErrors] = useState({});
  const [sending, setSending] = useState(false);
  const [confirming, setConfirming] = useState(false);

  useEffect(() => {
    getDepartments().then((list) => setDepartments(Array.isArray(list) ? list.filter((d) => d.isActive !== false) : [])).catch(() => {});
    getAllJobs({ admin: true })
      .then((list) => setJobs((list || []).map((j) => ({ id: String(j.id), label: `${j.company?.name || 'Company'} — ${j.jobRole || 'Drive'}` }))
        .sort((a, b) => a.label.localeCompare(b.label))))
      .catch(() => {});
  }, []);

  // Recount whenever the recipients change (debounced; the title and message do not matter here).
  const { audience, department, batch, jobId, applicationStatus } = form;
  const registerNumber = form.registerNumber.trim();
  useEffect(() => {
    if ((audience === 'JOB_APPLICANTS' && !jobId) || (audience === 'STUDENT' && !registerNumber)) {
      setPreview({ status: 'idle', count: 0, emailable: 0, names: [], message: '' });
      return undefined;
    }
    let cancelled = false;
    setPreview((p) => ({ ...p, status: 'loading' }));
    const timer = setTimeout(() => {
      previewNotification({ audience, department, batch, jobId, applicationStatus, registerNumber })
        .then((data) => {
          if (!cancelled) setPreview({ status: 'ready', count: data?.count ?? 0, emailable: data?.emailable ?? 0, names: data?.names ?? [], message: '' });
        })
        .catch((err) => {
          if (!cancelled) setPreview({ status: 'error', count: 0, emailable: 0, names: [], message: err?.message || 'Could not count recipients.' });
        });
    }, 350);
    return () => { cancelled = true; clearTimeout(timer); };
  }, [audience, department, batch, jobId, applicationStatus, registerNumber]);

  const set = (field) => (e) => {
    const value = e.target.type === 'checkbox' ? e.target.checked : e.target.value;
    setForm((f) => ({ ...f, [field]: value }));
    setErrors((prev) => ({ ...prev, [field]: '' }));
    setConfirming(false);
  };

  const validate = () => {
    const found = {};
    if (!form.title.trim()) found.title = 'Enter a title';
    if (!form.message.trim()) found.message = 'Enter a message';
    if (form.audience === 'JOB_APPLICANTS' && !form.jobId) found.jobId = 'Choose a job drive';
    if (form.audience === 'STUDENT' && !form.registerNumber.trim()) found.registerNumber = "Enter the student's register number";
    return found;
  };

  const onSend = async () => {
    const found = validate();
    setErrors(found);
    if (Object.keys(found).length > 0 || sending) return;
    if (!confirming) { setConfirming(true); return; }
    setSending(true);
    try {
      const result = await sendNotification(form);
      toastSuccess(`Sent to ${result?.recipients ?? preview.count} student${(result?.recipients ?? preview.count) === 1 ? '' : 's'}${form.sendEmail ? ' (in-app and email)' : ''}.`);
      setForm((f) => ({ ...f, title: '', message: '', sendEmail: false }));
    } catch (err) {
      toastError(err, err?.message || 'Could not send the notification.');
    } finally {
      setSending(false);
      setConfirming(false);
    }
  };

  const count = preview.count;
  return (
    <div className="grid gap-5 lg:grid-cols-[1fr_300px]">
      <form onSubmit={(e) => { e.preventDefault(); onSend(); }} noValidate className="bg-white p-5 rounded-xl shadow-sm border border-gray-100 space-y-4">
        <fieldset>
          <legend className="text-sm font-semibold text-gray-800 mb-2">Send to</legend>
          <div className="flex flex-wrap gap-2">
            {[['STUDENTS', 'Students'], ['JOB_APPLICANTS', 'Applicants of a job drive'], ['STUDENT', 'One student (register no.)']].map(([value, label]) => (
              <label key={value} className={`cursor-pointer px-3 py-2 rounded-lg border text-sm ${form.audience === value ? 'border-blue-600 bg-blue-50 text-blue-700 font-semibold' : 'border-gray-300 text-gray-700'}`}>
                <input type="radio" name="audience" value={value} checked={form.audience === value} onChange={set('audience')} className="sr-only" />
                {label}
              </label>
            ))}
          </div>
        </fieldset>

        {form.audience === 'STUDENTS' ? (
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-sm font-medium text-gray-700">
              Department
              <select value={form.department} onChange={set('department')} className={inputClass}>
                <option value="">All departments</option>
                {departments.map((d) => <option key={d.id} value={d.code}>{d.code}{d.name ? ` · ${d.name}` : ''}</option>)}
              </select>
            </label>
            <label className="block text-sm font-medium text-gray-700">
              Batch
              <input value={form.batch} onChange={set('batch')} placeholder="All batches (e.g. 2026)" maxLength={20} className={inputClass} />
            </label>
          </div>
        ) : form.audience === 'STUDENT' ? (
          <label className="block text-sm font-medium text-gray-700 sm:max-w-xs">
            Register number
            <input value={form.registerNumber} onChange={set('registerNumber')} maxLength={30} placeholder="e.g. 810422104001"
              autoComplete="off" className={`${inputClass} uppercase`} aria-invalid={Boolean(errors.registerNumber)} />
            {errors.registerNumber && <span className="block text-red-500 text-xs mt-1">{errors.registerNumber}</span>}
          </label>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-sm font-medium text-gray-700">
              Job drive
              <select value={form.jobId} onChange={set('jobId')} className={inputClass} aria-invalid={Boolean(errors.jobId)}>
                <option value="">Choose a job drive</option>
                {jobs.map((j) => <option key={j.id} value={j.id}>{j.label}</option>)}
              </select>
              {errors.jobId && <span className="block text-red-500 text-xs mt-1">{errors.jobId}</span>}
            </label>
            <label className="block text-sm font-medium text-gray-700">
              Application status
              <select value={form.applicationStatus} onChange={set('applicationStatus')} className={inputClass}>
                {STATUSES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </select>
            </label>
          </div>
        )}

        <label className="block text-sm font-medium text-gray-700">
          Title
          <input value={form.title} onChange={set('title')} maxLength={150} placeholder="e.g. Pre-placement talk tomorrow" className={inputClass} aria-invalid={Boolean(errors.title)} />
          {errors.title && <span className="block text-red-500 text-xs mt-1">{errors.title}</span>}
        </label>
        <label className="block text-sm font-medium text-gray-700">
          Message
          <textarea value={form.message} onChange={set('message')} maxLength={2000} rows={6} className={inputClass} aria-invalid={Boolean(errors.message)} />
          <span className="flex justify-between text-xs mt-1">
            <span className="text-red-500">{errors.message}</span>
            <span className="text-gray-400">{form.message.length}/2000</span>
          </span>
        </label>

        <label className="flex items-start gap-2 text-sm text-gray-700">
          <input type="checkbox" checked={form.sendEmail} onChange={set('sendEmail')} className="mt-0.5" />
          <span>
            Also send by email
            <span className="block text-xs text-gray-500">Everyone gets it in-app. Each email counts toward the EmailJS sending limit.</span>
          </span>
        </label>

        {confirming && (
          <p role="alert" className="flex items-start gap-2 text-sm text-amber-800 bg-amber-50 border border-amber-200 rounded-lg px-3 py-2">
            <AlertCircle className="w-4 h-4 mt-0.5 shrink-0" />
            Send to {count} student{count === 1 ? '' : 's'}{form.sendEmail ? `, and email ${preview.emailable}` : ''}? Click Send again to confirm.
          </p>
        )}

        <button type="submit" disabled={sending || preview.status !== 'ready' || count === 0}
          className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-50 disabled:cursor-not-allowed">
          {sending ? <Loader2 className="w-4 h-4 animate-spin" /> : form.sendEmail ? <Mail className="w-4 h-4" /> : <Send className="w-4 h-4" />}
          {confirming ? 'Confirm and send' : `Send${count > 0 ? ` to ${count}` : ''}`}
        </button>
      </form>

      <aside className="bg-white p-5 rounded-xl shadow-sm border border-gray-100 h-fit" aria-live="polite">
        <h3 className="flex items-center gap-2 text-sm font-semibold text-gray-800 mb-3"><Users className="w-4 h-4" /> Recipients</h3>
        {preview.status === 'idle' && (
          <p className="text-sm text-gray-500">
            {form.audience === 'STUDENT' ? 'Enter a register number to see who will receive it.' : 'Choose a job drive to see who will receive it.'}
          </p>
        )}
        {preview.status === 'loading' && <p className="flex items-center gap-2 text-sm text-gray-500"><Loader2 className="w-4 h-4 animate-spin" /> Counting…</p>}
        {preview.status === 'error' && <p role="alert" className="text-sm text-red-700">{preview.message}</p>}
        {preview.status === 'ready' && (
          <>
            <p className="text-3xl font-bold text-gray-900">{count}</p>
            <p className="text-sm text-gray-500 mb-1">student{count === 1 ? '' : 's'}</p>
            <p className="text-xs text-gray-400 mb-3">{preview.emailable} with an email address on file</p>
            {count === 0 ? (
              <p className="text-sm text-gray-500">No students match. Change the filters.</p>
            ) : (
              <ul className="text-sm text-gray-700 space-y-1">
                {preview.names.map((n, i) => <li key={`${i}-${n}`} className="truncate">{n}</li>)}
                {count > preview.names.length && <li className="text-xs text-gray-400">and {count - preview.names.length} more</li>}
              </ul>
            )}
          </>
        )}
      </aside>
    </div>
  );
}
