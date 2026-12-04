import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { AlertCircle, CheckCircle2, Circle, Eye, EyeOff, KeyRound, LifeBuoy, Loader2, Mail, UserRound } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { changeAdminEmail, changeStaffPassword, getToken, storeAuth } from '../services/authService.js';
import { getAdminAccount, setAdminDisplayName, setAdminRecoveryEmail } from '../services/api/adminService';
import { passwordChecks, validateChangePasswordForm } from '../utils/studentValidation';
import { validateEmailChange } from '../utils/officerValidation';
import { toastError, toastSuccess } from '../utils/toast';

const inputClass = (hasError) =>
  `w-full px-3 py-2.5 border rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 disabled:opacity-60 ${
    hasError ? 'border-red-400' : 'border-gray-300'
  }`;

function FieldError({ message }) {
  return message ? <p className="text-red-500 text-xs mt-1">{message}</p> : null;
}

function ErrorBanner({ message }) {
  if (!message) return null;
  return (
    <div className="flex items-start gap-2 bg-red-50 border border-red-200 text-red-700 text-sm px-3 py-2.5 rounded-lg" role="alert">
      <AlertCircle className="w-4 h-4 mt-0.5 shrink-0" />
      <span>{message}</span>
    </div>
  );
}

/** The name shown beside the avatar and in greetings. */
function NameTab({ user, applyAuthData }) {
  const [name, setName] = useState(user?.fullName || '');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    if (saving) return;
    const next = name.trim().replace(/\s+/g, ' ');
    if (next.length < 2) { setError('Enter at least 2 characters'); return; }
    setSaving(true);
    try {
      const account = await setAdminDisplayName(next);
      // Keep the open session; only the displayed name changes. Store it too, so a reload keeps it.
      const authData = {
        token: getToken(), userId: user?.id ?? user?.userId, email: user?.email, role: user?.role,
        fullName: account?.name || next, setupRequired: user?.setupRequired, passwordChangeRequired: false,
      };
      storeAuth(authData);
      applyAuthData(authData);
      setName(account?.name || next);
      toastSuccess('Name updated.');
    } catch (err) {
      const message = err?.message || 'Could not update your name.';
      setError(message);
      toastError(err, message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="bg-white p-6 rounded-xl shadow-sm border border-gray-100 space-y-4 max-w-lg" aria-labelledby="tab-name">
      <p className="text-sm text-gray-500">This is the name shown beside your avatar and in greetings.</p>
      <ErrorBanner message={error} />
      <div>
        <label htmlFor="display-name" className="block text-sm font-medium text-gray-700 mb-1">Display name</label>
        <input id="display-name" type="text" value={name} onChange={(e) => { setName(e.target.value); setError(''); }} autoComplete="name" maxLength={100} className={inputClass(error)} />
      </div>
      <button type="submit" disabled={saving} className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-60">
        {saving && <Loader2 className="w-4 h-4 animate-spin" />} Save name
      </button>
    </form>
  );
}

/** Change the sign-in email. The current password is required and the session carries on with a fresh token. */
function EmailTab({ currentEmail, applyAuthData }) {
  const [form, setForm] = useState({ newEmail: '', currentPassword: '' });
  const [errors, setErrors] = useState({});
  const [apiError, setApiError] = useState('');
  const [saving, setSaving] = useState(false);

  const onChange = (field) => (e) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    setErrors((prev) => ({ ...prev, [field]: '' }));
    setApiError('');
  };

  const submit = async (e) => {
    e.preventDefault();
    if (saving) return;
    const found = validateEmailChange(form, currentEmail);
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setSaving(true);
    try {
      const authData = await changeAdminEmail({ currentPassword: form.currentPassword, newEmail: form.newEmail.trim() });
      applyAuthData(authData);
      toastSuccess('Email updated. Use the new address the next time you sign in.');
      setForm({ newEmail: '', currentPassword: '' });
    } catch (err) {
      const message = err?.message || 'Could not update your email.';
      setApiError(message);
      toastError(err, message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="bg-white p-6 rounded-xl shadow-sm border border-gray-100 space-y-4 max-w-lg" aria-labelledby="tab-email">
      <p className="text-sm text-gray-500">
        Your sign-in email is <strong className="text-gray-800">{currentEmail}</strong>. Password reset links are sent to this address.
      </p>
      <ErrorBanner message={apiError} />
      <div>
        <label htmlFor="new-email" className="block text-sm font-medium text-gray-700 mb-1">New email</label>
        <input id="new-email" type="email" value={form.newEmail} onChange={onChange('newEmail')} autoComplete="email" maxLength={150} className={inputClass(errors.newEmail)} />
        <FieldError message={errors.newEmail} />
      </div>
      <div>
        <label htmlFor="email-current-password" className="block text-sm font-medium text-gray-700 mb-1">Current password</label>
        <input id="email-current-password" type="password" value={form.currentPassword} onChange={onChange('currentPassword')} autoComplete="current-password" className={inputClass(errors.currentPassword)} />
        <FieldError message={errors.currentPassword} />
      </div>
      <button type="submit" disabled={saving} className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-60">
        {saving && <Loader2 className="w-4 h-4 animate-spin" />} Update email
      </button>
    </form>
  );
}

/**
 * The recovery email: if the sign-in email is forgotten or its mailbox is lost, "Forgot password" on the
 * admin sign-in page accepts this address instead, and the link goes only there. Needs the current password.
 */
function RecoveryTab({ signInEmail }) {
  const [saved, setSaved] = useState({ loaded: false, recoveryEmail: '' });
  const [form, setForm] = useState({ recoveryEmail: '', currentPassword: '' });
  const [errors, setErrors] = useState({});
  const [apiError, setApiError] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getAdminAccount()
      .then((account) => {
        if (cancelled) return;
        const value = account?.recoveryEmail || '';
        setSaved({ loaded: true, recoveryEmail: value });
        setForm((f) => ({ ...f, recoveryEmail: value }));
      })
      .catch((err) => { if (!cancelled) { setSaved({ loaded: true, recoveryEmail: '' }); setApiError(err?.message || 'Could not load your account.'); } });
    return () => { cancelled = true; };
  }, []);

  const onChange = (field) => (e) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    setErrors((prev) => ({ ...prev, [field]: '' }));
    setApiError('');
  };

  const save = async (remove = false) => {
    if (saving) return;
    const next = remove ? '' : form.recoveryEmail.trim();
    const found = {};
    if (!remove && !next) found.recoveryEmail = 'Enter a recovery email, or use Remove';
    else if (next && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(next)) found.recoveryEmail = 'Enter a valid email address';
    else if (next && next.toLowerCase() === String(signInEmail).toLowerCase()) found.recoveryEmail = 'Use a different address from your sign-in email';
    if (!form.currentPassword) found.currentPassword = 'Enter your current password to confirm';
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setSaving(true);
    try {
      const account = await setAdminRecoveryEmail({ currentPassword: form.currentPassword, recoveryEmail: next });
      const value = account?.recoveryEmail || '';
      setSaved({ loaded: true, recoveryEmail: value });
      setForm({ recoveryEmail: value, currentPassword: '' });
      toastSuccess(value ? 'Recovery email saved.' : 'Recovery email removed.');
    } catch (err) {
      const message = err?.message || 'Could not save the recovery email.';
      setApiError(message);
      toastError(err, message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={(e) => { e.preventDefault(); save(false); }} noValidate className="bg-white p-6 rounded-xl shadow-sm border border-gray-100 space-y-4 max-w-lg" aria-labelledby="tab-recovery">
      <p className="text-sm text-gray-500">
        If you forget your sign-in email or lose access to its mailbox, choose <strong>Forgot password</strong> on the admin sign-in page and enter
        this address. A single-use link is sent only here, and it also tells you your sign-in email. Use a mailbox you control that is different from
        <strong className="text-gray-800"> {signInEmail}</strong>.
      </p>
      {saved.loaded && !saved.recoveryEmail && (
        <p className="text-sm text-amber-800 bg-amber-50 border border-amber-200 rounded-lg px-3 py-2">No recovery email is set yet.</p>
      )}
      <ErrorBanner message={apiError} />
      <div>
        <label htmlFor="recovery-email" className="block text-sm font-medium text-gray-700 mb-1">Recovery email</label>
        <input id="recovery-email" type="email" value={form.recoveryEmail} onChange={onChange('recoveryEmail')} autoComplete="off" maxLength={150} disabled={!saved.loaded} className={inputClass(errors.recoveryEmail)} />
        <FieldError message={errors.recoveryEmail} />
      </div>
      <div>
        <label htmlFor="recovery-current-password" className="block text-sm font-medium text-gray-700 mb-1">Current password</label>
        <input id="recovery-current-password" type="password" value={form.currentPassword} onChange={onChange('currentPassword')} autoComplete="current-password" className={inputClass(errors.currentPassword)} />
        <FieldError message={errors.currentPassword} />
      </div>
      <div className="flex flex-wrap gap-2">
        <button type="submit" disabled={saving || !saved.loaded} className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-60">
          {saving && <Loader2 className="w-4 h-4 animate-spin" />} Save recovery email
        </button>
        {saved.recoveryEmail && (
          <button type="button" onClick={() => save(true)} disabled={saving} className="px-4 py-2 rounded-lg text-sm border border-gray-300 hover:bg-gray-50 disabled:opacity-60">
            Remove
          </button>
        )}
      </div>
    </form>
  );
}

/** Change the password (shared endpoint for every staff role). */
function PasswordTab({ applyAuthData }) {
  const EMPTY = { currentPassword: '', newPassword: '', confirmPassword: '' };
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [apiError, setApiError] = useState('');
  const [saving, setSaving] = useState(false);
  const [show, setShow] = useState(false);

  // Staff have no register number: drop that rule from the checklist.
  const checks = passwordChecks(form.newPassword).filter((c) => c.id !== 'different');

  const onChange = (field) => (e) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    setErrors((prev) => ({ ...prev, [field]: '' }));
    setApiError('');
  };

  const submit = async (e) => {
    e.preventDefault();
    if (saving) return;
    const found = validateChangePasswordForm(form);
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setSaving(true);
    try {
      const authData = await changeStaffPassword({ currentPassword: form.currentPassword, newPassword: form.newPassword });
      applyAuthData({ ...authData, passwordChangeRequired: false });
      toastSuccess('Password changed.');
      setForm(EMPTY);
    } catch (err) {
      const message = err?.message || 'Could not change your password.';
      setApiError(message);
      toastError(err, message);
    } finally {
      setSaving(false);
    }
  };

  const type = show ? 'text' : 'password';
  return (
    <form onSubmit={submit} noValidate className="bg-white p-6 rounded-xl shadow-sm border border-gray-100 space-y-4 max-w-lg" aria-labelledby="tab-password">
      <ErrorBanner message={apiError} />
      <div>
        <label htmlFor="current-password" className="block text-sm font-medium text-gray-700 mb-1">Current password</label>
        <input id="current-password" type={type} value={form.currentPassword} onChange={onChange('currentPassword')} autoComplete="current-password" className={inputClass(errors.currentPassword)} />
        <FieldError message={errors.currentPassword} />
      </div>
      <div>
        <label htmlFor="new-password" className="block text-sm font-medium text-gray-700 mb-1">New password</label>
        <div className="relative">
          <input id="new-password" type={type} value={form.newPassword} onChange={onChange('newPassword')} autoComplete="new-password" maxLength={72} className={`${inputClass(errors.newPassword)} pr-10`} />
          <button type="button" onClick={() => setShow((v) => !v)} aria-label={show ? 'Hide passwords' : 'Show passwords'} className="absolute right-2 top-1/2 -translate-y-1/2 p-1 text-gray-400 hover:text-gray-600">
            {show ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
          </button>
        </div>
        <FieldError message={errors.newPassword} />
        <ul className="mt-2 space-y-1">
          {checks.map((c) => (
            <li key={c.id} className={`flex items-center gap-1.5 text-xs ${c.ok ? 'text-green-700' : 'text-gray-500'}`}>
              {c.ok ? <CheckCircle2 className="w-3.5 h-3.5" /> : <Circle className="w-3.5 h-3.5" />} {c.label}
            </li>
          ))}
        </ul>
      </div>
      <div>
        <label htmlFor="confirm-password" className="block text-sm font-medium text-gray-700 mb-1">Confirm new password</label>
        <input id="confirm-password" type={type} value={form.confirmPassword} onChange={onChange('confirmPassword')} autoComplete="new-password" className={inputClass(errors.confirmPassword)} />
        <FieldError message={errors.confirmPassword} />
      </div>
      <button type="submit" disabled={saving} className="inline-flex items-center gap-1.5 bg-blue-600 text-white px-4 py-2 rounded-lg text-sm font-medium hover:bg-blue-700 disabled:opacity-60">
        {saving && <Loader2 className="w-4 h-4 animate-spin" />} Change password
      </button>
    </form>
  );
}

/**
 * Account settings for the signed-in admin or placement officer. Email and password are separate tabs
 * (kept in ?tab=); officers only see Password because their email is managed by the admin.
 */
export default function AdminAccountPage() {
  const { user, role, applyAuthData } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();
  const tabs = [
    ...(role === 'ADMIN' ? [{ value: 'name', label: 'Name', icon: UserRound }, { value: 'email', label: 'Email', icon: Mail }, { value: 'recovery', label: 'Recovery', icon: LifeBuoy }] : []),
    { value: 'password', label: 'Password', icon: KeyRound },
  ];
  const requested = searchParams.get('tab');
  const tab = tabs.some((t) => t.value === requested) ? requested : tabs[0].value;

  const selectTab = (value) => {
    const next = new URLSearchParams(searchParams);
    next.set('tab', value);
    setSearchParams(next, { replace: true });
  };

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <div className="mb-6">
        <h2 className="text-2xl font-bold text-gray-900 mb-1">Account Settings</h2>
        <p className="text-gray-500 text-sm">
          Signed in as {user?.email}. {role === 'ADMIN' ? 'Update your sign-in email, recovery email or password.' : 'Update your password.'}
        </p>
      </div>

      <div role="tablist" aria-label="Account settings" className="flex gap-1 border-b border-gray-200 mb-5 overflow-x-auto overflow-y-hidden">
        {tabs.map((t) => {
          const active = tab === t.value;
          const Icon = t.icon;
          return (
            <button
              key={t.value}
              type="button"
              role="tab"
              id={`tab-${t.value}`}
              aria-selected={active}
              onClick={() => selectTab(t.value)}
              className={`flex items-center gap-2 px-4 py-2.5 text-sm font-semibold border-b-2 -mb-px whitespace-nowrap transition-colors ${
                active ? 'border-blue-600 text-blue-700' : 'border-transparent text-gray-500 hover:text-gray-800'
              }`}
            >
              <Icon className="w-4 h-4" /> {t.label}
            </button>
          );
        })}
      </div>

      {tab === 'name' && <NameTab user={user} applyAuthData={applyAuthData} />}
      {tab === 'email' && <EmailTab currentEmail={user?.email || ''} applyAuthData={applyAuthData} />}
      {tab === 'recovery' && <RecoveryTab signInEmail={user?.email || ''} />}
      {tab === 'password' && <PasswordTab applyAuthData={applyAuthData} />}
    </main>
  );
}
