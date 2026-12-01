import { useCallback, useEffect, useMemo, useState } from 'react';
import { Ban, KeyRound, Loader2, Pencil, Plus, Power, RefreshCw, Search, Trash2, UserCog } from 'lucide-react';
import ActionsCell from '../components/students/ActionsCell';
import { Field, FormError, Modal } from '../components/students/Modal';
import { inputClass } from '../components/students/formStyles';
import OneTimePasswordModal from '../components/OneTimePasswordModal';
import EmptyState from '../components/EmptyState';
import { TableSkeleton } from '../components/Skeleton';
import {
  createOfficer,
  deleteOfficer,
  disableOfficer,
  enableOfficer,
  getOfficers,
  resetOfficerPassword,
  updateOfficer,
} from '../services/api/adminService';
import { PASSWORD_HINT, buildOfficerPayload, validateOfficerForm } from '../utils/officerValidation';
import { toastError, toastSuccess } from '../utils/toast';

const GRID = { gridTemplateColumns: '1.6fr 1.8fr 1.2fr 0.8fr 1fr 132px' };
const EMPTY_FORM = { fullName: '', email: '', designation: '', password: '' };

const formatWhen = (value) => {
  if (!value) return 'Never';
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? String(value) : d.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
};

const CONFIRM_COPY = {
  disable: {
    title: 'Deactivate placement officer?',
    body: (o) => `${o.fullName} will be signed out and unable to sign in until you activate the account again. Their jobs and history are kept.`,
    button: 'Deactivate',
    tone: 'bg-gray-700 hover:bg-gray-800',
  },
  enable: {
    title: 'Activate placement officer?',
    body: (o) => `${o.fullName} will be able to sign in again.`,
    button: 'Activate',
    tone: 'bg-green-600 hover:bg-green-700',
  },
  reset: {
    title: 'Reset password?',
    body: (o) => `A new temporary password is generated for ${o.fullName} and shown once. Their current password stops working and they must change it at the next sign-in.`,
    button: 'Reset password',
    tone: 'bg-blue-600 hover:bg-blue-700',
  },
  delete: {
    title: 'Delete placement officer?',
    body: (o) => `${o.fullName} will be removed and can no longer sign in. Jobs and records they created stay in the system, and the deletion is kept in the audit log. Their email address becomes free to use again.`,
    button: 'Delete',
    tone: 'bg-red-600 hover:bg-red-700',
  },
};

/**
 * Admin: placement officer accounts. Create with a chosen or generated password, edit, activate or
 * deactivate, reset the password and delete. A generated password is shown once and never again.
 */
