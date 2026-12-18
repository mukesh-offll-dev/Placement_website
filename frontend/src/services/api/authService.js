import axiosClient, {
  TOKEN_KEY,
  USER_KEY,
  LEGACY_TOKEN_KEY,
  LEGACY_USER_KEY,
  resetAuthRedirectGuard,
  API_BASE_URL,
} from './axiosClient.js';

export { resetAuthRedirectGuard };

/**
 * Authentication API Service
 * Maps to backend AuthController (/api/auth/**)
 */

/**
 * Earlier builds copied the JWT into `placement_jwt` and `token` cookies so plain links could
 * open files. The backend now accepts the token only in the Authorization header, so those
 * cookies are dead weight that would leak the token with every request: expire them.
 * Called on sign-in, sign-out and app start-up.
 */
export const clearLegacyAuthCookies = () => {
  if (typeof document === 'undefined') return;
  try {
    ['placement_jwt', 'token'].forEach((name) => {
      document.cookie = `${name}=; path=/; max-age=0; SameSite=Lax`;
    });
  } catch {
    // A sandboxed document can refuse cookie writes; nothing to clean up then.
  }
};

export const storeAuth = (authResponse) => {
  if (!authResponse || !authResponse.token) return;
  // A fresh session re-arms the 401 redirect guard, so the *next* expiry redirects too.
  resetAuthRedirectGuard();
  localStorage.setItem(TOKEN_KEY, authResponse.token);
  localStorage.setItem(
    USER_KEY,
    JSON.stringify({
      userId: authResponse.userId,
      email: authResponse.email,
      role: authResponse.role,
      fullName: authResponse.fullName,
      // True while a student must finish first-login setup; the route guard reads it.
      setupRequired: Boolean(authResponse.setupRequired),
      // True while a staff member must replace a temporary password.
      passwordChangeRequired: Boolean(authResponse.passwordChangeRequired),
    })
  );
  localStorage.removeItem(LEGACY_TOKEN_KEY);
  localStorage.removeItem(LEGACY_USER_KEY);
  // The token lives only in localStorage and the Authorization header. Remove any cookie
  // copy an older build of the app may have left behind.
  clearLegacyAuthCookies();
};

export const clearAuth = () => {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
  localStorage.removeItem(LEGACY_TOKEN_KEY);
  localStorage.removeItem(LEGACY_USER_KEY);
  clearLegacyAuthCookies();
};

export const getToken = () => localStorage.getItem(TOKEN_KEY) || localStorage.getItem(LEGACY_TOKEN_KEY);

