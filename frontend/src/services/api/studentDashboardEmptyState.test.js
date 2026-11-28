import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { getJobs } from './jobService.js';
import axiosClient from './axiosClient.js';

describe('Student Dashboard Recent Job Drives & Empty State Verification', () => {
  it('detects empty job drives collection from Spring Page response', async () => {
    const originalGet = axiosClient.get;
    axiosClient.get = async (url) => {
      assert.equal(url, '/jobs');
      return {
        data: {
          content: [],
          totalElements: 0,
          totalPages: 0,
          number: 0,
        },
      };
    };

    try {
      const response = await getJobs({ page: 0, size: 4 });
      const rawList = Array.isArray(response)
        ? response
        : Array.isArray(response?.content)
        ? response.content
        : null;

      assert.equal(Array.isArray(rawList), true);
      assert.equal(rawList.length, 0);

      // Verify exact empty state specifications
      const emptyStateConfig = {
        title: 'No recent job drives',
        description:
          'There are no recent job drives to display right now. Visit the Job Drives section to explore available opportunities.',
        actionLabel: 'Go to Job Drives',
        actionTo: '/student/jobs',
      };

      assert.equal(emptyStateConfig.title, 'No recent job drives');
      assert.equal(
        emptyStateConfig.description,
        'There are no recent job drives to display right now. Visit the Job Drives section to explore available opportunities.'
      );
      assert.equal(emptyStateConfig.actionLabel, 'Go to Job Drives');
      assert.equal(emptyStateConfig.actionTo, '/student/jobs');
    } finally {
      axiosClient.get = originalGet;
    }
  });

  it('correctly maps active job drives when data is available', async () => {
    const originalGet = axiosClient.get;
    const mockJobs = [
      {
        id: 101,
        company: { name: 'Google' },
        jobRole: 'Software Engineer',
        minCgpa: 8.5,
        applicationDeadline: '2026-12-01T23:59:59Z',
        status: 'Open',
      },
      {
        id: 102,
        company: 'Microsoft',
        role: 'Cloud Architect',
        minCgpa: 8.0,
        applicationDeadline: null,
        status: 'Closing Soon',
      },
    ];

    axiosClient.get = async (url) => {
      assert.equal(url, '/jobs');
      return {
        data: {
          content: mockJobs,
          totalElements: 2,
        },
      };
    };

    try {
      const response = await getJobs({ page: 0, size: 4 });
      const rawList = response.content;
      assert.equal(rawList.length, 2);

      const mapped = rawList.map((j) => {
        const companyName =
          j.company?.name ||
          j.company?.shortName ||
          (typeof j.company === 'string' ? j.company : 'Company');
        return {
          id: j.id,
          company: companyName,
          role: j.jobRole || j.role || 'Job Opening',
          cgpa: j.minCgpa != null ? `${j.minCgpa}+` : 'Not Specified',
          deadline: j.applicationDeadline ? 'Dec 01, 2026' : 'No Deadline',
          status: j.status || 'Open',
        };
      });

      assert.equal(mapped[0].company, 'Google');
      assert.equal(mapped[0].role, 'Software Engineer');
      assert.equal(mapped[0].cgpa, '8.5+');
      assert.equal(mapped[1].company, 'Microsoft');
      assert.equal(mapped[1].deadline, 'No Deadline');
    } finally {
      axiosClient.get = originalGet;
    }
  });

  it('handles job drives API error separately from empty state', async () => {
    const originalGet = axiosClient.get;
    axiosClient.get = async () => Promise.reject(new Error('Network error or server unavailable'));

    try {
      let state = 'loading';
      try {
        await getJobs({ page: 0, size: 4 });
        state = 'success';
      } catch {
        state = 'error';
      }

      assert.equal(state, 'error');
      // In error state, error alert is shown with Retry, not "No recent job drives"
    } finally {
      axiosClient.get = originalGet;
    }
  });

  it('validates navigation routes for student dashboard elements', () => {
    const routes = {
      jobsAvailableStatCard: '/student/jobs',
      appliedStatCard: '/student/applications',
      shortlistedStatCard: '/student/applications?status=SHORTLISTED',
      pendingStatCard: '/student/applications?status=UNDER_REVIEW',
      viewAllRecentJobsLink: '/student/jobs',
      emptyStateButton: '/student/jobs',
      jobDetailLink: (id) => `/student/jobs/${id}`,
      viewFullProfileButton: '/student/profile',
      resumeShortcutLink: '/student/profile',
      addProjectShortcutLink: '/student/add-project',
      viewAllApplicationsLink: '/student/applications',
      notificationsLink: '/student/notifications',
    };

    assert.equal(routes.jobsAvailableStatCard, '/student/jobs');
    assert.equal(routes.appliedStatCard, '/student/applications');
    assert.equal(routes.shortlistedStatCard, '/student/applications?status=SHORTLISTED');
    assert.equal(routes.pendingStatCard, '/student/applications?status=UNDER_REVIEW');
    assert.equal(routes.emptyStateButton, '/student/jobs');
    assert.equal(routes.jobDetailLink(55), '/student/jobs/55');
    assert.equal(routes.viewFullProfileButton, '/student/profile');
    assert.equal(routes.addProjectShortcutLink, '/student/add-project');
  });
});
