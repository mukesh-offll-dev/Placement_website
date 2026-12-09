import { useState, useEffect, useCallback } from 'react';
import useLiveRefresh from '../hooks/useLiveRefresh';
import { Link, useSearchParams } from 'react-router-dom';
import { TrendingUp, Briefcase, FileText, Plus } from 'lucide-react';
import EmptyState from '../components/EmptyState';
import { StatCardSkeleton, ListRowSkeleton } from '../components/Skeleton';
import { getDashboardStats } from '../services/api/adminService';

const formatDate = (value) => {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
};

const formatNumber = (value) => (typeof value === 'number' ? value.toLocaleString('en-IN') : '0');

const statusLabel = (status) =>
  status ? String(status).replace(/_/g, ' ').toLowerCase().replace(/\b\w/g, (c) => c.toUpperCase()) : '—';

const APPLICATION_STATUS_STYLES = {
  SELECTED: 'bg-green-100 text-green-700',
  REJECTED: 'bg-red-100 text-red-600',
  WITHDRAWN: 'bg-gray-100 text-gray-600',
  SHORTLISTED: 'bg-blue-100 text-blue-700',
  INTERVIEW: 'bg-purple-100 text-purple-700',
};

const TABS = [
  { value: 'jobs', label: 'Jobs', icon: Briefcase },
  { value: 'applications', label: 'Applications', icon: FileText },
];