export const getUser = () => {
  try {
    const raw = localStorage.getItem(USER_KEY) || localStorage.getItem(LEGACY_USER_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
};

const getTokenDetails = () => {
  const token = getToken();
  // TokenProvider issues standard HS256 JWTs: header.payload.signature, with the
  // email in `sub`, the user id in `uid` and the role in `role`. An earlier custom
  // format packed "userId:email:role:expiry" into two parts; parsing for that here
  // returns null for every real token, which reads as "nobody is signed in".
  const parts = token?.split('.');
  if (!parts || parts.length !== 3) {
    return null;
  }

  try {
    const base64Payload = parts[1]
      .replace(/-/g, '+')
      .replace(/_/g, '/')
      .padEnd(Math.ceil(parts[1].length / 4) * 4, '=');
    const payload = JSON.parse(atob(base64Payload));
    if (!payload.exp || payload.exp * 1000 <= Date.now()) {
      return null;
    }
    return {
      userId: payload.uid == null ? null : String(payload.uid),
      email: payload.sub || null,
      role: payload.role || null,
    };
  } catch {
    return null;
  }
};

/**
 * A live session needs an unexpired token, and the stored user must agree with the
 * token's claims — editing placement_user in devtools should not change what the UI
 * lets you open. Each claim is compared only when both sides carry it, so a user
 * record saved without an id does not read as a forgery.
 */
export const isAuthenticated = () => {
  const details = getTokenDetails();
  if (!details) return false;

  const user = getUser();
  if (!user) return false;

  const storedId = user.userId ?? user.id;
  if (details.userId && storedId != null && String(storedId) !== details.userId) return false;
  if (details.email && user.email && user.email.toLowerCase() !== details.email.toLowerCase()) return false;
  if (details.role && user.role && user.role !== details.role) return false;

  return true;
};

export const getRole = () => {
  const user = getUser();
  return user ? user.role : null;
};

/**
 * Login user. Staff sign in with { email, password }; students with { registerNumber, password }.
 * Supports both login(email, password) and login({ email | registerNumber, password }).
 * POST /api/auth/login
 * @param {string|Object} emailOrCredentials
 * @param {string} [password]
 * @returns {Promise<Object>} AuthResponse data { token, type, userId, email, role, fullName, setupRequired }
 */
export const login = async (emailOrCredentials, password) => {
  const payload =
    typeof emailOrCredentials === 'object' && emailOrCredentials !== null
      ? emailOrCredentials
      : { email: emailOrCredentials, password };

  try {
    const response = await axiosClient.post('/auth/login', payload);
    const authData =
      response?.data && typeof response.data === 'object' && response.data.token
        ? response.data
        : response;

    if (!authData || !authData.token) {
      clearAuth();
      throw new Error('Authentication failed: No token received from server');
    }

    storeAuth(authData); // also re-arms the 401 redirect guard
    return authData;
  } catch (err) {
    clearAuth();
    throw err;
  }
};

// There is no student registration: the placement cell creates student accounts, and the student
// finishes setting up at first login with completeFirstLogin below.

/**
 * First login: replace the initial password and supply name, email and phone. The server returns a
 * fresh token (the account's email changes), which is stored here.
 * POST /api/student/account/setup
 * @param {{ newPassword: string, fullName: string, email: string, phone: string }} data
 * @returns {Promise<Object>} AuthResponse data
 */
export const completeFirstLogin = async (data) => {
  const response = await axiosClient.post('/student/account/setup', data);
  const authData = response.data;
  storeAuth(authData);
  resetAuthRedirectGuard();
  return authData;
};

/**
 * Change the signed-in student's password.
 * POST /api/student/account/change-password
 * @param {{ currentPassword: string, newPassword: string }} data
 */
export const changePassword = async (data) => {
  const response = await axiosClient.post('/student/account/change-password', data);
  const authData = response.data;
  storeAuth(authData);
  resetAuthRedirectGuard();
  return authData;
};

/**
 * Change a staff member's password (admin, placement officer, faculty advisor). Also clears a
 * forced change after a temporary password. The server returns a fresh AuthResponse, stored here.
 * POST /api/auth/change-password
 * @param {{ currentPassword: string, newPassword: string }} data
 */
export const changeStaffPassword = async ({ currentPassword, newPassword } = {}) => {
  const response = await axiosClient.post('/auth/change-password', { currentPassword, newPassword });
  const authData = response?.data;
  if (authData?.token) {
    storeAuth(authData);
    resetAuthRedirectGuard();
  }
  return authData;
};

/**
 * The signed-in admin changes their own sign-in email. The server re-checks the current password and
 * returns a fresh token for the new email, which is stored here so the session carries on.
 * PUT /api/admin/account/email
 * @param {{ currentPassword: string, newEmail: string }} data
 */
export const changeAdminEmail = async ({ currentPassword, newEmail } = {}) => {
  const response = await axiosClient.put('/admin/account/email', { currentPassword, newEmail });
  const authData = response?.data;
  if (authData?.token) {
    storeAuth(authData);
    resetAuthRedirectGuard();
  }
  return authData;
};

/**
 * Ask for a password reset link by email. The identifier is an email address (any role) or a
 * student's register number. The server answers the same way whether or not an account matches.
 * POST /api/auth/forgot-password
 * @param {string} identifier
 * @returns {Promise<string>} the message to show the user
 */
export const requestPasswordReset = async (identifier) => {
  const response = await axiosClient.post('/auth/forgot-password', { identifier: String(identifier ?? '').trim() });
  return response?.message || '';
};

/**
 * Students: email a 6-digit reset code to the address on this register number.
 * POST /api/auth/student/reset-code
 * @param {string} registerNumber
 * @returns {Promise<{ message: string, maskedEmail: string, expiresInMinutes: number }>}
 */
export const requestStudentResetCode = async (registerNumber) => {
  const response = await axiosClient.post('/auth/student/reset-code', {
    registerNumber: String(registerNumber ?? '').trim(),
  });
  return {
    message: response?.message || '',
    maskedEmail: response?.data?.maskedEmail || '',
    expiresInMinutes: response?.data?.expiresInMinutes || 10,
  };
};

/**
 * Students: set a new password with the emailed code. Does not sign anyone in.
 * POST /api/auth/student/reset-password
 * @param {{ registerNumber: string, code: string, newPassword: string }} data
 * @returns {Promise<string>} the message to show
 */
export const resetStudentPasswordWithCode = async ({ registerNumber, code, newPassword } = {}) => {
  const response = await axiosClient.post('/auth/student/reset-password', {
    registerNumber: String(registerNumber ?? '').trim(),
    code: String(code ?? '').trim(),
    newPassword,
  });
  return response?.message || '';
};

/**
 * Set a new password with the token from the emailed link. Does not sign anyone in.
 * POST /api/auth/reset-password
 * @param {{ token: string, newPassword: string }} data
 * @returns {Promise<{ message: string, role: string|null }>} role picks the right sign-in page
 */
export const resetPassword = async ({ token, newPassword } = {}) => {
  const response = await axiosClient.post('/auth/reset-password', { token, newPassword });
  return { message: response?.message || '', role: response?.data?.role || null };
};

/**
 * Register an admin account (Admin-only).
 * POST /api/auth/register/admin
 * @param {Object} adminData - { email, password, fullName, department }
 * @returns {Promise<Object>} AuthResponse data
 */
export const registerAdmin = async (adminData) => {
  const payload = {
    ...adminData,
    role: 'ADMIN',
  };
  const response = await axiosClient.post('/auth/register/admin', payload);
  return response.data;
};

/**
 * Get current authenticated user details.
 * GET /api/auth/me
 * @returns {Promise<Object>} UserResponse data
 */
export const getCurrentUser = async () => {
  const response = await axiosClient.get('/auth/me');
  return response.data;
};

/**
 * Helper authFetch wrapper to maintain backward compatibility with any legacy fetch callers.
 */
export const authFetch = async (path, options = {}) => {
  const token = getToken();
  const headers = {
    'Content-Type': 'application/json',
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...(options.headers || {}),
  };

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers,
  });

  if (response.status === 401) {
    const role = getRole();
    clearAuth();
    if (typeof window !== 'undefined') {
      window.dispatchEvent(
        new CustomEvent('auth:unauthorized', {
          detail: { status: 401, message: 'Session expired. Please log in again.', role },
        })
      );
    }
    throw new Error('Session expired. Please log in again.');
  }

  return response;
};

/**
 * Logout - clear credentials and redirect.
 */
export const logout = (redirectTo = '/login') => {
  resetAuthRedirectGuard();
  clearAuth();
  if (typeof window !== 'undefined' && redirectTo) {
    window.location.href = redirectTo;
  }
};

const authService = {
  login,
  completeFirstLogin,
  changePassword,
  changeStaffPassword,
  changeAdminEmail,
  requestPasswordReset,
  resetPassword,
  registerAdmin,
  getCurrentUser,
  authFetch,
  logout,
  storeAuth,
  clearAuth,
  clearLegacyAuthCookies,
  getToken,
  getUser,
  isAuthenticated,
  getRole,
  resetAuthRedirectGuard,
};

export default authService;
