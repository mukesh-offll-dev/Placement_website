import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';
import axiosClient from './axiosClient.js';
import {
  getAllStudents,
  getProfileReminderStats,
  getIncompleteStudents,
  sendProfileRemindersDetailed,
  sendStudentPasswordResetEmail,
  sendUserPasswordResetEmail,
} from './adminService.js';

const originalGet = axiosClient.get;
const originalPost = axiosClient.post;

afterEach(() => {
  axiosClient.get = originalGet;
  axiosClient.post = originalPost;
});

test('getAllStudents collects every page from the admin students endpoint', async () => {
  const requestedPages = [];
  const pages = [
    { content: [{ id: 1 }], totalPages: 2 },
    { content: [{ id: 2 }], totalPages: 2 },
  ];

  axiosClient.get = async (url, config) => {
    assert.equal(url, '/admin/students');
    requestedPages.push(config.params);
    return { data: pages[config.params.page] };
  };

  assert.deepEqual(await getAllStudents(), [{ id: 1 }, { id: 2 }]);
  assert.deepEqual(requestedPages, [
    { page: 0, size: 100 },
    { page: 1, size: 100 },
  ]);
});

test('getAllStudents rejects an unexpected paginated response', async () => {
  axiosClient.get = async () => ({ data: { results: [] } });

  await assert.rejects(getAllStudents(), /unexpected format/);
});

test('getProfileReminderStats fetches statistics from correct endpoint', async () => {
  const mockStats = {
    totalStudents: 100,
    completedProfiles: 75,
    incompleteProfiles: 25,
    completionRate: 75.0,
  };
  axiosClient.get = async (url) => {
    assert.equal(url, '/admin/profile-reminders/statistics');
    return { data: mockStats };
  };

  const result = await getProfileReminderStats();
  assert.deepEqual(result, mockStats);
});

test('getIncompleteStudents fetches student list from correct endpoint', async () => {
  const mockStudents = [
    {
      studentId: 1,
      fullName: 'Alice',
      rollNo: '830123104001',
      profileCompletionPercent: 71,
      missingFields: ['resume', 'phone number'],
    },
  ];
  axiosClient.get = async (url) => {
    assert.equal(url, '/admin/profile-reminders/incomplete-students');
    return { data: mockStudents };
  };

  const result = await getIncompleteStudents();
  assert.deepEqual(result, mockStudents);
});

test('sendProfileRemindersDetailed posts payload and returns delivery summary', async () => {
  const mockResult = {
    remindedCount: 5,
    notificationsCreated: 5,
    emailsSent: 4,
    emailsFailed: 0,
    skippedCount: 1,
    message: 'Sent reminders to 5 student(s).',
  };
  let postedUrl = '';
  let postedPayload = null;

  axiosClient.post = async (url, payload) => {
    postedUrl = url;
    postedPayload = payload;
    return { data: mockResult };
  };

  const result = await sendProfileRemindersDetailed([1, 2, 3]);
  assert.equal(postedUrl, '/admin/profile-reminders/send');
  assert.deepEqual(postedPayload, { studentIds: [1, 2, 3] });
  assert.deepEqual(result, mockResult);

  // Calling without studentIds sends empty object
  await sendProfileRemindersDetailed();
  assert.deepEqual(postedPayload, {});
});

test('sendStudentPasswordResetEmail posts to /admin/students/{id}/send-password-reset', async () => {
  let postedUrl = '';
  axiosClient.post = async (url) => {
    postedUrl = url;
    return { data: { success: true, message: 'Password reset email sent' } };
  };

  const res = await sendStudentPasswordResetEmail(42);
  assert.equal(postedUrl, '/admin/students/42/send-password-reset');
  assert.equal(res.success, true);
});

test('sendUserPasswordResetEmail posts to /admin/users/{userId}/send-password-reset', async () => {
  let postedUrl = '';
  axiosClient.post = async (url) => {
    postedUrl = url;
    return { data: { success: true, message: 'Password reset email sent' } };
  };

  const res = await sendUserPasswordResetEmail(99);
  assert.equal(postedUrl, '/admin/users/99/send-password-reset');
  assert.equal(res.success, true);
});
