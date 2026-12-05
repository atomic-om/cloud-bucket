import {
  apiFetch,
  applyTheme,
  classifyMimeType,
  createSvgIcon,
  el,
  formatBytes,
  formatDateTime,
  getPreferredTheme,
  renderAlert,
  toggleTheme,
  triggerResponseDownload
} from './api.js';

const shareContent = document.getElementById('share-content');
const themeToggleBtn = document.getElementById('share-theme-toggle');

function updateThemeButton(theme) {
  if (!themeToggleBtn) return;
  const isDark = theme === 'dark';
  themeToggleBtn.replaceChildren(
    createSvgIcon(isDark ? 'sun' : 'moon', 'icon'),
    el('span', { className: 'sr-only', text: isDark ? 'Switch to light mode' : 'Switch to dark mode' })
  );
  themeToggleBtn.title = isDark ? 'Switch to light mode' : 'Switch to dark mode';
}

function renderShareError(title, message) {
  shareContent.replaceChildren(
    el('div', { className: 'empty-state', style: 'border:0;padding:18px 8px;' },
      el('h3', { text: title }),
      el('p', { text: message }),
      el('a', { href: '/', className: 'btn btn-secondary', text: 'Go to CloudBucket Home' })
    )
  );
}

function renderShareMetadata(meta) {
  const kind = classifyMimeType(meta.contentType);
  const iconName = kind === 'image' || kind === 'video' || kind === 'audio' ? kind : 'file';
  const badgeClass = kind === 'other' ? 'other' : kind;

  const alertBox = el('div', { className: 'alert hidden' });
  const passwordInput = el('input', {
    id: 'share-password-input',
    type: 'password',
    className: 'input',
    placeholder: 'Enter share password',
    required: true,
    autocomplete: 'current-password'
  });

  const downloadBtn = el('button', {
    type: 'submit',
    className: 'btn btn-primary btn-block',
    text: 'Download File'
  });

  const formChildren = [alertBox];
  if (meta.passwordProtected) {
    formChildren.push(
      el('div', { className: 'form-group' },
        el('label', { className: 'form-label', for: 'share-password-input', text: 'Password required' }),
        passwordInput
      )
    );
  }
  formChildren.push(downloadBtn);

  const form = el('form', {}, ...formChildren);

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    renderAlert(alertBox, null);

    const password = meta.passwordProtected ? passwordInput.value : null;
    if (meta.passwordProtected && !password) {
      renderAlert(alertBox, 'Please enter the password to download this file.');
      return;
    }

    downloadBtn.disabled = true;
    downloadBtn.textContent = 'Preparing download...';
    try {
      const response = await apiFetch(
        `/api/v1/public/shares/${encodeURIComponent(meta.token)}/download`,
        {
          method: 'POST',
          skipAuth: true,
          rawResponse: true,
          body: meta.passwordProtected ? { password } : {}
        }
      );
      await triggerResponseDownload(response, meta.fileName);
      renderAlert(alertBox, 'Download started.', null, 'success');
    } catch (error) {
      if (error.status === 401) {
        renderAlert(alertBox, 'Incorrect password. Please try again.');
      } else if (error.status === 410) {
        renderShareError('Link Expired', 'This shared file link has expired.');
      } else if (error.status === 404) {
        renderShareError('Share Link Not Found', 'This share link does not exist or has been revoked.');
      } else {
        renderAlert(alertBox, error.message || 'Unable to download this file.');
      }
    } finally {
      downloadBtn.disabled = false;
      downloadBtn.textContent = 'Download File';
    }
  });

  shareContent.replaceChildren(
    el('div', { className: 'share-file-header' },
      el('div', { className: `item-badge ${badgeClass}`, style: 'width:46px;height:46px;' },
        createSvgIcon(iconName, 'icon-lg')
      ),
      el('div', { style: 'min-width:0;flex:1;' },
        el('h1', { className: 'share-file-title', text: meta.fileName }),
        el('span', {
          className: `status-badge ${meta.passwordProtected ? 'protected' : 'public'}`,
          text: meta.passwordProtected ? 'Password Protected' : 'Public Download'
        })
      )
    ),
    el('div', { className: 'share-details' },
      el('div', {},
        el('div', { className: 'share-detail-label', text: 'Size' }),
        el('div', { className: 'share-detail-value', text: formatBytes(meta.sizeBytes) })
      ),
      el('div', {},
        el('div', { className: 'share-detail-label', text: 'Content Type' }),
        el('div', { className: 'share-detail-value', text: meta.contentType || 'application/octet-stream' })
      ),
      el('div', {},
        el('div', { className: 'share-detail-label', text: 'Expires' }),
        el('div', { className: 'share-detail-value', text: meta.expiresAt ? formatDateTime(meta.expiresAt) : 'Never' })
      ),
      el('div', {},
        el('div', { className: 'share-detail-label', text: 'Token' }),
        el('div', { className: 'share-detail-value' }, el('span', { className: 'mono-badge', text: meta.token }))
      )
    ),
    form
  );
}

async function initSharePage() {
  updateThemeButton(applyTheme(getPreferredTheme()));
  themeToggleBtn?.addEventListener('click', () => {
    updateThemeButton(toggleTheme());
  });

  const params = new URLSearchParams(window.location.search);
  const token = (params.get('token') || '').trim();
  if (!token) {
    renderShareError('Invalid Share Link', 'No share token was provided in this URL.');
    return;
  }

  try {
    const metadata = await apiFetch(`/api/v1/public/shares/${encodeURIComponent(token)}`, {
      skipAuth: true
    });
    renderShareMetadata(metadata);
  } catch (error) {
    if (error.status === 410) {
      renderShareError('Share Link Expired', 'This shared link has passed its expiration time.');
    } else if (error.status === 404) {
      renderShareError('Share Link Not Found', 'This share link does not exist or has been revoked.');
    } else {
      renderShareError('Unable to Load Share', error.message || 'An unexpected error occurred.');
    }
  }
}

initSharePage();
