import { describe, it } from 'node:test';
import assert from 'node:assert/strict';

import { buildOfficerPayload, validateEmailChange, validateOfficerForm } from './officerValidation.js';

describe('Officer form', () => {
  it('requires a name and a valid email', () => {
    const errors = validateOfficerForm({ fullName: ' ', email: 'nope', designation: '', password: '' });
    assert.ok(errors.fullName);
    assert.ok(errors.email);
    assert.equal(errors.password, undefined);
  });

  it('treats the password as optional but enforces the rules when given', () => {
    const base = { fullName: 'Ann', email: 'ann@example.com' };
    assert.deepEqual(validateOfficerForm({ ...base, password: '' }), {});
    assert.ok(validateOfficerForm({ ...base, password: 'short' }).password);
    assert.ok(validateOfficerForm({ ...base, password: 'alllowercase1' }).password);
    assert.deepEqual(validateOfficerForm({ ...base, password: 'Good@1234' }), {});
  });

  it('leaves the password out of the payload when blank, and lowercases the email', () => {
    assert.deepEqual(buildOfficerPayload({ fullName: ' Ann ', email: 'ANN@Example.com', designation: '', password: '' }),
      { fullName: 'Ann', email: 'ann@example.com', designation: undefined });
    assert.equal(buildOfficerPayload({ fullName: 'A', email: 'a@b.co', password: 'Good@1234' }).password, 'Good@1234');
  });
});

describe('Email change form', () => {
  it('needs a new, different, valid email and the current password', () => {
    assert.ok(validateEmailChange({ newEmail: '', currentPassword: 'x' }).newEmail);
    assert.ok(validateEmailChange({ newEmail: 'bad', currentPassword: 'x' }).newEmail);
    assert.ok(validateEmailChange({ newEmail: 'ME@x.com', currentPassword: 'x' }, 'me@x.com').newEmail);
    assert.ok(validateEmailChange({ newEmail: 'new@x.com', currentPassword: '' }).currentPassword);
    assert.deepEqual(validateEmailChange({ newEmail: 'new@x.com', currentPassword: 'x' }, 'me@x.com'), {});
  });
});
