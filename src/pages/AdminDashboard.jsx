import { useState, useEffect, useMemo, useCallback } from 'react';
import { Link } from 'react-router-dom';
import {
  Bell,
  UserCheck,
  Send,
  TrendingUp,
  Briefcase,
  AlertCircle,
  CheckCircle2,
  Users,
  Search,
  X,
  Clock,
  Sparkles,
  RefreshCw,
} from 'lucide-react';
import EmptyState from '../components/EmptyState';
<<<<<<< Updated upstream:src/pages/AdminDashboard.jsx
=======
import LoadingSpinner from '../components/LoadingSpinner';
import { toastSuccess, toastError } from '../utils/toast';
import {
  getProfileReminderStats,
  getIncompleteStudents,
  sendProfileRemindersDetailed,
} from '../services/api/adminService';
>>>>>>> Stashed changes:frontend/src/pages/AdminDashboard.jsx

const COMPANIES = ['Google', 'Amazon', 'Microsoft', 'Infosys', 'TCS', 'Wipro', 'Zoho'];
const ROLES = ['Software Engineer', 'Data Analyst', 'Product Manager', 'DevOps Engineer'];

const initialJobs = [
  {
    id: 1,
    company: 'Google',
    role: 'Software Engineer',
    cgpa: '8.5+',
    deadline: 'Oct 25, 2026',
    status: 'Active',
    posted: '2h ago',
  },
  {
    id: 2,
    company: 'Amazon',
    role: 'Data Analyst',
    cgpa: '7.5+',
    deadline: 'Nov 01, 2026',
    status: 'Active',
    posted: '5h ago',
  },
];