export default function AdminDashboard() {
  const [stats, setStats] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // The tab lives in ?tab= so refresh, Back and shared links keep it.
  const [searchParams, setSearchParams] = useSearchParams();
  const tab = searchParams.get('tab') === 'applications' ? 'applications' : 'jobs';
  const selectTab = (value) => setSearchParams(value === 'jobs' ? {} : { tab: value }, { replace: true });

  const loadStats = useCallback(async ({ quiet = false } = {}) => {
    if (!quiet) {
      setLoading(true);
      setError('');
    }
    try {
      const data = await getDashboardStats();
      setStats(data || {});
    } catch (err) {
      if (!quiet) setError(err?.message || 'Could not load dashboard statistics.');
    } finally {
      if (!quiet) setLoading(false);
    }
  }, []);
  useLiveRefresh(['applications', 'jobs', 'placements', 'verifications'], () => loadStats({ quiet: true }));

  useEffect(() => {
    const first = setTimeout(loadStats, 0);
    return () => clearTimeout(first);
  }, [loadStats]);

  const recentJobs = Array.isArray(stats?.recentJobs) ? stats.recentJobs : [];
  const recentApplications = Array.isArray(stats?.recentApplications) ? stats.recentApplications : [];
  const departmentStats = Array.isArray(stats?.departmentStats) ? stats.departmentStats : [];
  const placementPct = typeof stats?.placementPercentage === 'number' ? stats.placementPercentage : 0;
  const tabCounts = { jobs: recentJobs.length, applications: recentApplications.length };

  return (
    <main className="flex-1 px-4 md:px-8 py-6 overflow-x-hidden">
      <h2 className="text-2xl md:text-3xl font-bold mb-5">Dashboard</h2>

      {loading ? (
        <>
          <StatCardSkeleton count={4} className="mb-8" />
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            <div className="lg:col-span-2">
              <ListRowSkeleton count={5} />
            </div>
            <ListRowSkeleton count={3} />
          </div>
        </>
      ) : error ? (
        <EmptyState
          type="error"
          title="Could not load the dashboard"
          description={error}
          action={{ label: 'Try again', onClick: loadStats }}
        />
      ) : (
        <>
          {/* Summary Cards */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-6">
            <div className="bg-white rounded-xl p-4 shadow-sm">
              <p className="text-xs text-gray-500 mb-1">Active Jobs</p>
              <p className="text-2xl font-bold text-blue-600">{formatNumber(stats.totalActiveJobs)}</p>
              <p className="text-xs text-gray-400 mt-1">{formatNumber(stats.totalJobs)} in total</p>
            </div>
            <div className="bg-white rounded-xl p-4 shadow-sm">
              <p className="text-xs text-gray-500 mb-1">Applications</p>
              <p className="text-2xl font-bold text-gray-900">{formatNumber(stats.totalApplications)}</p>
              <p className="text-xs text-gray-400 mt-1">{formatNumber(stats.applicationsToday)} today</p>
            </div>
            <div className="bg-white rounded-xl p-4 shadow-sm">
              <p className="text-xs text-gray-500 mb-1">Students</p>
              <p className="text-2xl font-bold text-gray-900">{formatNumber(stats.totalStudents)}</p>
              <p className="text-xs text-gray-400 mt-1">{formatNumber(stats.totalPlaced)} placed</p>
            </div>
            <div className="bg-white rounded-xl p-4 shadow-sm">
              <p className="text-xs text-gray-500 mb-1">Selected</p>
              <p className="text-2xl font-bold text-green-600">{formatNumber(stats.selectedStudents)}</p>
              <p className="text-xs text-gray-400 mt-1">{formatNumber(stats.totalCompanies)} companies</p>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
            <div className="lg:col-span-2">
              <div role="tablist" aria-label="Dashboard sections" className="flex gap-1 border-b border-gray-200 mb-4">
                {TABS.map(({ value, label, icon: Icon }) => {
                  const active = tab === value;
                  return (
                    <button
                      key={value}
                      type="button"
                      role="tab"
                      id={`tab-${value}`}
                      aria-selected={active}
                      aria-controls={`panel-${value}`}
                      onClick={() => selectTab(value)}
                      className={`px-4 py-2.5 text-sm font-semibold border-b-2 -mb-px flex items-center gap-2 transition-colors ${
                        active ? 'border-blue-600 text-blue-700' : 'border-transparent text-gray-500 hover:text-gray-800'
                      }`}
                    >
                      <Icon className="w-4 h-4" /> {label}
                      <span className={`text-[11px] px-1.5 py-0.5 rounded-full ${active ? 'bg-blue-100 text-blue-700' : 'bg-gray-100 text-gray-600'}`}>
                        {tabCounts[value]}
                      </span>
                    </button>
                  );
                })}
              </div>

              {tab === 'jobs' && (
                <section id="panel-jobs" role="tabpanel" aria-labelledby="tab-jobs">
                  <div className="flex items-center justify-between mb-3">
                    <h3 className="text-lg font-bold">Recent jobs</h3>
                    <div className="flex items-center gap-3">
                      <Link to="/admin/jobs" className="text-sm text-blue-600 hover:underline">
                        View all →
                      </Link>
                      <Link
                        to="/admin/jobs/new"
                        className="inline-flex items-center gap-1 bg-blue-600 text-white text-xs font-semibold px-3 py-1.5 rounded-lg hover:bg-blue-700"
                      >
                        <Plus className="w-3.5 h-3.5" /> Post job
                      </Link>
                    </div>
                  </div>

                  {recentJobs.length === 0 ? (
                    <EmptyState
                      type="empty"
                      icon={Briefcase}
                      title="No active jobs"
                      description="No recruitment drives are open right now."
                      action={{ label: 'Post New Job', to: '/admin/jobs/new', icon: Briefcase }}
                    />
                  ) : (
                    <div className="space-y-3">
                      {recentJobs.map((job) => {
                        const company = job.company || 'Company';
                        return (
                          <Link
                            key={job.id}
                            to={`/admin/jobs/${job.id}/edit`}
                            className="bg-white rounded-xl p-4 flex flex-col sm:flex-row sm:justify-between sm:items-center gap-3 shadow-sm hover:shadow-md transition-shadow"
                          >
                            <div className="flex gap-3 items-center">
                              <div className="w-12 h-12 bg-blue-100 rounded-lg flex items-center justify-center font-bold text-blue-700 text-sm shrink-0">
                                {company.slice(0, 2).toUpperCase()}
                              </div>
                              <div>
                                <p className="font-semibold text-sm">{company}</p>
                                <p className="text-gray-500 text-xs">
                                  {job.title || job.role || 'Role not set'}
                                  {job.cgpa ? <> &nbsp;|&nbsp; Min CGPA: {job.cgpa}</> : null}
                                </p>
                                <p className="text-gray-400 text-xs">Deadline: {formatDate(job.deadline)}</p>
                              </div>
                            </div>
                            <div className="text-left sm:text-right">
                              <span className="bg-green-100 text-green-600 px-3 py-1 rounded-full text-xs">
                                ● {statusLabel(job.status)}
                              </span>
                              <p className="text-gray-400 text-xs mt-1">Posted {formatDate(job.createdAt)}</p>
                            </div>
                          </Link>
                        );
                      })}
                    </div>
                  )}
                </section>
              )}

              {tab === 'applications' && (
                <section id="panel-applications" role="tabpanel" aria-labelledby="tab-applications">
                  <div className="flex items-center justify-between mb-3">
                    <h3 className="text-lg font-bold">Recent applications</h3>
                    <Link to="/admin/applications" className="text-sm text-blue-600 hover:underline">
                      View all →
                    </Link>
                  </div>
                  {recentApplications.length === 0 ? (
                    <EmptyState
                      type="empty"
                      icon={FileText}
                      compact
                      title="No applications yet"
                      description="Applications will appear here as students apply to drives."
                    />
                  ) : (
                    <div className="bg-white rounded-xl shadow-sm divide-y divide-gray-100">
                      {recentApplications.map((app) => (
                        <div key={app.id} className="p-4 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2">
                          <div className="min-w-0">
                            <p className="font-semibold text-sm truncate">
                              {app.studentName || 'Student'}
                              {app.studentRollNo ? <span className="text-gray-400 font-normal"> · {app.studentRollNo}</span> : null}
                            </p>
                            <p className="text-gray-500 text-xs truncate">
                              {app.jobTitle || 'Job'} at {app.company || 'Company'}
                              {app.studentDepartment ? ` · ${app.studentDepartment}` : ''}
                            </p>
                          </div>
                          <div className="flex items-center gap-3 shrink-0">
                            <span
                              className={`px-2.5 py-0.5 rounded-full text-xs font-semibold ${
                                APPLICATION_STATUS_STYLES[app.status] || 'bg-yellow-100 text-yellow-800'
                              }`}
                            >
                              {statusLabel(app.status)}
                            </span>
                            <span className="text-gray-400 text-xs">{formatDate(app.appliedAt)}</span>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </section>
              )}
            </div>

            {/* Right side: placement progress only */}
            <div className="space-y-5">
              <div className="bg-white rounded-xl p-5 shadow-sm">
                <h3 className="font-bold mb-4 flex items-center gap-2 text-sm">
                  <TrendingUp className="w-4 h-4 text-blue-600" /> Placement Overview
                </h3>
                <div className="flex justify-between mb-2">
                  <span className="text-gray-500 text-sm">Placement Rate</span>
                  <span className="text-2xl font-bold text-blue-600">{placementPct.toFixed(1)}%</span>
                </div>
                <div className="w-full bg-gray-200 h-2 rounded mt-3">
                  <div
                    className="bg-blue-600 h-2 rounded transition-all duration-700"
                    style={{ width: `${Math.min(Math.max(placementPct, 0), 100)}%` }}
                  />
                </div>
                <div className="flex justify-between mt-3 text-xs">
                  <span className="text-gray-500">Placed / Not placed</span>
                  <span className="font-semibold">
                    {formatNumber(stats.totalPlaced)} / {formatNumber(stats.totalUnplaced)}
                  </span>
                </div>
              </div>

              <div className="bg-white rounded-xl p-5 shadow-sm">
                <h3 className="font-bold mb-3 text-sm">Department Placement</h3>
                {departmentStats.length === 0 ? (
                  <p className="text-xs text-gray-400">No department data yet.</p>
                ) : (
                  <div className="space-y-3">
                    {departmentStats.map((dept) => {
                      const rate = typeof dept.placementRate === 'number' ? dept.placementRate : 0;
                      return (
                        <div key={dept.department}>
                          <div className="flex justify-between text-xs mb-1">
                            <span className="text-gray-600 font-medium truncate pr-2">{dept.department}</span>
                            <span className="text-gray-500 shrink-0">
                              {formatNumber(dept.placedStudents)}/{formatNumber(dept.totalStudents)} · {rate.toFixed(0)}%
                            </span>
                          </div>
                          <div className="w-full bg-gray-200 h-1.5 rounded">
                            <div
                              className="bg-blue-600 h-1.5 rounded"
                              style={{ width: `${Math.min(Math.max(rate, 0), 100)}%` }}
                            />
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>
            </div>
          </div>
        </>
      )}
    </main>
  );
}
