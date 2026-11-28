import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Mail, KeyRound, ArrowLeft, CheckCircle2, AlertCircle } from 'lucide-react';
import BrandLogo from '../components/BrandLogo';
import LoadingSpinner from '../components/LoadingSpinner';
import { forgotPassword } from '../services/api/authService';
import { toastSuccess, toastError } from '../utils/toast';

export default function ForgotPasswordPage() {
  const [searchParams] = useSearchParams();
  const roleParam = searchParams.get('role'); // 'student' | 'admin' | null

  const [email, setEmail] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [feedbackMessage, setFeedbackMessage] = useState('');

  const backLoginUrl = roleParam === 'student'
    ? '/student/login'
    : roleParam === 'admin'
    ? '/admin/login'
    : '/login';

  const validateEmail = (val) => {
    if (!val || !val.trim()) {
      return 'Email address is required';
    }
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!emailRegex.test(val.trim())) {
      return 'Please enter a valid email address';
    }
    return '';
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (loading) return;

    const validationErr = validateEmail(email);
    if (validationErr) {
      setError(validationErr);
      return;
    }
    setError('');
    setLoading(true);

    try {
      const response = await forgotPassword(email.trim());
      const msg = response?.message || 'If an account exists with this email address, a password reset link has been sent.';
      setFeedbackMessage(msg);
      setSubmitted(true);
      toastSuccess('Password reset request processed.');
    } catch (err) {
      // For security, even on network/client errors, generic feedback can be shown,
      // but if the network completely failed we display the error.
      const errMsg = err.response?.data?.message || err.message || 'Failed to submit request. Please try again.';
      toastError(err, errMsg);
      setError(errMsg);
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
              <KeyRound className="w-10 h-10" />
            </div>
          </div>

          <h2 className="text-2xl font-bold text-gray-900 text-center mb-2">Forgot Password?</h2>
          <p className="text-gray-600 text-center text-sm mb-6 px-4">
            Enter your registered email address to receive a password reset link.
          </p>

          <div className="bg-white p-6 rounded-xl shadow border border-gray-100">
            {submitted ? (
              <div className="text-center py-2 space-y-4">
                <div className="inline-flex items-center justify-center w-12 h-12 bg-green-100 text-green-600 rounded-full mb-1">
                  <CheckCircle2 className="w-7 h-7" />
                </div>
                <h3 className="text-lg font-semibold text-gray-900">Check Your Email</h3>
                <p className="text-sm text-gray-600 leading-relaxed bg-green-50 border border-green-200 rounded-lg p-3">
                  {feedbackMessage}
                </p>
                <p className="text-xs text-gray-500">
                  The link will expire in 15 minutes. Be sure to check your spam or junk folder if you don&apos;t see it within a couple of minutes.
                </p>
                <div className="pt-4 flex flex-col gap-2">
                  <button
                    type="button"
                    onClick={() => {
                      setSubmitted(false);
                      setEmail('');
                    }}
                    className="text-sm text-blue-600 hover:underline"
                  >
                    Send to a different email
                  </button>
                  <Link
                    to={backLoginUrl}
                    className="inline-flex items-center justify-center gap-2 text-sm font-medium text-gray-700 hover:text-gray-900 pt-2"
                  >
                    <ArrowLeft className="w-4 h-4" /> Back to Login
                  </Link>
                </div>
              </div>
            ) : (
              <form onSubmit={handleSubmit} noValidate className="space-y-4">
                {error && (
                  <div className="flex items-start gap-2 bg-red-50 border border-red-200 text-red-700 text-sm px-4 py-3 rounded-lg">
                    <AlertCircle className="w-4 h-4 mt-0.5 flex-shrink-0" />
                    <span>{error}</span>
                  </div>
                )}

                <div>
                  <label htmlFor="forgot-email" className="block text-sm font-medium text-gray-700 mb-1">
                    Email Address
                  </label>
                  <div className="relative">
                    <input
                      id="forgot-email"
                      type="email"
                      autoComplete="email"
                      placeholder="e.g. yourname@gces.edu"
                      value={email}
                      onChange={(e) => {
                        setEmail(e.target.value);
                        if (error) setError('');
                      }}
                      disabled={loading}
                      className={`w-full pl-10 pr-3 py-2.5 border rounded-lg text-sm focus:outline-none focus:ring-2 focus:ring-blue-500 ${
                        error ? 'border-red-400' : 'border-gray-300'
                      } disabled:opacity-60`}
                    />
                    <Mail className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
                  </div>
                </div>

                <button
                  type="submit"
                  disabled={loading}
                  aria-busy={loading}
                  className="w-full bg-blue-600 text-white py-2.5 rounded-lg hover:bg-blue-700 transition-colors font-semibold text-sm disabled:opacity-60 disabled:cursor-not-allowed flex items-center justify-center gap-2"
                >
                  {loading ? (
                    <LoadingSpinner size="sm" color="white" label="Sending reset link…" showLabel />
                  ) : (
                    'Send Reset Link'
                  )}
                </button>

                <div className="pt-2 text-center">
                  <Link
                    to={backLoginUrl}
                    className="inline-flex items-center gap-1.5 text-sm text-gray-600 hover:text-gray-900 transition-colors"
                  >
                    <ArrowLeft className="w-4 h-4" /> Back to Login
                  </Link>
                </div>
              </form>
            )}
          </div>
        </div>
      </main>
    </div>
  );
}
