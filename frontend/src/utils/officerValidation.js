/** Validation for the placement-officer form and the admin's email-change form (mirrors the backend rules). */

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PASSWORD = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,72}$/;

export const PASSWORD_HINT = '8-72 characters with an uppercase letter, a lowercase letter and a digit';

/** Returns {field: message}; empty when valid. The password is optional on create (blank = generate one). */
export const validateOfficerForm = (form) => {
  const errors = {};
  const name = String(form.fullName ?? '').trim();
  const email = String(form.email ?? '').trim();
  const designation = String(form.designation ?? '').trim();
  const password = String(form.password ?? '');

  if (!name) errors.fullName = 'Name is required';
  else if (name.length > 120) errors.fullName = 'Name cannot exceed 120 characters';

  if (!email) errors.email = 'Email is required';
  else if (!EMAIL.test(email)) errors.email = 'Enter a valid email address';
  else if (email.length > 150) errors.email = 'Email cannot exceed 150 characters';

  if (designation.length > 60) errors.designation = 'Designation cannot exceed 60 characters';

  if (password && !PASSWORD.test(password)) errors.password = `Password must be ${PASSWORD_HINT}`;
  return errors;
};

/** Body for POST/PUT /admin/officers; a blank password is left out so the server generates one. */
export const buildOfficerPayload = (form) => {
  const body = {
    fullName: String(form.fullName ?? '').trim(),
    email: String(form.email ?? '').trim().toLowerCase(),
    designation: String(form.designation ?? '').trim() || undefined,
  };
  if (form.password) body.password = form.password;
  return body;
};

/** The admin changing their own sign-in email. */
export const validateEmailChange = (form, currentEmail = '') => {
  const errors = {};
  const next = String(form.newEmail ?? '').trim();
  if (!next) errors.newEmail = 'New email is required';
  else if (!EMAIL.test(next)) errors.newEmail = 'Enter a valid email address';
  else if (next.length > 150) errors.newEmail = 'Email cannot exceed 150 characters';
  else if (next.toLowerCase() === String(currentEmail).trim().toLowerCase()) errors.newEmail = 'That is already your email address';
  if (!form.currentPassword) errors.currentPassword = 'Enter your current password to confirm';
  return errors;
};
