import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Eye, EyeOff, Lock, CheckCircle2, AlertCircle, Check, X, ArrowRight } from 'lucide-react';
import BrandLogo from '../components/BrandLogo';
import LoadingSpinner from '../components/LoadingSpinner';
import { resetPassword } from '../services/api/authService';
import { toastSuccess, toastError } from '../utils/toast';

export default function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token');

  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [loading, setLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');
  const [isTokenInvalid, setIsTokenInvalid] = useState(false);
  const [success, setSuccess] = useState(false);

  // Requirements checklist
  const checks = {
    length: newPassword.length >= 8,
    maxBytes: new Blob([newPassword]).size <= 72,
    uppercase: /[A-Z]/.test(newPassword),
    lowercase: /[a-z]/.test(newPassword),
    digit: /[0-9]/.test(newPassword),
    match: newPassword.length > 0 && newPassword === confirmPassword,
  };

  const isFormValid =
    checks.length &&
    checks.maxBytes &&
    checks.uppercase &&
    checks.lowercase &&
    checks.digit &&
    checks.match;

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (loading) return;
    setErrorMessage('');

    if (!token) {
      setErrorMessage('Reset token is missing. Please use the link provided in your email.');
      setIsTokenInvalid(true);
      return;
    }

    if (!newPassword || !confirmPassword) {
      setErrorMessage('Please fill in both password fields.');
      return;
    }

    if (newPassword !== confirmPassword) {
      setErrorMessage('Passwords do not match.');
      return;
    }

    if (!checks.length || !checks.uppercase || !checks.lowercase || !checks.digit) {
      setErrorMessage('Password does not meet the security requirements.');
      return;
    }

    setLoading(true);
    try {
      await resetPassword(token, newPassword);
      setSuccess(true);
      toastSuccess('Password reset successfully! You can now log in.');
    } catch (err) {
      const msg =
        err.response?.data?.message ||
        err.message ||
        'Failed to reset password. The link may be invalid or expired.';
      setErrorMessage(msg);
      if (
        msg.toLowerCase().includes('expired') ||
        msg.toLowerCase().includes('invalid') ||
        msg.toLowerCase().includes('token')
      ) {
        setIsTokenInvalid(true);
      }
      toastError(err, msg);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Header */}
      <header className="flex items-center gap-3 px-6 py-4 bg-white shadow-sm">
        <Link to="/" className="flex items-center gap-3">
          <BrandLogo className="h-12" />
          <div>
            <h1 className="font-bold text-lg leading-none">GCE Srirangam</h1>
            <p className="text-xs text-gray-500">Placement Cell</p>
          </div>
        </Link>
      </header>

      {/* Main Content */}
      <main className="flex-1 flex items-center justify-center px-4 py-12">
        <div className="w-full max-w-md">
          <div className="flex justify-center mb-5">
            <div className="bg-blue-100 p-4 rounded-full text-blue-600">
              <Lock className="w-10 h-10" />
            </div>
          </div>

          <h2 className="text-2xl font-bold text-gray-900 text-center mb-1">
            {success ? 'Password Reset Complete' : 'Reset Your Password'}
          </h2>
          <p className="text-gray-600 text-center text-sm mb-6 px-4">
            {success
              ? 'Your password has been securely updated'
              : 'Create a new secure password for your account'}
          </p>

          <div className="bg-white p-6 rounded-xl shadow border border-gray-100">
            {/* Missing token state */}
            {!token && !success && (
              <div className="text-center py-4 space-y-4">
                <div className="inline-flex items-center justify-center w-12 h-12 bg-red-100 text-red-600 rounded-full mb-1">
                  <AlertCircle className="w-7 h-7" />
                </div>
                <h3 className="text-lg font-semibold text-gray-900">Invalid Reset Link</h3>
                <p className="text-sm text-gray-600">
                  This password reset link is invalid or incomplete because it does not contain a reset token.
                </p>
                <div className="pt-2">
                  <Link
                    to="/forgot-password"
                    className="inline-flex items-center justify-center px-4 py-2.5 bg-blue-600 text-white rounded-lg hover:bg-blue-700 text-sm font-medium transition-colors"
                  >
                    Request a new reset link
                  </Link>
                </div>
              </div>
            )}

            {/* Success state */}
            {success && (
              <div className="text-center py-4 space-y-4">
                <div className="inline-flex items-center justify-center w-12 h-12 bg-green-100 text-green-600 rounded-full mb-1">
                  <CheckCircle2 className="w-7 h-7" />
                </div>
                <h3 className="text-lg font-semibold text-gray-900">All Done!</h3>
                <p className="text-sm text-gray-600 bg-green-50 border border-green-200 rounded-lg p-3">
                  Your password has been reset successfully. You can now log in with your new password.
                </p>
                <div className="pt-4 flex flex-col gap-2">
                  <Link
                    to="/login"
                    className="w-full inline-flex items-center justify-center gap-2 bg-blue-600 text-white py-2.5 rounded-lg hover:bg-blue-700 transition-colors font-semibold text-sm"
                  >
                    Proceed to Login <ArrowRight className="w-4 h-4" />
                  </Link>
                </div>
              </div>
            )}

            {/* Form state */}
            {token && !success && (
              <form onSubmit={handleSubmit} noValidate className="space-y-4">
                {errorMessage && (
                  <div className="flex items-start gap-2 bg-red-50 border border-red-200 text-red-700 text-sm px-4 py-3 rounded-lg">
                    <AlertCircle className="w-4 h-4 mt-0.5 flex-shrink-0" />
                    <div className="flex-1">
                      <span>{errorMessage}</span>
                      {isTokenInvalid && (
                        <div className="mt-2">
                          <Link
                            to="/forgot-password"
                            className="font-medium underline hover:text-red-800"
                          >
                            Request a new reset link
                          </Link>
                        </div>
                      )}
                    </div>
                  </div>
                )}

                {/* New Password */}
                <div>
                  <label htmlFor="new-password" className="block text-sm font-medium text-gray-700 mb-1">
                    New Password
                  </label>
                  <div className="relative">
                    <input
                      id="new-password"
                      type={showPassword ? 'text' : 'password'}
                      autoComplete="new-password"
                      placeholder="At least 8 characters"
                      value={newPassword}
                      onChange={(e) => {
                        setNewPassword(e.target.value);
                        if (errorMessage) setErrorMessage('');
                      }}
                      disabled={loading}
                      className="w-full px-3 py-2.5 border border-gray-300 rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 pr-10 disabled:opacity-60"
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword((v) => !v)}
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-500 hover:text-gray-700"
                    >
                      {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                    </button>
                  </div>
                </div>

                {/* Confirm Password */}
                <div>
                  <label htmlFor="confirm-password" className="block text-sm font-medium text-gray-700 mb-1">
                    Confirm New Password
                  </label>
                  <div className="relative">
                    <input
                      id="confirm-password"
                      type={showConfirm ? 'text' : 'password'}
                      autoComplete="new-password"
                      placeholder="Repeat new password"
                      value={confirmPassword}
                      onChange={(e) => {
                        setConfirmPassword(e.target.value);
                        if (errorMessage) setErrorMessage('');
                      }}
                      disabled={loading}
                      className="w-full px-3 py-2.5 border border-gray-300 rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 pr-10 disabled:opacity-60"
                    />
                    <button
                      type="button"
                      onClick={() => setShowConfirm((v) => !v)}
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-500 hover:text-gray-700"
                    >
                      {showConfirm ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                    </button>
                  </div>
                </div>

                {/* Requirements Checklist */}
                <div className="bg-gray-50 p-3.5 rounded-lg border border-gray-200 text-xs space-y-1.5">
                  <p className="font-semibold text-gray-700 mb-1">Password Requirements:</p>
                  <div className={`flex items-center gap-1.5 ${checks.length ? 'text-green-700' : 'text-gray-500'}`}>
                    {checks.length ? <Check className="w-3.5 h-3.5 text-green-600" /> : <X className="w-3.5 h-3.5 text-gray-400" />}
                    <span>At least 8 characters</span>
                  </div>
                  <div className={`flex items-center gap-1.5 ${checks.uppercase ? 'text-green-700' : 'text-gray-500'}`}>
                    {checks.uppercase ? <Check className="w-3.5 h-3.5 text-green-600" /> : <X className="w-3.5 h-3.5 text-gray-400" />}
                    <span>At least one uppercase letter (A-Z)</span>
                  </div>
                  <div className={`flex items-center gap-1.5 ${checks.lowercase ? 'text-green-700' : 'text-gray-500'}`}>
                    {checks.lowercase ? <Check className="w-3.5 h-3.5 text-green-600" /> : <X className="w-3.5 h-3.5 text-gray-400" />}
                    <span>At least one lowercase letter (a-z)</span>
                  </div>
                  <div className={`flex items-center gap-1.5 ${checks.digit ? 'text-green-700' : 'text-gray-500'}`}>
                    {checks.digit ? <Check className="w-3.5 h-3.5 text-green-600" /> : <X className="w-3.5 h-3.5 text-gray-400" />}
                    <span>At least one digit (0-9)</span>
                  </div>
                  <div className={`flex items-center gap-1.5 ${checks.match ? 'text-green-700' : 'text-gray-500'}`}>
                    {checks.match ? <Check className="w-3.5 h-3.5 text-green-600" /> : <X className="w-3.5 h-3.5 text-gray-400" />}
                    <span>Passwords match</span>
                  </div>
                </div>

                <button
                  type="submit"
                  disabled={loading || !isFormValid}
                  aria-busy={loading}
                  className="w-full bg-blue-600 text-white py-2.5 rounded-lg hover:bg-blue-700 transition-colors font-semibold text-sm disabled:opacity-60 disabled:cursor-not-allowed flex items-center justify-center gap-2"
                >
                  {loading ? (
                    <LoadingSpinner size="sm" color="white" label="Updating password…" showLabel />
                  ) : (
                    'Reset Password'
                  )}
                </button>
              </form>
            )}
          </div>
        </div>
      </main>
    </div>
  );
}