export default function AdminOfficersPage() {
  const [state, setState] = useState({ loaded: false, list: [], error: '' });
  const [tick, setTick] = useState(0);
  const [search, setSearch] = useState('');
  const [modal, setModal] = useState(null); // { officer, form, errors, saving }
  const [confirm, setConfirm] = useState(null); // { kind, officer }
  const [busy, setBusy] = useState(false);
  const [oneTime, setOneTime] = useState(null);

  useEffect(() => {
    let cancelled = false;
    getOfficers()
      .then((list) => { if (!cancelled) setState({ loaded: true, list: Array.isArray(list) ? list : [], error: '' }); })
      .catch((err) => { if (!cancelled) setState({ loaded: true, list: [], error: err.message || 'Could not load placement officers.' }); });
    return () => { cancelled = true; };
  }, [tick]);

  const reload = useCallback(() => setTick((t) => t + 1), []);

  const visible = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return state.list;
    return state.list.filter((o) => `${o.fullName} ${o.email} ${o.designation}`.toLowerCase().includes(q));
  }, [state.list, search]);

  const openForm = (officer = null) =>
    setModal({
      officer,
      form: officer
        ? { fullName: officer.fullName || '', email: officer.email || '', designation: officer.designation || '', password: '' }
        : { ...EMPTY_FORM },
      errors: {},
      saving: false,
    });

  const setField = (field) => (e) =>
    setModal((cur) => ({ ...cur, form: { ...cur.form, [field]: e.target.value }, errors: {} }));

  const save = async (e) => {
    e?.preventDefault();
    if (!modal || modal.saving) return;
    const { officer, form } = modal;
    const errors = validateOfficerForm(officer ? { ...form, password: '' } : form);
    if (Object.keys(errors).length > 0) {
      setModal((cur) => ({ ...cur, errors }));
      return;
    }
    setModal((cur) => ({ ...cur, saving: true, errors: {} }));
    try {
      if (officer) {
        await updateOfficer(officer.id, buildOfficerPayload({ ...form, password: '' }));
        toastSuccess(`${form.fullName.trim()} updated.`);
      } else {
        const result = await createOfficer(buildOfficerPayload(form));
        toastSuccess('Placement officer created.');
        if (result?.temporaryPassword) {
          setOneTime({ password: result.temporaryPassword, account: result.officer, title: 'Placement officer created' });
        }
      }
      setModal(null);
      reload();
    } catch (err) {
      setModal((cur) => ({ ...cur, saving: false, errors: { form: err.message || 'Could not save the placement officer.' } }));
    }
  };

  const runConfirm = async () => {
    if (!confirm || busy) return;
    const { kind, officer } = confirm;
    setBusy(true);
    try {
      if (kind === 'disable') {
        await disableOfficer(officer.id);
        toastSuccess(`${officer.fullName} deactivated.`);
      } else if (kind === 'enable') {
        await enableOfficer(officer.id);
        toastSuccess(`${officer.fullName} activated.`);
      } else if (kind === 'reset') {
        const result = await resetOfficerPassword(officer.id);
        if (result?.temporaryPassword) {
          setOneTime({ password: result.temporaryPassword, account: result.officer || officer, title: 'Password reset' });
        }
        toastSuccess(`Password for ${officer.fullName} reset.`);
      } else if (kind === 'delete') {
        await deleteOfficer(officer.id);
        toastSuccess(`${officer.fullName} deleted.`);
      }
      setConfirm(null);
      reload();
    } catch (err) {
      toastError(err, err.message || 'The action could not be completed.');
    } finally {
      setBusy(false);
    }
  };

  const copy = confirm ? CONFIRM_COPY[confirm.kind] : null;

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-3 mb-6">
        <div>
          <h2 className="text-2xl font-bold text-gray-900 mb-1">Placement Officers</h2>
          <p className="text-gray-500 text-sm max-w-3xl">
            Officers manage students, job drives and applications. Create their sign-in here; they must choose their own password at first sign-in.
          </p>
        </div>
        <div className="flex gap-2 shrink-0">
          <button type="button" onClick={reload} className="flex items-center justify-center gap-1.5 border border-gray-300 bg-white px-3 py-2 rounded-lg text-sm hover:bg-gray-50">
            <RefreshCw className="w-4 h-4" /> Refresh
          </button>
          <button type="button" onClick={() => openForm()} className="flex items-center justify-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm hover:bg-blue-700 font-medium">
            <Plus className="w-4 h-4" /> Add officer
          </button>
        </div>
      </div>

      <div className="relative mb-4 max-w-sm">
        <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
        <input
          type="search"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search name or email"
          aria-label="Search placement officers"
          className="w-full pl-9 pr-3 py-2 border border-gray-300 rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500"
        />
      </div>

      {state.error && <FormError message={state.error} />}

      <div className="bg-white rounded-xl shadow-sm border border-gray-100 overflow-x-auto">
        <div className="min-w-[860px]">
          <div style={GRID} className="grid gap-3 px-4 py-3 bg-gray-50 text-xs font-semibold text-gray-600 border-b border-gray-200">
            <div>Name</div>
            <div>Email</div>
            <div>Designation</div>
            <div>Status</div>
            <div>Last sign-in</div>
            <div className="text-right sticky right-0 bg-gray-50">Actions</div>
          </div>
          {!state.loaded ? (
            <TableSkeleton rows={4} cols={5} className="shadow-none rounded-none" />
          ) : visible.length === 0 ? (
            <div className="p-4">
              <EmptyState
                type={search ? 'search' : 'empty'}
                icon={UserCog}
                title={search ? 'No matching officers' : 'No placement officers yet'}
                description={search ? 'Try a different name or email.' : 'Add an officer to give them a sign-in to the admin portal.'}
                action={search ? undefined : { label: 'Add officer', onClick: () => openForm(), icon: Plus }}
                compact
              />
            </div>
          ) : (
            visible.map((o) => (
              <div key={o.id} style={GRID} className="group grid gap-3 px-4 py-3 border-b border-gray-100 last:border-b-0 items-center text-sm hover:bg-gray-50">
                <div className="min-w-0">
                  <p className="truncate font-medium text-gray-900">{o.fullName}</p>
                  {o.mustChangePassword && <p className="text-[11px] text-amber-700">Has not set own password yet</p>}
                </div>
                <div className="min-w-0 truncate text-gray-700" title={o.email}>{o.email}</div>
                <div className="min-w-0 truncate text-gray-600">{o.designation}</div>
                <div>
                  <span className={`text-[10px] px-2 py-0.5 rounded-full font-semibold ${o.active ? 'bg-green-100 text-green-700' : 'bg-gray-100 text-gray-600'}`}>
                    {o.active ? 'Active' : 'Inactive'}
                  </span>
                </div>
                <div className="text-xs text-gray-500">{formatWhen(o.lastLoginAt)}</div>
                <ActionsCell
                  sticky
                  label={o.fullName}
                  primary={{ label: 'Edit', icon: Pencil, onClick: () => openForm(o) }}
                  items={[
                    o.active
                      ? { key: 'disable', label: 'Deactivate', icon: Ban, tone: 'warn', onClick: () => setConfirm({ kind: 'disable', officer: o }) }
                      : { key: 'enable', label: 'Activate', icon: Power, tone: 'good', onClick: () => setConfirm({ kind: 'enable', officer: o }) },
                    { key: 'reset', label: 'Reset password', icon: KeyRound, onClick: () => setConfirm({ kind: 'reset', officer: o }) },
                    { key: 'delete', label: 'Delete', icon: Trash2, tone: 'danger', separatorBefore: true, onClick: () => setConfirm({ kind: 'delete', officer: o }) },
                  ]}
                />
              </div>
            ))
          )}
        </div>
      </div>

      {modal && (
        <Modal
          title={modal.officer ? 'Edit placement officer' : 'Add placement officer'}
          subtitle={modal.officer ? modal.officer.email : 'Creates a sign-in for the admin portal'}
          onClose={() => !modal.saving && setModal(null)}
          locked={modal.saving}
        >
          <form onSubmit={save} noValidate className="space-y-4">
            {modal.errors.form && <FormError message={modal.errors.form} />}
            <Field label="Full name *" htmlFor="officer-name" error={modal.errors.fullName}>
              <input id="officer-name" value={modal.form.fullName} onChange={setField('fullName')} maxLength={120} autoFocus className={inputClass(modal.errors.fullName)} />
            </Field>
            <Field
              label="Email (sign-in) *"
              htmlFor="officer-email"
              error={modal.errors.email}
              hint={modal.officer ? 'Changing it signs the officer out and notifies both the old and the new address.' : undefined}
            >
              <input id="officer-email" type="email" value={modal.form.email} onChange={setField('email')} maxLength={150} autoComplete="off" className={inputClass(modal.errors.email)} />
            </Field>
            <Field label="Designation" htmlFor="officer-designation" error={modal.errors.designation} hint="Defaults to Placement Officer">
              <input id="officer-designation" value={modal.form.designation} onChange={setField('designation')} maxLength={60} className={inputClass(modal.errors.designation)} />
            </Field>
            {!modal.officer && (
              <Field
                label="Password"
                htmlFor="officer-password"
                error={modal.errors.password}
                hint={`Leave blank to generate a temporary password. Otherwise ${PASSWORD_HINT}. The officer must change it at first sign-in.`}
              >
                <input id="officer-password" type="password" value={modal.form.password} onChange={setField('password')} maxLength={72} autoComplete="new-password" className={inputClass(modal.errors.password)} />
              </Field>
            )}
            <div className="flex justify-end gap-2 pt-1">
              <button type="button" onClick={() => setModal(null)} disabled={modal.saving} className="px-4 py-2 rounded-lg text-sm border border-gray-300 hover:bg-gray-50 disabled:opacity-50">Cancel</button>
              <button type="submit" disabled={modal.saving} className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-60">
                {modal.saving && <Loader2 className="w-4 h-4 animate-spin" />}
                {modal.officer ? 'Save changes' : 'Create officer'}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {confirm && copy && (
        <Modal title={copy.title} onClose={() => !busy && setConfirm(null)} locked={busy}>
          <p className="text-sm text-gray-600 mb-5">{copy.body(confirm.officer)}</p>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setConfirm(null)} disabled={busy} className="px-4 py-2 rounded-lg text-sm border border-gray-300 hover:bg-gray-50 disabled:opacity-50">Cancel</button>
            <button type="button" onClick={runConfirm} disabled={busy} className={`inline-flex items-center gap-1.5 text-white px-4 py-2 rounded-lg text-sm font-medium disabled:opacity-60 ${copy.tone}`}>
              {busy && <Loader2 className="w-4 h-4 animate-spin" />}
              {copy.button}
            </button>
          </div>
        </Modal>
      )}

      <OneTimePasswordModal
        open={Boolean(oneTime)}
        password={oneTime?.password || ''}
        account={oneTime?.account}
        title={oneTime?.title}
        holder="placement officer"
        signInPath="/admin/login"
        onClose={() => setOneTime(null)}
      />
    </main>
  );
}
