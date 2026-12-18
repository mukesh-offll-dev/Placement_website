import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AlertCircle, ArrowLeft, CheckCircle2, Circle, Eye, EyeOff, KeyRound, Loader2, Mail } from 'lucide-react';
import AuthShell from '../components/AuthShell';
import { requestStudentResetCode, resetStudentPasswordWithCode } from '../services/authService.js';
import {
  resetPasswordChecks,
  validateRegisterNumber,
  validateResetCode,
  validateResetForm,
} from '../utils/passwordReset';
import { toastSuccess } from '../utils/toast';

const inputBase =
  'w-full px-3 py-2.5 border rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 disabled:opacity-60';

/**
 * Student "forgot password" on /forgot-password?role=student:
 * 1. register number -> the server emails a 6-digit code and shows where (e.g. "muk*****@gmail.com");
 * 2. code + new password -> back to the student sign-in.
 */
export default function StudentForgotPassword() {
  const navigate = useNavigate();
  const [step, setStep] = useState('register'); // register | code
  const [registerNumber, setRegisterNumber] = useState('');
  const [sentTo, setSentTo] = useState({ maskedEmail: '', minutes: 10 });
  const [code, setCode] = useState('');
  const [form, setForm] = useState({ newPassword: '', confirmPassword: '' });
  const [errors, setErrors] = useState({});
  const [apiError, setApiError] = useState('');
  const [info, setInfo] = useState('');
  const [show, setShow] = useState(false);
  const [loading, setLoading] = useState(false);

  const sendCode = async (e) => {
    e?.preventDefault();
    if (loading) return;
    const problem = validateRegisterNumber(registerNumber);
    setErrors(problem ? { registerNumber: problem } : {});
    setApiError('');
    setInfo('');
    if (problem) return;
    setLoading(true);
    try {
      const res = await requestStudentResetCode(registerNumber);
      setSentTo({ maskedEmail: res.maskedEmail, minutes: res.expiresInMinutes });
      if (step === 'code') setInfo(`A new code was sent to ${res.maskedEmail}. Use the newest one.`);
      setCode('');
      setStep('code');
    } catch (err) {
      setApiError(err?.message || 'Could not send the code. Please try again.');
    } finally {
      setLoading(false);
    }
  };

  const submitReset = async (e) => {
    e.preventDefault();
    if (loading) return;
    const next = validateResetForm(form);
    const codeProblem = validateResetCode(code);
    if (codeProblem) next.code = codeProblem;
    setErrors(next);
    setApiError('');
    setInfo('');
    if (Object.keys(next).length) return;
    setLoading(true);
    try {
      await resetStudentPasswordWithCode({ registerNumber, code, newPassword: form.newPassword });
      toastSuccess('Password updated. Sign in with your new password.');
      navigate('/student/login', { replace: true });
    } catch (err) {
      setApiError(err?.message || 'Could not reset the password. Please try again.');
    } finally {
      setLoading(false);
    }
  };

  const onField = (field) => (e) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    if (errors[field]) setErrors((x) => ({ ...x, [field]: undefined }));
  };
  const cls = (field) => `${inputBase} ${errors[field] ? 'border-red-400' : 'border-gray-300'}`;
  const checks = resetPasswordChecks(form.newPassword);

  return (
    <AuthShell current="institution" hideSwitcher>
      <div className="w-full max-w-md">
        <div className="flex justify-center mb-5">
          <div className="bg-blue-100 p-4 rounded-full">
            <KeyRound className="w-10 h-10 text-blue-700" />
          </div>
        </div>
        <h1 className="text-2xl font-bold text-gray-900 text-center mb-1">
          {step === 'register' ? 'Forgot password?' : 'Enter the code'}
        </h1>
        <p className="text-gray-500 text-center text-sm mb-6">
          {step === 'register' ? (
            'Enter your register number. We will email a 6-digit code to the email address on your account.'
          ) : (
            <>
              We sent a 6-digit code to <span className="font-semibold text-gray-800">{sentTo.maskedEmail}</span>.
              Check that inbox (and spam), then enter the code and your new password. It expires in {sentTo.minutes}{' '}
              minutes.
            </>
          )}
        </p>

        {apiError && (
          <div
            className="flex items-start gap-2 bg-red-50 border border-red-200 text-red-700 text-sm px-4 py-3 rounded-lg mb-4"
            role="alert"
          >
            <AlertCircle className="w-4 h-4 mt-0.5 shrink-0" />
            <span>{apiError}</span>
          </div>
        )}
        {info && (
          <div className="flex items-start gap-2 bg-green-50 border border-green-200 text-green-800 text-sm px-4 py-3 rounded-lg mb-4" role="status">
            <CheckCircle2 className="w-4 h-4 mt-0.5 shrink-0" />
            <span>{info}</span>
          </div>
        )}

        {step === 'register' ? (
          <form onSubmit={sendCode} noValidate className="bg-white p-6 rounded-xl shadow space-y-4">
            <div>
              <label htmlFor="forgot-register-number" className="block text-sm font-medium text-gray-700 mb-1">
                Register number
              </label>
              <input
                id="forgot-register-number"
                type="text"
                inputMode="numeric"
                autoComplete="username"
                value={registerNumber}
                onChange={(e) => {
                  setRegisterNumber(e.target.value);
                  if (errors.registerNumber) setErrors({});
                }}
                disabled={loading}
                className={cls('registerNumber')}
              />
              {errors.registerNumber && <p className="text-red-500 text-xs mt-1">{errors.registerNumber}</p>}
            </div>
            <button
              type="submit"
              disabled={loading}
              aria-busy={loading}
              className="w-full bg-blue-600 text-white py-2.5 rounded-lg hover:bg-blue-700 transition-colors font-semibold text-sm flex items-center justify-center gap-2 disabled:opacity-60 disabled:cursor-not-allowed"
            >
              {loading ? <Loader2 className="w-4 h-4 animate-spin" /> : <Mail className="w-4 h-4" />}
              {loading ? 'Sending…' : 'Send code'}
            </button>
          </form>
        ) : (
          <form onSubmit={submitReset} noValidate className="bg-white p-6 rounded-xl shadow space-y-4">
            <div>
              <label htmlFor="reset-code" className="block text-sm font-medium text-gray-700 mb-1">
                6-digit code
              </label>
              <input
                id="reset-code"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                value={code}
                onChange={(e) => {
                  setCode(e.target.value.replace(/\D/g, '').slice(0, 6));
                  if (errors.code) setErrors((x) => ({ ...x, code: undefined }));
                }}
                disabled={loading}
                className={`${cls('code')} tracking-[0.4em] text-center text-lg font-semibold`}
              />
              {errors.code && <p className="text-red-500 text-xs mt-1">{errors.code}</p>}
            </div>

            <div>
              <label htmlFor="reset-new-password" className="block text-sm font-medium text-gray-700 mb-1">
                New password
              </label>
              <div className="relative">
                <input
                  id="reset-new-password"
                  type={show ? 'text' : 'password'}
                  autoComplete="new-password"
                  value={form.newPassword}
                  onChange={onField('newPassword')}
                  disabled={loading}
                  className={`${cls('newPassword')} pr-10`}
                />
                <button
                  type="button"
                  onClick={() => setShow((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-500"
                  aria-label={show ? 'Hide passwords' : 'Show passwords'}
                >
                  {show ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
              {errors.newPassword && <p className="text-red-500 text-xs mt-1">{errors.newPassword}</p>}
              <ul className="mt-2 grid grid-cols-1 sm:grid-cols-2 gap-1">
                {checks.map((c) => (
                  <li key={c.id} className={`flex items-center gap-1.5 text-xs ${c.ok ? 'text-green-700' : 'text-gray-500'}`}>
                    {c.ok ? <CheckCircle2 className="w-3.5 h-3.5" /> : <Circle className="w-3.5 h-3.5" />}
                    {c.label}
                  </li>
                ))}
              </ul>
            </div>

            <div>
              <label htmlFor="reset-confirm-password" className="block text-sm font-medium text-gray-700 mb-1">
                Confirm new password
              </label>
              <input
                id="reset-confirm-password"
                type={show ? 'text' : 'password'}
                autoComplete="new-password"
                value={form.confirmPassword}
                onChange={onField('confirmPassword')}
                disabled={loading}
                className={cls('confirmPassword')}
              />
              {errors.confirmPassword && <p className="text-red-500 text-xs mt-1">{errors.confirmPassword}</p>}
            </div>

            <button
              type="submit"
              disabled={loading}
              aria-busy={loading}
              className="w-full bg-blue-600 text-white py-2.5 rounded-lg hover:bg-blue-700 transition-colors font-semibold text-sm flex items-center justify-center gap-2 disabled:opacity-60 disabled:cursor-not-allowed"
            >
              {loading && <Loader2 className="w-4 h-4 animate-spin" />}
              {loading ? 'Saving…' : 'Reset password'}
            </button>
            <div className="flex justify-between text-sm">
              <button
                type="button"
                onClick={() => {
                  setStep('register');
                  setApiError('');
                  setInfo('');
                  setErrors({});
                }}
                className="text-gray-600 hover:text-blue-700 font-medium"
              >
                Change register number
              </button>
              <button type="button" onClick={sendCode} disabled={loading} className="text-blue-700 hover:underline font-medium">
                Resend code
              </button>
            </div>
          </form>
        )}

        <p className="mt-5 text-center text-sm">
          <Link to="/student/login" className="inline-flex items-center gap-1.5 text-gray-600 hover:text-blue-700 font-medium">
            <ArrowLeft className="w-4 h-4" /> Back to sign in
          </Link>
        </p>
      </div>
    </AuthShell>
  );
}