export default function AdminDashboard() {
  // Counter is incremented but not rendered yet; keep the setter, drop the binding.
  const [, setNotifCount] = useState(0);
  const [jobs, setJobs] = useState(initialJobs);
  const [stats, setStats] = useState({
    totalJobs: 2,
    weeklyPosted: 2,
    registeredStudents: 1248,
    appliedToday: 156,
  });

  // Profile Reminders state
  const [reminderStats, setReminderStats] = useState({
    totalStudents: 0,
    completedProfiles: 0,
    incompleteProfiles: 0,
    completionRate: 0,
  });
  const [loadingStats, setLoadingStats] = useState(true);
  const [incompleteStudents, setIncompleteStudents] = useState([]);
  const [loadingIncomplete, setLoadingIncomplete] = useState(false);
  const [showIncompleteModal, setShowIncompleteModal] = useState(false);
  const [showConfirmModal, setShowConfirmModal] = useState(false);
  const [isSendingReminders, setIsSendingReminders] = useState(false);
  const [studentSearchQuery, setStudentSearchQuery] = useState('');

  const WEEKLY_TARGET = 20;
  const progress = Math.min((stats.weeklyPosted / WEEKLY_TARGET) * 100, 100);

  // Fetch reminder stats
  const fetchStats = useCallback(async () => {
    try {
      setLoadingStats(true);
      const data = await getProfileReminderStats();
      if (data) {
        setReminderStats({
          totalStudents: Number(data.totalStudents || 0),
          completedProfiles: Number(data.completedProfiles || 0),
          incompleteProfiles: Number(data.incompleteProfiles || 0),
          completionRate: Number(data.completionRate || 0),
        });
      }
    } catch (err) {
      // Fallback silently if API is warming up
      console.warn('Could not load profile reminder stats:', err);
    } finally {
      setLoadingStats(false);
    }
  }, []);

  useEffect(() => {
    fetchStats();
  }, [fetchStats]);

  // Fetch list of students with incomplete profiles
  const handleOpenIncompleteList = async () => {
    setShowIncompleteModal(true);
    setLoadingIncomplete(true);
    try {
      const list = await getIncompleteStudents();
      setIncompleteStudents(Array.isArray(list) ? list : []);
    } catch (err) {
      toastError(err, 'Failed to load incomplete student profiles');
    } finally {
      setLoadingIncomplete(false);
    }
  };

  // Trigger reminders
  const handleSendReminders = async () => {
    setIsSendingReminders(true);
    try {
      const result = await sendProfileRemindersDetailed();
      setShowConfirmModal(false);
      const msg =
        result?.message ||
        `Sent reminders to ${result?.remindedCount || 0} student(s).`;
      toastSuccess(msg);
      // Refresh stats & list
      await fetchStats();
      if (showIncompleteModal) {
        const updatedList = await getIncompleteStudents();
        setIncompleteStudents(Array.isArray(updatedList) ? updatedList : []);
      }
    } catch (err) {
      toastError(err, 'Failed to send profile reminders');
    } finally {
      setIsSendingReminders(false);
    }
  };

  // Filtered incomplete students based on search input
  const filteredStudents = useMemo(() => {
    if (!studentSearchQuery.trim()) return incompleteStudents;
    const q = studentSearchQuery.toLowerCase().trim();
    return incompleteStudents.filter(
      (s) =>
        (s.fullName && s.fullName.toLowerCase().includes(q)) ||
        (s.rollNo && s.rollNo.toLowerCase().includes(q)) ||
        (s.department && s.department.toLowerCase().includes(q)) ||
        (s.email && s.email.toLowerCase().includes(q))
    );
  }, [incompleteStudents, studentSearchQuery]);

  useEffect(() => {
    const interval = setInterval(() => {
      const newJob = {
        id: Date.now(),
        company: COMPANIES[Math.floor(Math.random() * COMPANIES.length)],
        role: ROLES[Math.floor(Math.random() * ROLES.length)],
        cgpa: `${(6.5 + Math.random() * 2).toFixed(1)}+`,
        deadline: 'Nov 30, 2026',
        status: 'Active',
        posted: 'Just now',
      };
      setJobs((prev) => [newJob, ...prev.slice(0, 9)]);
      setStats((prev) => ({
        ...prev,
        totalJobs: prev.totalJobs + 1,
        weeklyPosted: prev.weeklyPosted + 1,
        appliedToday: prev.appliedToday + Math.floor(Math.random() * 5 + 1),
      }));
      setNotifCount((n) => n + 1);
    }, 10000);
    return () => clearInterval(interval);
  }, []);

  useEffect(() => {
    const interval = setInterval(() => {
      setStats((prev) => ({
        ...prev,
        registeredStudents: prev.registeredStudents + (Math.random() > 0.5 ? 1 : 0),
      }));
    }, 5000);
    return () => clearInterval(interval);
  }, []);

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <h2 className="text-2xl md:text-3xl font-bold mb-1">Admin Dashboard Overview</h2>
      <p className="text-gray-500 mb-6 text-sm">
        Welcome back, Admin. Here&apos;s what&apos;s happening today in the placement portal.
      </p>

      {/* Summary Cards */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-8">
        <div className="bg-white rounded-xl p-4 shadow-sm">
          <p className="text-xs text-gray-500 mb-1">Total Active Jobs</p>
          <p className="text-2xl font-bold text-blue-600">{stats.totalJobs}</p>
          <p className="text-xs text-green-500 mt-1">↑ Live</p>
        </div>
        <div className="bg-white rounded-xl p-4 shadow-sm">
          <p className="text-xs text-gray-500 mb-1">Posted This Week</p>
          <p className="text-2xl font-bold text-gray-900">{stats.weeklyPosted}</p>
          <div className="w-full bg-gray-200 h-1.5 rounded mt-2">
            <div
              className="bg-blue-600 h-1.5 rounded transition-all duration-700"
              style={{ width: `${progress}%` }}
            />
          </div>
        </div>
        <div className="bg-white rounded-xl p-4 shadow-sm">
          <p className="text-xs text-gray-500 mb-1">Registered Students</p>
          <p className="text-2xl font-bold text-gray-900">{stats.registeredStudents}</p>
          <p className="text-xs text-blue-500 mt-1">↑ Growing</p>
        </div>
        <div className="bg-white rounded-xl p-4 shadow-sm">
          <p className="text-xs text-gray-500 mb-1">Applied Today</p>
          <p className="text-2xl font-bold text-gray-900">{stats.appliedToday}</p>
          <p className="text-xs text-green-500 mt-1">↑ Active</p>
        </div>
      </div>

      {/* Incomplete Profile Reminders Section Card */}
      <section className="bg-white rounded-2xl p-5 md:p-6 shadow-sm border border-gray-100 mb-8 transition-all">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 mb-5 pb-4 border-b border-gray-100">
          <div className="flex items-start gap-3">
            <div className="w-10 h-10 rounded-xl bg-amber-50 border border-amber-100 flex items-center justify-center text-amber-600 shrink-0">
              <AlertCircle className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-lg font-bold text-gray-900">Incomplete Student Profile Reminders</h3>
                <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-50 text-amber-700 border border-amber-200">
                  <Sparkles className="w-3 h-3 text-amber-500" />
                  Auto-Nudge
                </span>
              </div>
              <p className="text-xs md:text-sm text-gray-500 mt-0.5">
                Identify students who have not completed their placement details and trigger in-app & email reminders.
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              onClick={fetchStats}
              title="Refresh statistics"
              className="p-2 text-gray-400 hover:text-gray-700 hover:bg-gray-100 rounded-lg transition-colors"
            >
              <RefreshCw className={`w-4 h-4 ${loadingStats ? 'animate-spin' : ''}`} />
            </button>
            <button
              type="button"
              onClick={handleOpenIncompleteList}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs md:text-sm font-semibold text-gray-700 bg-gray-100 hover:bg-gray-200 rounded-lg transition-colors"
            >
              <Users className="w-4 h-4 text-gray-600" />
              View Incomplete Profiles
            </button>
            <button
              type="button"
              onClick={() => setShowConfirmModal(true)}
              disabled={isSendingReminders || reminderStats.incompleteProfiles === 0}
              className={`inline-flex items-center gap-2 px-4 py-2 text-xs md:text-sm font-semibold text-white rounded-lg transition-all shadow-sm ${
                reminderStats.incompleteProfiles === 0
                  ? 'bg-gray-300 cursor-not-allowed text-gray-500'
                  : 'bg-amber-600 hover:bg-amber-700 active:scale-[0.98]'
              }`}
            >
              {isSendingReminders ? (
                <>
                  <LoadingSpinner size="sm" color="white" />
                  <span>Sending Reminders...</span>
                </>
              ) : (
                <>
                  <Send className="w-4 h-4" />
                  <span>Send Profile Reminders ({reminderStats.incompleteProfiles})</span>
                </>
              )}
            </button>
          </div>
        </div>

        {/* Real-time Profile Statistics Grid */}
        <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
          <div className="bg-gray-50/70 rounded-xl p-3.5 border border-gray-100">
            <p className="text-xs text-gray-500 font-medium">Total Active Students</p>
            <p className="text-2xl font-bold text-gray-900 mt-1">
              {loadingStats ? <LoadingSpinner size="sm" color="gray" /> : reminderStats.totalStudents}
            </p>
            <span className="inline-flex items-center gap-1 text-[11px] text-gray-500 mt-1">
              <Users className="w-3 h-3" /> Directory
            </span>
          </div>

          <div className="bg-emerald-50/50 rounded-xl p-3.5 border border-emerald-100/70">
            <p className="text-xs text-emerald-700 font-medium">Completed Profiles</p>
            <p className="text-2xl font-bold text-emerald-800 mt-1">
              {loadingStats ? <LoadingSpinner size="sm" color="gray" /> : reminderStats.completedProfiles}
            </p>
            <span className="inline-flex items-center gap-1 text-[11px] text-emerald-600 mt-1">
              <CheckCircle2 className="w-3 h-3 text-emerald-500" /> Placement Ready
            </span>
          </div>

          <div className="bg-amber-50/50 rounded-xl p-3.5 border border-amber-100/70">
            <p className="text-xs text-amber-700 font-medium">Incomplete Profiles</p>
            <p className="text-2xl font-bold text-amber-800 mt-1">
              {loadingStats ? <LoadingSpinner size="sm" color="gray" /> : reminderStats.incompleteProfiles}
            </p>
            <span className="inline-flex items-center gap-1 text-[11px] text-amber-600 mt-1">
              <AlertCircle className="w-3 h-3 text-amber-500" /> Action Needed
            </span>
          </div>

          <div className="bg-blue-50/50 rounded-xl p-3.5 border border-blue-100/70">
            <div className="flex justify-between items-center">
              <p className="text-xs text-blue-700 font-medium">Completion Rate</p>
              <span className="text-xs font-semibold text-blue-800">{reminderStats.completionRate}%</span>
            </div>
            <div className="w-full bg-blue-100 h-2 rounded-full mt-2.5 overflow-hidden">
              <div
                className="bg-blue-600 h-2 rounded-full transition-all duration-700"
                style={{ width: `${Math.min(100, Math.max(0, reminderStats.completionRate))}%` }}
              />
            </div>
            <p className="text-[11px] text-blue-600 mt-2 font-medium">
              {reminderStats.completionRate >= 80 ? '✓ Healthy portal rate' : 'Nudge students to improve rate'}
            </p>
          </div>
        </div>
      </section>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Job Feed */}
        <div className="lg:col-span-2">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-lg font-bold">Recent Job Activity Feed</h3>
            <Link
              to="/admin/jobs"
              className="text-sm text-blue-600 hover:underline"
            >
              View all →
            </Link>
          </div>

          {jobs.length === 0 ? (
            <EmptyState
              type="empty"
              icon={Briefcase}
              title="No recent job activity"
              description="No recruitment drives have been posted recently."
              action={{
                label: 'Post New Job',
                to: '/admin/jobs',
                icon: Briefcase,
              }}
            />
          ) : (
            <div className="space-y-3">
              {jobs.map((job) => (
                <div
                  key={job.id}
                  className="bg-white rounded-xl p-4 flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3 shadow-sm"
                >
                  <div className="flex gap-3 items-center">
                    <div className="w-12 h-12 bg-blue-100 rounded-lg flex items-center justify-center font-bold text-blue-700 text-sm shrink-0">
                      {job.company.slice(0, 2).toUpperCase()}
                    </div>
                    <div>
                      <p className="font-semibold text-sm">{job.company}</p>
                      <p className="text-gray-500 text-xs">
                        {job.role} &nbsp;|&nbsp; CGPA: {job.cgpa}
                      </p>
                      <p className="text-gray-400 text-xs">Deadline: {job.deadline}</p>
                    </div>
                  </div>
                  <div className="text-left sm:text-right">
                    <span className="bg-green-100 text-green-600 px-3 py-1 rounded-full text-xs">
                      ● {job.status}
                    </span>
                    <p className="text-gray-400 text-xs mt-1">Posted {job.posted}</p>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Right Side */}
        <div className="space-y-5">
          {/* Job Statistics */}
          <div className="bg-white rounded-xl p-5 shadow-sm">
            <h3 className="font-bold mb-4 flex items-center gap-2 text-sm">
              <TrendingUp className="w-4 h-4 text-blue-600" /> Job Statistics
            </h3>
            <div className="flex justify-between mb-2">
              <span className="text-gray-500 text-sm">Total Active Jobs</span>
              <span className="text-2xl font-bold text-blue-600">{stats.totalJobs}</span>
            </div>
            <div className="w-full bg-gray-200 h-2 rounded mt-3">
              <div
                className="bg-blue-600 h-2 rounded transition-all duration-700"
                style={{ width: `${progress}%` }}
              />
            </div>
            <div className="flex justify-between mt-3 text-xs">
              <span className="text-gray-500">Posted This Week</span>
              <span className="font-semibold">{stats.weeklyPosted} / {WEEKLY_TARGET}</span>
            </div>
          </div>

          {/* Student Engagement */}
          <div className="bg-white rounded-xl p-5 shadow-sm">
            <h3 className="font-bold mb-4 flex items-center gap-2 text-sm">
              <UserCheck className="w-4 h-4 text-blue-600" /> Student Engagement
            </h3>
            <div className="flex justify-between items-center mb-3">
              <div className="flex items-center gap-2">
                <UserCheck className="w-4 h-4 text-blue-500" />
                <span className="text-gray-500 text-sm">Total Registered</span>
              </div>
              <span className="font-bold text-sm">{stats.registeredStudents}</span>
            </div>
            <div className="flex justify-between items-center">
              <div className="flex items-center gap-2">
                <Send className="w-4 h-4 text-green-500" />
                <span className="text-gray-500 text-sm">Applied Today</span>
              </div>
              <span className="font-bold text-sm">{stats.appliedToday}</span>
            </div>
            <button
              onClick={() => toastSuccess('Student engagement report generated and downloaded successfully!')}
              className="w-full mt-5 bg-blue-600 hover:bg-blue-700 text-white py-2 rounded-lg font-semibold transition-colors text-sm"
            >
              Generate Engagement Report
            </button>
          </div>

          {/* Quick Links */}
          <div className="bg-white rounded-xl p-5 shadow-sm">
            <h3 className="font-bold mb-3 text-sm">Quick Actions</h3>
            <div className="space-y-2">
              <Link
                to="/admin/students"
                className="flex items-center gap-2 w-full text-sm text-blue-600 hover:bg-blue-50 px-3 py-2 rounded-lg transition-colors"
              >
                <UserCheck className="w-4 h-4" /> Manage Students
              </Link>
              <Link
                to="/admin/notifications"
                className="flex items-center gap-2 w-full text-sm text-blue-600 hover:bg-blue-50 px-3 py-2 rounded-lg transition-colors"
              >
                <Bell className="w-4 h-4" /> View Notifications
              </Link>
              <Link
                to="/admin/jobs"
                className="flex items-center gap-2 w-full text-sm text-blue-600 hover:bg-blue-50 px-3 py-2 rounded-lg transition-colors"
              >
                <Briefcase className="w-4 h-4" /> Post New Job
              </Link>
            </div>
          </div>
        </div>
      </div>

      {/* MODAL: View Incomplete Profiles */}
      {showIncompleteModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="incomplete-modal-title"
        >
          <div className="bg-white rounded-2xl w-full max-w-4xl max-h-[85vh] flex flex-col shadow-2xl overflow-hidden">
            {/* Modal Header */}
            <div className="px-6 py-4 border-b border-gray-100 flex items-center justify-between bg-gray-50/50">
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-lg bg-amber-100 text-amber-700 flex items-center justify-center">
                  <AlertCircle className="w-5 h-5" />
                </div>
                <div>
                  <h3 id="incomplete-modal-title" className="text-lg font-bold text-gray-900">
                    Students with Incomplete Profiles ({incompleteStudents.length})
                  </h3>
                  <p className="text-xs text-gray-500">
                    Review missing fields and trigger targeted or batch completion reminders.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowIncompleteModal(false)}
                className="p-2 text-gray-400 hover:text-gray-700 hover:bg-gray-100 rounded-lg transition-colors"
                aria-label="Close modal"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Modal Search Bar */}
            <div className="px-6 py-3 border-b border-gray-100 bg-white">
              <div className="relative">
                <Search className="w-4 h-4 text-gray-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  placeholder="Search by student name, register number, department, or email..."
                  value={studentSearchQuery}
                  onChange={(e) => setStudentSearchQuery(e.target.value)}
                  className="w-full pl-9 pr-4 py-2 border border-gray-200 rounded-xl text-sm focus:outline-hidden focus:ring-2 focus:ring-blue-500 focus:border-transparent"
                />
              </div>
            </div>

            {/* Modal Body / Table */}
            <div className="flex-1 overflow-y-auto px-6 py-4">
              {loadingIncomplete ? (
                <div className="py-16 flex flex-col items-center justify-center">
                  <LoadingSpinner size="lg" color="primary" showLabel label="Loading incomplete profiles..." />
                </div>
              ) : filteredStudents.length === 0 ? (
                <div className="py-16 text-center">
                  <div className="w-12 h-12 bg-green-50 text-green-600 rounded-full flex items-center justify-center mx-auto mb-3">
                    <CheckCircle2 className="w-6 h-6" />
                  </div>
                  <h4 className="font-semibold text-gray-800">
                    {studentSearchQuery ? 'No matching students found' : 'All student profiles are complete!'}
                  </h4>
                  <p className="text-xs text-gray-500 mt-1 max-w-sm mx-auto">
                    {studentSearchQuery
                      ? 'Try searching with another keyword or register number.'
                      : 'Every registered student has filled in their mandatory placement profile fields.'}
                  </p>
                </div>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-left border-collapse">
                    <thead>
                      <tr className="border-b border-gray-200 text-xs font-semibold text-gray-500 uppercase tracking-wider">
                        <th className="py-3 px-3">Student</th>
                        <th className="py-3 px-3">Department / Batch</th>
                        <th className="py-3 px-3">Completion</th>
                        <th className="py-3 px-3">Missing Fields</th>
                        <th className="py-3 px-3 text-right">Last Reminded</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-gray-100 text-sm">
                      {filteredStudents.map((student) => (
                        <tr key={student.studentId} className="hover:bg-gray-50/70 transition-colors">
                          <td className="py-3.5 px-3">
                            <p className="font-semibold text-gray-900">{student.fullName || 'Unnamed Student'}</p>
                            <p className="text-xs text-gray-500 font-mono mt-0.5">{student.rollNo || 'No Reg No'}</p>
                            {student.email && (
                              <p className="text-xs text-blue-600 truncate max-w-[200px] mt-0.5">{student.email}</p>
                            )}
                          </td>
                          <td className="py-3.5 px-3">
                            <p className="text-gray-800 font-medium text-xs">{student.department || 'Not Assigned'}</p>
                            <p className="text-xs text-gray-400 mt-0.5">{student.batch || 'Batch N/A'}</p>
                          </td>
                          <td className="py-3.5 px-3">
                            <div className="flex items-center gap-2">
                              <span className="text-xs font-bold text-gray-700 w-8">
                                {student.profileCompletionPercent}%
                              </span>
                              <div className="w-16 bg-gray-200 h-1.5 rounded-full overflow-hidden">
                                <div
                                  className={`h-1.5 rounded-full ${
                                    student.profileCompletionPercent >= 70
                                      ? 'bg-blue-600'
                                      : student.profileCompletionPercent >= 40
                                      ? 'bg-amber-500'
                                      : 'bg-red-500'
                                  }`}
                                  style={{ width: `${student.profileCompletionPercent}%` }}
                                />
                              </div>
                            </div>
                          </td>
                          <td className="py-3.5 px-3">
                            <div className="flex flex-wrap gap-1 max-w-xs">
                              {student.missingFields && student.missingFields.length > 0 ? (
                                student.missingFields.map((field) => (
                                  <span
                                    key={field}
                                    className="inline-block px-2 py-0.5 text-[11px] font-medium bg-red-50 text-red-700 border border-red-200 rounded-md capitalize"
                                  >
                                    {field}
                                  </span>
                                ))
                              ) : (
                                <span className="text-xs text-gray-400 italic">None</span>
                              )}
                            </div>
                          </td>
                          <td className="py-3.5 px-3 text-right text-xs text-gray-500 whitespace-nowrap">
                            {student.lastReminderSentAt ? (
                              <span className="inline-flex items-center gap-1 text-gray-600">
                                <Clock className="w-3 h-3 text-gray-400" />
                                {new Date(student.lastReminderSentAt).toLocaleDateString(undefined, {
                                  month: 'short',
                                  day: 'numeric',
                                })}
                              </span>
                            ) : (
                              <span className="text-gray-400 italic">Never</span>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>

<<<<<<< Updated upstream:src/pages/AdminDashboard.jsx
            {/* Right Side */}
            <div className="space-y-5">
              {/* Job Statistics */}
              <div className="bg-white rounded-xl p-5 shadow-sm">
                <h3 className="font-bold mb-4 flex items-center gap-2 text-sm">
                  <TrendingUp className="w-4 h-4 text-blue-600" /> Job Statistics
                </h3>
                <div className="flex justify-between mb-2">
                  <span className="text-gray-500 text-sm">Total Active Jobs</span>
                  <span className="text-2xl font-bold text-blue-600">{stats.totalJobs}</span>
                </div>
                <div className="w-full bg-gray-200 h-2 rounded mt-3">
                  <div
                    className="bg-blue-600 h-2 rounded transition-all duration-700"
                    style={{ width: `${progress}%` }}
                  />
                </div>
                <div className="flex justify-between mt-3 text-xs">
                  <span className="text-gray-500">Posted This Week</span>
                  <span className="font-semibold">{stats.weeklyPosted} / {WEEKLY_TARGET}</span>
                </div>
              </div>

              {/* Student Engagement */}
              <div className="bg-white rounded-xl p-5 shadow-sm">
                <h3 className="font-bold mb-4 flex items-center gap-2 text-sm">
                  <UserCheck className="w-4 h-4 text-blue-600" /> Student Engagement
                </h3>
                <div className="flex justify-between items-center mb-3">
                  <div className="flex items-center gap-2">
                    <UserCheck className="w-4 h-4 text-blue-500" />
                    <span className="text-gray-500 text-sm">Total Registered</span>
                  </div>
                  <span className="font-bold text-sm">{stats.registeredStudents}</span>
                </div>
                <div className="flex justify-between items-center">
                  <div className="flex items-center gap-2">
                    <Send className="w-4 h-4 text-green-500" />
                    <span className="text-gray-500 text-sm">Applied Today</span>
                  </div>
                  <span className="font-bold text-sm">{stats.appliedToday}</span>
                </div>
                <button className="w-full mt-5 bg-blue-600 hover:bg-blue-700 text-white py-2 rounded-lg font-semibold transition-colors text-sm">
                  Generate Engagement Report
=======
            {/* Modal Footer */}
            <div className="px-6 py-4 border-t border-gray-100 bg-gray-50/50 flex flex-col sm:flex-row items-center justify-between gap-3">
              <span className="text-xs text-gray-500">
                Showing {filteredStudents.length} of {incompleteStudents.length} incomplete profiles
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => setShowIncompleteModal(false)}
                  className="px-4 py-2 text-xs md:text-sm font-semibold text-gray-700 hover:bg-gray-200 rounded-lg transition-colors"
                >
                  Close
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setShowConfirmModal(true);
                  }}
                  disabled={isSendingReminders || incompleteStudents.length === 0}
                  className={`inline-flex items-center gap-1.5 px-4 py-2 text-xs md:text-sm font-semibold text-white rounded-lg transition-colors ${
                    incompleteStudents.length === 0
                      ? 'bg-gray-300 cursor-not-allowed text-gray-500'
                      : 'bg-amber-600 hover:bg-amber-700'
                  }`}
                >
                  <Send className="w-4 h-4" />
                  <span>Send Reminders to All ({incompleteStudents.length})</span>
>>>>>>> Stashed changes:frontend/src/pages/AdminDashboard.jsx
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* CONFIRMATION MODAL: Send Profile Reminders */}
      {showConfirmModal && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs animate-fadeIn"
          role="dialog"
          aria-modal="true"
          aria-labelledby="confirm-modal-title"
        >
          <div className="bg-white rounded-2xl w-full max-w-md p-6 shadow-2xl">
            <div className="w-12 h-12 bg-amber-100 text-amber-600 rounded-2xl flex items-center justify-center mx-auto mb-4">
              <Send className="w-6 h-6" />
            </div>

            <h3 id="confirm-modal-title" className="text-lg font-bold text-gray-900 text-center">
              Send Profile Completion Reminders
            </h3>

            <p className="text-sm text-gray-600 text-center mt-2">
              Are you sure you want to send profile reminders to{' '}
              <strong className="text-gray-900">{reminderStats.incompleteProfiles} student(s)</strong> with incomplete profiles?
            </p>

            <div className="mt-4 p-3.5 bg-amber-50/70 border border-amber-200/60 rounded-xl text-xs text-amber-900 space-y-1.5">
              <p className="font-semibold flex items-center gap-1.5">
                <AlertCircle className="w-3.5 h-3.5 text-amber-600 shrink-0" />
                Delivery Channels:
              </p>
              <ul className="list-disc list-inside space-y-1 pl-1 text-amber-800">
                <li>
                  <strong>In-App Notifications:</strong> Created for each student in their portal feed and notifications bell.
                </li>
                <li>
                  <strong>Email Alerts:</strong> Sent to students with active registered email addresses.
                </li>
              </ul>
            </div>

            <div className="flex items-center justify-end gap-3 mt-6">
              <button
                type="button"
                onClick={() => setShowConfirmModal(false)}
                disabled={isSendingReminders}
                className="px-4 py-2 text-sm font-semibold text-gray-600 hover:bg-gray-100 rounded-xl transition-colors"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleSendReminders}
                disabled={isSendingReminders}
                className="inline-flex items-center gap-2 px-5 py-2.5 text-sm font-semibold text-white bg-amber-600 hover:bg-amber-700 active:scale-[0.98] rounded-xl transition-all shadow-sm"
              >
                {isSendingReminders ? (
                  <>
                    <LoadingSpinner size="sm" color="white" />
                    <span>Sending Reminders...</span>
                  </>
                ) : (
                  <>
                    <Send className="w-4 h-4" />
                    <span>Yes, Send Reminders</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </main>
  );
}
