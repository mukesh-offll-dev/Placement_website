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
    })
  );
  localStorage.removeItem(LEGACY_TOKEN_KEY);
  localStorage.removeItem(LEGACY_USER_KEY);
};

export const clearAuth = () => {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(USER_KEY);
  localStorage.removeItem(LEGACY_TOKEN_KEY);
  localStorage.removeItem(LEGACY_USER_KEY);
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
 * Login user (Student or Admin).
 * Supports both login(email, password) and login({ email, password }).
 * POST /api/auth/login
 * @param {string|Object} emailOrCredentials
 * @param {string} [password]
 * @returns {Promise<Object>} AuthResponse data { token, type, userId, email, role, fullName }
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

/**
 * Register a student account.
 * Supports both registerStudent(data) and registerStudent({ email, password, fullName, rollNo }).
 * POST /api/auth/register/student
 * @param {Object} studentData - { email, password, fullName, rollNo }
 * @returns {Promise<Object>} AuthResponse data
 */
export const registerStudent = async (studentData) => {
  const payload = {
    ...studentData,
    role: 'STUDENT',
  };
  const response = await axiosClient.post('/auth/register/student', payload);
  const authData = response.data;
  storeAuth(authData);
  resetAuthRedirectGuard();
  return authData;
};

/**
 * Request password recovery email.
 * POST /api/auth/forgot-password
 * @param {string} email
 * @returns {Promise<Object>} ApiResponse
 */
export const forgotPassword = async (email) => {
  const response = await axiosClient.post('/auth/forgot-password', { email });
  return response.data;
};

/**
 * Reset password using token from reset email.
 * POST /api/auth/reset-password
 * @param {string} token
 * @param {string} newPassword
 * @returns {Promise<Object>} ApiResponse
 */
export const resetPassword = async (token, newPassword) => {
  const response = await axiosClient.post('/auth/reset-password', { token, newPassword });
  return response.data;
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
<<<<<<< Updated upstream:src/services/api/authService.js
  registerStudent,
=======
  completeFirstLogin,
  changePassword,
  forgotPassword,
  resetPassword,
>>>>>>> Stashed changes:frontend/src/services/api/authService.js
  registerAdmin,
  getCurrentUser,
  authFetch,
  logout,
  storeAuth,
  clearAuth,
  getToken,
  getUser,
  isAuthenticated,
  getRole,
  resetAuthRedirectGuard,
};

export default authService;
