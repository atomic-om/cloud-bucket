import {
  apiFetch,
  clearStoredToken,
  getStoredToken,
  isTokenExpired,
  renderAlert,
  setStoredToken
} from './api.js';

export function initAuthController({ onAuthenticated, onSignedOut }) {
  const loginTab = document.getElementById('tab-login');
  const registerTab = document.getElementById('tab-register');
  const loginForm = document.getElementById('login-form');
  const registerForm = document.getElementById('register-form');
  const authAlert = document.getElementById('auth-alert');
  const logoutBtn = document.getElementById('logout-btn');

  function setAuthMode(mode) {
    const isLogin = mode === 'login';
    loginTab.classList.toggle('active', isLogin);
    loginTab.setAttribute('aria-selected', String(isLogin));
    registerTab.classList.toggle('active', !isLogin);
    registerTab.setAttribute('aria-selected', String(!isLogin));
    loginForm.classList.toggle('hidden', !isLogin);
    registerForm.classList.toggle('hidden', isLogin);
    renderAlert(authAlert, null);
  }

  loginTab?.addEventListener('click', () => setAuthMode('login'));
  registerTab?.addEventListener('click', () => setAuthMode('register'));

  loginForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    renderAlert(authAlert, null);

    const email = document.getElementById('login-email').value.trim();
    const password = document.getElementById('login-password').value;

    if (!email || !password) {
      renderAlert(authAlert, 'Please enter both email and password.');
      return;
    }

    const submitBtn = document.getElementById('login-submit-btn');
    submitBtn.disabled = true;
    try {
      const response = await apiFetch('/api/v1/auth/login', {
        method: 'POST',
        skipAuth: true,
        body: { email, password }
      });
      setStoredToken(response.accessToken);
      loginForm.reset();
      await onAuthenticated(response.user);
    } catch (error) {
      renderAlert(authAlert, error.message, error.fieldErrors);
    } finally {
      submitBtn.disabled = false;
    }
  });

  registerForm?.addEventListener('submit', async (event) => {
    event.preventDefault();
    renderAlert(authAlert, null);

    const fullName = document.getElementById('register-name').value.trim();
    const email = document.getElementById('register-email').value.trim();
    const password = document.getElementById('register-password').value;

    if (fullName.length < 2) {
      renderAlert(authAlert, 'Full name must be at least 2 characters.');
      return;
    }
    if (!email) {
      renderAlert(authAlert, 'Please enter a valid email address.');
      return;
    }
    if (password.length < 8) {
      renderAlert(authAlert, 'Password must be at least 8 characters.');
      return;
    }

    const submitBtn = document.getElementById('register-submit-btn');
    submitBtn.disabled = true;
    try {
      const response = await apiFetch('/api/v1/auth/register', {
        method: 'POST',
        skipAuth: true,
        body: { fullName, email, password }
      });
      setStoredToken(response.accessToken);
      registerForm.reset();
      await onAuthenticated(response.user);
    } catch (error) {
      renderAlert(authAlert, error.message, error.fieldErrors);
    } finally {
      submitBtn.disabled = false;
    }
  });

  logoutBtn?.addEventListener('click', () => {
    clearStoredToken();
    onSignedOut();
  });

  async function bootstrapSession() {
    const token = getStoredToken();
    if (!token || isTokenExpired(token)) {
      clearStoredToken();
      onSignedOut();
      return;
    }
    try {
      const user = await apiFetch('/api/v1/auth/me');
      await onAuthenticated(user);
    } catch {
      clearStoredToken();
      onSignedOut();
    }
  }

  return {
    bootstrapSession,
    showSessionExpiredNotice() {
      setAuthMode('login');
      renderAlert(authAlert, 'Your session has expired. Please sign in again.', null, 'info');
    }
  };
}
