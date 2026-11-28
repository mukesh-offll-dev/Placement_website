import { createElement, useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Briefcase,
  CheckCircle,
  Clock,
  ChevronRight,
  TrendingUp,
  Loader2,
  FileText,
  AlertCircle,
  Plus,
} from 'lucide-react';
import { getUser } from '../services/authService';
import studentService, { getStudentDashboard, getProfile } from '../services/api/studentService.js';
import { jobService } from '../services/api';
import EmptyState from '../components/EmptyState';

const appStatusStyle = {
  APPLIED: 'bg-blue-100 text-blue-700',
  UNDER_REVIEW: 'bg-yellow-100 text-yellow-700',
  SHORTLISTED: 'bg-green-100 text-green-700',
  REJECTED: 'bg-red-100 text-red-700',
  SELECTED: 'bg-blue-100 text-blue-700',
  WITHDRAWN: 'bg-gray-100 text-gray-700',
};

const appStatusLabel = {
  APPLIED: 'Applied',
  UNDER_REVIEW: 'Under Review',
  SHORTLISTED: 'Shortlisted',
  REJECTED: 'Rejected',
  SELECTED: 'Selected',
  WITHDRAWN: 'Withdrawn',
};

const formatAppliedDate = (value) => {
  if (typeof value !== 'string' || !value.trim()) {
    return 'Date unavailable';
  }

  const date = new Date(value);
  return Number.isNaN(date.getTime())
    ? 'Date unavailable'
    : date.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
};

const getApplicationStatus = (status) => {
  if (typeof status !== 'string' || !status.trim()) {
    return 'Status unavailable';
  }

  return (
    appStatusLabel[status] ||
    status.toLowerCase().replaceAll('_', ' ').replace(/\b\w/g, (letter) => letter.toUpperCase())
  );
};

const getApplicationStatusStyle = (status) =>
  (typeof status === 'string' && appStatusStyle[status]) || 'bg-gray-100 text-gray-700';

export default function StudentDashboard() {
  const currentUser = getUser();

  // Applications state
  const [applications, setApplications] = useState([]);
  const [applicationsState, setApplicationsState] = useState('loading'); // 'loading' | 'success' | 'error'
  const applicationsRequest = useRef(null);

  // Dashboard general state (stats & profile)
  const [stats, setStats] = useState(null);
  const [profile, setProfile] = useState(null);
  const [loadingInitial, setLoadingInitial] = useState(true);

  // Recent Job Drives state
  const [jobs, setJobs] = useState([]);
  const [jobsState, setJobsState] = useState('loading'); // 'loading' | 'success' | 'empty' | 'error'

  const loadApplications = useCallback(async () => {
    applicationsRequest.current?.abort();
    const controller = new AbortController();
    applicationsRequest.current = controller;
    setApplicationsState('loading');

    try {
      const result = await studentService.getMyApplications({ signal: controller.signal });
      if (applicationsRequest.current === controller) {
        setApplications(Array.isArray(result) ? result : []);
        setApplicationsState('success');
      }
    } catch {
      if (applicationsRequest.current === controller && !controller.signal.aborted) {
        setApplicationsState('error');
      }
    } finally {
      if (applicationsRequest.current === controller) {
        applicationsRequest.current = null;
      }
    }
  }, []);

  const loadDashboardData = useCallback(async () => {
    setJobsState('loading');
    try {
      const [dashData, profData, jobsData] = await Promise.allSettled([
        getStudentDashboard(),
        getProfile(),
        jobService.getJobs({ page: 0, size: 4 }),
      ]);

      if (dashData.status === 'fulfilled') {
        setStats(dashData.value);
      }
      if (profData.status === 'fulfilled') {
        setProfile(profData.value);
      }

      if (jobsData.status === 'fulfilled') {
        const rawPayload = jobsData.value;
        const rawList = Array.isArray(rawPayload)
          ? rawPayload
          : Array.isArray(rawPayload?.content)
          ? rawPayload.content
          : Array.isArray(rawPayload?.data?.content)
          ? rawPayload.data.content
          : Array.isArray(rawPayload?.data)
          ? rawPayload.data
          : null;

        if (rawList && rawList.length > 0) {
          const mappedJobs = rawList.map((j) => {
            const companyName =
              j.company?.name ||
              j.company?.shortName ||
              (typeof j.company === 'string' ? j.company : 'Company');
            return {
              id: j.id,
              company: companyName,
              role: j.jobRole || j.role || 'Job Opening',
              cgpa: j.minCgpa != null ? `${j.minCgpa}+` : 'Not Specified',
              deadline: j.applicationDeadline
                ? new Date(j.applicationDeadline).toLocaleDateString('en-US', {
                    month: 'short',
                    day: '2-digit',
                    year: 'numeric',
                  })
                : 'No Deadline',
              status: j.status || 'Open',
            };
          });
          setJobs(mappedJobs);
          setJobsState('success');
        } else if (rawList && rawList.length === 0) {
          setJobs([]);
          setJobsState('empty');
        } else {
          // If response format is unrecognized or null
          setJobs([]);
          setJobsState('empty');
        }
      } else {
        setJobs([]);
        setJobsState('error');
      }
    } catch {
      setJobs([]);
      setJobsState('error');
    } finally {
      setLoadingInitial(false);
    }
  }, []);

  useEffect(() => {
    loadApplications();
    loadDashboardData();
    return () => {
      applicationsRequest.current?.abort();
    };
  }, [loadApplications, loadDashboardData]);

  const applicationStats = [
    {
      label: 'Applied',
      value: applications.length,
      icon: CheckCircle,
      color: 'text-green-600',
      bg: 'bg-green-50',
      to: '/student/applications',
    },
    {
      label: 'Shortlisted',
      value: applications.filter((application) => application.status === 'SHORTLISTED').length,
      icon: TrendingUp,
      color: 'text-purple-600',
      bg: 'bg-purple-50',
      to: '/student/applications?status=SHORTLISTED',
    },
    {
      label: 'Pending',
      value: applications.filter(
        (application) =>
          application.status === 'APPLIED' || application.status === 'UNDER_REVIEW'
      ).length,
      icon: Clock,
      color: 'text-yellow-600',
      bg: 'bg-yellow-50',
      to: '/student/applications?status=UNDER_REVIEW',
    },
  ];

  const applicationStatValue = (value) =>
    applicationsState === 'success' ? value : applicationsState === 'loading' ? '...' : '—';

  const recentApplications = applications.slice(0, 2);

  if (loadingInitial) {
    return (
      <main className="flex-1 px-4 md:px-8 py-12 flex flex-col items-center justify-center min-h-[60vh]">
        <Loader2 className="w-8 h-8 text-blue-600 animate-spin mb-3" />
        <p className="text-gray-500 text-sm">Loading your dashboard...</p>
      </main>
    );
  }

  const studentName = profile?.fullName || currentUser?.fullName || stats?.studentName || 'Student';
  const activeJobsCount = stats?.activeJobsCount ?? jobs.length;
  const completionPercent = profile?.profileCompletionPercent ?? 0;

  return (
    <main className="flex-1 px-3.5 sm:px-6 md:px-8 py-4 sm:py-6 overflow-x-hidden">
      {/* Welcome Header */}
      <div className="mb-5 sm:mb-6">
        <h2 className="text-xl sm:text-2xl font-bold text-gray-900 tracking-tight break-words">
          Welcome back, {studentName}! 👋
        </h2>
        <p className="text-gray-500 text-xs sm:text-sm mt-0.5 sm:mt-1">
          Here&apos;s your placement activity summary.
        </p>
      </div>

      {/* Stats Cards (Fully clickable, responsive, keyboard-navigable) */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3 sm:gap-4 mb-5 sm:mb-6">
        {[
          {
            label: 'Jobs Available',
            value: activeJobsCount,
            icon: Briefcase,
            color: 'text-blue-600',
            bg: 'bg-blue-50',
            to: '/student/jobs',
          },
          ...applicationStats,
        ].map(({ label, value, icon: StatIcon, color, bg, to }) => (
          <Link
            key={label}
            to={to}
            className="bg-white rounded-xl p-3.5 sm:p-4 shadow-xs border border-gray-100 hover:border-blue-200 hover:shadow-sm transition-all duration-150 group block focus:outline-none focus:ring-2 focus:ring-blue-500/40"
          >
            <div
              className={`${bg} w-8 h-8 sm:w-9 sm:h-9 rounded-lg flex items-center justify-center mb-2.5 sm:mb-3 transition-transform duration-150 group-hover:scale-105`}
            >
              {createElement(StatIcon, { className: `w-4 h-4 sm:w-5 sm:h-5 ${color}` })}
            </div>
            <p className="text-xl sm:text-2xl font-bold text-gray-900 group-hover:text-blue-600 transition-colors">
              {label === 'Jobs Available' ? value : applicationStatValue(value)}
            </p>
            <p className="text-gray-500 text-xs mt-0.5 truncate">{label}</p>
          </Link>
        ))}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5 sm:gap-6">
        {/* Left Column: Recent Job Listings */}
        <div className="lg:col-span-2">
          <div className="flex justify-between items-center mb-3 sm:mb-4">
            <h3 className="font-bold text-base sm:text-lg text-gray-900">Recent Job Drives</h3>
            <Link
              to="/student/jobs"
              className="text-blue-600 text-xs sm:text-sm hover:underline flex items-center gap-1 font-medium"
            >
              View all <ChevronRight className="w-3.5 h-3.5 sm:w-4 sm:h-4" />
            </Link>
          </div>

          {/* 1. Loading State */}
          {jobsState === 'loading' && (
            <div className="space-y-3" role="status" aria-label="Loading recent job drives">
              {[1, 2, 3].map((n) => (
                <div
                  key={n}
                  className="bg-white rounded-xl p-4 shadow-xs border border-gray-100 animate-pulse flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3"
                >
                  <div className="flex gap-3 items-center min-w-0">
                    <div className="w-10 h-10 sm:w-11 sm:h-11 bg-gray-200 rounded-lg shrink-0" />
                    <div className="space-y-1.5 min-w-0">
                      <div className="h-4 w-28 bg-gray-200 rounded" />
                      <div className="h-3 w-40 bg-gray-100 rounded" />
                    </div>
                  </div>
                  <div className="h-8 w-20 bg-gray-100 rounded-lg shrink-0" />
                </div>
              ))}
            </div>
          )}

          {/* 2. Error State */}
          {jobsState === 'error' && (
            <EmptyState
              type="error"
              icon={AlertCircle}
              title="Failed to load recent job drives"
              description="We encountered an issue fetching the latest job drives. Please try again."
              action={{
                label: 'Retry',
                onClick: loadDashboardData,
              }}
              secondaryAction={{
                label: 'Go to Job Drives',
                to: '/student/jobs',
              }}
            />
          )}

          {/* 3. Empty State (Strictly required heading, description, and button) */}
          {jobsState === 'empty' && (
            <EmptyState
              type="empty"
              icon={Briefcase}
              title="No recent job drives"
              description="There are no recent job drives to display right now. Visit the Job Drives section to explore available opportunities."
              action={{
                label: 'Go to Job Drives',
                to: '/student/jobs',
                icon: Briefcase,
              }}
            />
          )}

          {/* 4. Data Available State */}
          {jobsState === 'success' && jobs.length > 0 && (
            <div className="space-y-3">
              {jobs.map((job) => (
                <div
                  key={job.id}
                  className="bg-white rounded-xl p-4 shadow-xs border border-gray-100 hover:border-gray-200 hover:shadow-xs transition-all flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3"
                >
                  <Link
                    to={`/student/jobs/${job.id}`}
                    className="flex gap-3 items-start sm:items-center min-w-0 group"
                  >
                    <div className="w-10 h-10 sm:w-11 sm:h-11 bg-blue-100 rounded-lg flex items-center justify-center font-bold text-blue-700 text-xs sm:text-sm shrink-0 group-hover:bg-blue-200 transition-colors">
                      {job.company.slice(0, 2).toUpperCase()}
                    </div>
                    <div className="min-w-0">
                      <p className="font-semibold text-sm text-gray-900 group-hover:text-blue-600 transition-colors truncate">
                        {job.company}
                      </p>
                      <p className="text-gray-500 text-xs truncate mt-0.5">
                        {job.role} &nbsp;|&nbsp; CGPA: {job.cgpa}
                      </p>
                      <p className="text-gray-400 text-[11px] sm:text-xs mt-0.5">
                        Deadline: {job.deadline}
                      </p>
                    </div>
                  </Link>

                  <div className="flex items-center justify-between sm:justify-end gap-2.5 sm:gap-3 pt-2.5 sm:pt-0 border-t sm:border-t-0 border-gray-100/70">
                    <span
                      className={`text-[11px] sm:text-xs px-2.5 py-1 rounded-full font-medium shrink-0 ${
                        job.status === 'Closing Soon'
                          ? 'bg-red-100 text-red-600'
                          : 'bg-green-100 text-green-600'
                      }`}
                    >
                      {job.status}
                    </span>
                    <Link
                      to={`/student/jobs/${job.id}`}
                      className="inline-flex items-center justify-center bg-blue-600 text-white text-xs px-3.5 py-1.5 rounded-lg hover:bg-blue-700 transition font-semibold shrink-0 min-h-[30px]"
                    >
                      Apply
                    </Link>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Right Column: Sidebar Cards */}
        <div className="space-y-4 sm:space-y-5">
          {/* Profile Summary Card */}
          <div className="bg-white rounded-xl p-5 shadow-xs border border-gray-100 text-center">
            <div className="w-16 h-16 bg-blue-600 rounded-full flex items-center justify-center text-white text-2xl font-bold mx-auto mb-3 shadow-md">
              {studentName[0]}
            </div>
            <p className="font-bold text-gray-900 truncate">{studentName}</p>
            <p className="text-gray-500 text-xs mt-0.5 truncate">
              {profile?.degree || 'B.E Engineering'} &nbsp;·&nbsp; Sem {profile?.semester || 7}
            </p>
            {profile?.cgpa && (
              <p className="text-blue-600 text-sm font-semibold mt-1">CGPA: {profile.cgpa}</p>
            )}

            <div className="w-full bg-gray-100 h-1.5 rounded-full mt-3 mb-1 overflow-hidden">
              <div
                className="bg-blue-600 h-1.5 rounded-full transition-all duration-300"
                style={{ width: `${Math.min(100, Math.max(0, completionPercent))}%` }}
              />
            </div>
            <p className="text-xs text-gray-400">Profile: {completionPercent}% complete</p>

            <Link
              to="/student/profile"
              className="mt-3 w-full block text-center text-sm font-medium text-blue-600 border border-blue-200 py-2 rounded-xl hover:bg-blue-50 transition min-h-[38px] flex items-center justify-center"
            >
              View Full Profile
            </Link>

            {/* Quick links to Resume and Projects */}
            <div className="grid grid-cols-2 gap-2 mt-3 pt-3 border-t border-gray-100 text-xs">
              <Link
                to="/student/profile"
                className="flex items-center justify-center gap-1.5 py-1.5 px-2 bg-gray-50 hover:bg-blue-50 text-gray-700 hover:text-blue-700 rounded-lg font-medium transition-colors"
              >
                <FileText className="w-3.5 h-3.5 text-gray-400" />
                <span>Resume</span>
              </Link>
              <Link
                to="/student/add-project"
                className="flex items-center justify-center gap-1.5 py-1.5 px-2 bg-gray-50 hover:bg-blue-50 text-gray-700 hover:text-blue-700 rounded-lg font-medium transition-colors"
              >
                <Plus className="w-3.5 h-3.5 text-gray-400" />
                <span>Add Project</span>
              </Link>
            </div>
          </div>

          {/* My Applications Card */}
          <div className="bg-white rounded-xl p-5 shadow-xs border border-gray-100">
            <div className="flex justify-between items-center mb-3">
              <h3 className="font-semibold text-sm text-gray-900">My Applications</h3>
              <Link
                to="/student/applications"
                className="text-xs text-blue-600 hover:underline font-medium"
              >
                View all →
              </Link>
            </div>

            {applicationsState === 'loading' ? (
              <div className="space-y-3 animate-pulse" role="status" aria-label="Loading applications">
                <div className="h-10 bg-gray-100 rounded-lg" />
                <div className="h-10 bg-gray-100 rounded-lg" />
              </div>
            ) : applicationsState === 'error' ? (
              <EmptyState
                type="error"
                title="Unable to load"
                description="Failed to fetch applications."
                action={{
                  label: 'Retry',
                  onClick: loadApplications,
                }}
                compact
              />
            ) : applications.length === 0 ? (
              <EmptyState
                type="empty"
                icon={FileText}
                title="No applications yet"
                description="You haven't applied to any drives."
                action={{
                  label: 'Explore Jobs',
                  to: '/student/jobs',
                }}
                compact
              />
            ) : (
              <div className="space-y-3">
                {recentApplications.map((application) => (
                  <Link
                    key={application.id}
                    to="/student/applications"
                    className="block border-b pb-3 last:border-0 last:pb-0 hover:bg-gray-50/80 -mx-2 px-2 py-1.5 rounded-lg transition-colors group"
                  >
                    <p className="font-medium text-sm text-gray-900 group-hover:text-blue-600 transition-colors truncate">
                      {application.job?.company?.name || 'Company unavailable'}
                    </p>
                    <p className="text-gray-500 text-xs truncate">
                      {application.job?.jobRole || 'Role unavailable'}
                    </p>
                    <div className="flex justify-between items-center mt-1 gap-2">
                      <span className="text-gray-400 text-xs">
                        {formatAppliedDate(application.appliedOn)}
                      </span>
                      <span
                        className={`text-xs px-2 py-0.5 rounded-full font-medium ${getApplicationStatusStyle(
                          application.status
                        )}`}
                      >
                        {getApplicationStatus(application.status)}
                      </span>
                    </div>
                  </Link>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </main>
  );
}
