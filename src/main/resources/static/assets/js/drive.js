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
  setUnauthorizedHandler,
  showToast,
  toggleTheme,
  triggerResponseDownload
} from './api.js';
import { initAuthController } from './auth.js';

const SEARCH_CATEGORIES = [
  { id: 'all', label: 'All' },
  { id: 'folders', label: 'Folders' },
  { id: 'images', label: 'Images' },
  { id: 'documents', label: 'Documents' },
  { id: 'videos', label: 'Videos' },
  { id: 'audio', label: 'Audio' }
];

const state = {
  user: null,
  activeTab: 'drive', // 'drive' | 'files' | 'shares' | 'search'
  currentFolderId: null,
  breadcrumbs: [],
  viewMode: 'grid', // 'grid' | 'list'
  filesPage: 0,
  filesSize: 20,
  searchQuery: '',
  searchType: 'all',
  searchPage: 0,
  requestSeq: 0,
  activeController: null,
  isUploading: false
};

let searchTimer = null;

const dom = {
  authView: document.getElementById('auth-view'),
  appShell: document.getElementById('app-shell'),
  sidebar: document.getElementById('sidebar'),
  sidebarBackdrop: document.getElementById('sidebar-backdrop'),
  mobileMenuBtn: document.getElementById('mobile-menu-btn'),
  sidebarCloseBtn: document.getElementById('sidebar-close-btn'),
  navButtons: Array.from(document.querySelectorAll('[data-nav]')),
  uploadTriggerBtn: document.getElementById('upload-trigger-btn'),
  newFolderBtn: document.getElementById('new-folder-btn'),
  fileUploadInput: document.getElementById('file-upload-input'),
  searchInput: document.getElementById('global-search-input'),
  searchClearBtn: document.getElementById('search-clear-btn'),
  themeButtons: [
    document.getElementById('auth-theme-toggle'),
    document.getElementById('app-theme-toggle')
  ].filter(Boolean),
  userAvatar: document.getElementById('user-avatar'),
  userDisplayName: document.getElementById('user-display-name'),
  quotaPercentLabel: document.getElementById('quota-percent-label'),
  quotaBarFill: document.getElementById('quota-bar-fill'),
  quotaUsedLabel: document.getElementById('quota-used-label'),
  quotaTotalLabel: document.getElementById('quota-total-label'),
  quotaCategories: document.getElementById('quota-categories'),
  viewToolbar: document.getElementById('view-toolbar'),
  breadcrumbs: document.getElementById('breadcrumbs'),
  viewGridBtn: document.getElementById('view-grid-btn'),
  viewListBtn: document.getElementById('view-list-btn'),
  searchPills: document.getElementById('search-pills'),
  dropzone: document.getElementById('dropzone'),
  dropzoneBrowseBtn: document.getElementById('dropzone-browse-btn'),
  contentRegion: document.getElementById('content-region'),
  modalBackdrop: document.getElementById('modal-backdrop'),
  modalTitle: document.getElementById('modal-title'),
  modalBody: document.getElementById('modal-body'),
  modalFooter: document.getElementById('modal-footer'),
  modalCloseBtn: document.getElementById('modal-close-btn')
};

function updateThemeIcons(theme) {
  const isDark = theme === 'dark';
  for (const btn of dom.themeButtons) {
    btn.replaceChildren(
      createSvgIcon(isDark ? 'sun' : 'moon', 'icon'),
      el('span', { className: 'sr-only', text: isDark ? 'Switch to light mode' : 'Switch to dark mode' })
    );
    btn.title = isDark ? 'Switch to light mode' : 'Switch to dark mode';
  }
}

function openMobileSidebar(open) {
  dom.sidebar?.classList.toggle('open', open);
  dom.sidebarBackdrop?.classList.toggle('open', open);
}

function closeModal() {
  dom.modalBackdrop?.classList.add('hidden');
  dom.modalTitle.textContent = '';
  dom.modalBody.replaceChildren();
  dom.modalFooter.replaceChildren();
}

function openModal({ title, bodyNodes = [], footerNodes = [] }) {
  dom.modalTitle.textContent = title;
  dom.modalBody.replaceChildren(...bodyNodes);
  dom.modalFooter.replaceChildren(...footerNodes);
  dom.modalBackdrop.classList.remove('hidden');
}

function startNewRequest() {
  if (state.activeController) {
    state.activeController.abort();
  }
  state.activeController = new AbortController();
  state.requestSeq += 1;
  return { seq: state.requestSeq, signal: state.activeController.signal };
}

function isLatestRequest(seq) {
  return seq === state.requestSeq;
}

function updateActiveNav() {
  for (const btn of dom.navButtons) {
    const target = btn.getAttribute('data-nav');
    btn.classList.toggle('active', target === state.activeTab);
  }
}

function setViewMode(mode) {
  state.viewMode = mode === 'list' ? 'list' : 'grid';
  dom.viewGridBtn?.classList.toggle('active', state.viewMode === 'grid');
  dom.viewListBtn?.classList.toggle('active', state.viewMode === 'list');
}

function renderLoading(message = 'Loading...') {
  dom.contentRegion.replaceChildren(
    el('div', { className: 'empty-state' },
      el('p', { text: message })
    )
  );
}

function renderEmpty(title, description, actionBtn = null) {
  dom.contentRegion.replaceChildren(
    el('div', { className: 'empty-state' },
      el('h3', { text: title }),
      el('p', { text: description }),
      actionBtn
    )
  );
}

async function refreshStorageSummary() {
  try {
    const summary = await apiFetch('/api/v1/storage/summary');
    if (!state.user) return;
    const pct = Math.min(100, Math.max(0, Number(summary.usagePercentage || 0)));
    dom.quotaPercentLabel.textContent = `${pct.toFixed(1)}%`;
    dom.quotaBarFill.style.width = `${pct}%`;
    dom.quotaBarFill.classList.toggle('near-limit', pct >= 85);
    dom.quotaUsedLabel.textContent = formatBytes(summary.storageUsed);
    dom.quotaTotalLabel.textContent = `of ${formatBytes(summary.storageQuota)}`;

    const categories = Array.isArray(summary.categories) ? summary.categories : [];
    dom.quotaCategories.replaceChildren(
      ...categories.map((cat) =>
        el('div', { className: 'quota-category-row' },
          el('span', { text: `${cat.category} (${cat.fileCount})` }),
          el('span', { text: formatBytes(cat.totalBytes) })
        )
      )
    );
  } catch {
    // Non-fatal; quota card simply waits for next refresh.
  }
}

function renderBreadcrumbs() {
  dom.breadcrumbs.replaceChildren();
  if (state.activeTab !== 'drive') {
    const labels = {
      files: 'All Files',
      shares: 'Shared Links',
      search: state.searchQuery ? `Search: "${state.searchQuery}"` : 'Search'
    };
    dom.breadcrumbs.appendChild(el('span', { text: labels[state.activeTab] || 'CloudBucket' }));
    return;
  }

  const rootBtn = el('button', {
    type: 'button',
    className: `breadcrumb-btn${state.currentFolderId === null ? ' current' : ''}`,
    text: 'My Drive',
    onClick: () => {
      if (state.currentFolderId !== null) {
        navigateToFolder(null);
      }
    }
  });
  dom.breadcrumbs.appendChild(rootBtn);

  for (let i = 0; i < state.breadcrumbs.length; i += 1) {
    const crumb = state.breadcrumbs[i];
    const isLast = i === state.breadcrumbs.length - 1;
    dom.breadcrumbs.appendChild(el('span', { className: 'breadcrumb-sep', text: '/' }));
    dom.breadcrumbs.appendChild(
      el('button', {
        type: 'button',
        className: `breadcrumb-btn${isLast ? ' current' : ''}`,
        title: crumb.name,
        text: crumb.name,
        onClick: () => {
          if (!isLast) {
            navigateToFolder(crumb.id);
          }
        }
      })
    );
  }
}

function renderSearchPills() {
  const show = state.activeTab === 'search';
  dom.searchPills.classList.toggle('hidden', !show);
  if (!show) return;

  dom.searchPills.replaceChildren(
    ...SEARCH_CATEGORIES.map((cat) =>
      el('button', {
        type: 'button',
        className: `pill-btn${state.searchType === cat.id ? ' active' : ''}`,
        text: cat.label,
        onClick: () => {
          state.searchType = cat.id;
          state.searchPage = 0;
          loadCurrentTab();
        }
      })
    )
  );
}

function renderToolbarVisibility() {
  const showViewToggle = state.activeTab !== 'shares';
  dom.viewGridBtn?.parentElement?.classList.toggle('hidden', !showViewToggle);
  dom.dropzone?.classList.toggle('hidden', state.activeTab !== 'drive');
}

function fileIconType(file) {
  const kind = classifyMimeType(file.contentType);
  if (kind === 'image' || kind === 'video' || kind === 'audio') {
    return { icon: kind, badge: kind };
  }
  if (kind === 'document') {
    return { icon: 'file', badge: 'document' };
  }
  return { icon: 'file', badge: 'other' };
}

function renderFolderCard(folder) {
  const openFolder = () => navigateToFolder(folder.id);
  const renameBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Rename or Move folder',
    'aria-label': `Rename or move folder ${folder.name}`,
    onClick: (e) => {
      e.stopPropagation();
      openRenameMoveFolderModal(folder);
    }
  }, createSvgIcon('edit', 'icon-sm'));

  const deleteBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Delete folder',
    'aria-label': `Delete folder ${folder.name}`,
    onClick: (e) => {
      e.stopPropagation();
      openDeleteConfirmModal({
        title: 'Delete Folder',
        message: `Delete "${folder.name}" and all nested folders and files inside it?`,
        onConfirm: async () => {
          await apiFetch(`/api/v1/folders/${folder.id}`, { method: 'DELETE' });
          showToast(`Deleted folder "${folder.name}"`, 'success');
          if (state.currentFolderId === folder.id) {
            state.currentFolderId = null;
          }
          await Promise.all([loadCurrentTab(), refreshStorageSummary()]);
        }
      });
    }
  }, createSvgIcon('trash', 'icon-sm'));

  return el('article', {
    className: 'card-item is-folder',
    tabindex: '0',
    onClick: openFolder,
    onKeydown: (e) => {
      if (e.key === 'Enter' || e.key === ' ') {
        e.preventDefault();
        openFolder();
      }
    }
  },
    el('div', { className: 'card-top' },
      el('div', { className: 'item-identity' },
        el('div', { className: 'item-badge folder' }, createSvgIcon('folder', 'icon')),
        el('div', { style: 'min-width:0' },
          el('div', { className: 'item-title', title: folder.name, text: folder.name }),
          el('div', { className: 'item-meta', text: `Updated ${formatDateTime(folder.updatedAt)}` })
        )
      )
    ),
    el('div', { className: 'card-actions' }, renameBtn, deleteBtn)
  );
}

function buildFileActionButtons(file) {
  const downloadBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Download file',
    'aria-label': `Download ${file.originalName}`,
    onClick: () => handleDownloadFile(file)
  }, createSvgIcon('download', 'icon-sm'));

  const shareBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Share file',
    'aria-label': `Share ${file.originalName}`,
    onClick: () => openCreateShareModal(file)
  }, createSvgIcon('share', 'icon-sm'));

  const renameBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Rename or Move file',
    'aria-label': `Rename or move ${file.originalName}`,
    onClick: () => openRenameMoveFileModal(file)
  }, createSvgIcon('edit', 'icon-sm'));

  const deleteBtn = el('button', {
    type: 'button',
    className: 'btn-icon',
    title: 'Delete file',
    'aria-label': `Delete ${file.originalName}`,
    onClick: () => openDeleteConfirmModal({
      title: 'Delete File',
      message: `Permanently delete "${file.originalName}"?`,
      onConfirm: async () => {
        await apiFetch(`/api/v1/files/${file.id}`, { method: 'DELETE' });
        showToast(`Deleted "${file.originalName}"`, 'success');
        await Promise.all([loadCurrentTab(), refreshStorageSummary()]);
      }
    })
  }, createSvgIcon('trash', 'icon-sm'));

  return [downloadBtn, shareBtn, renameBtn, deleteBtn];
}

function renderFileCard(file) {
  const { icon, badge } = fileIconType(file);
  return el('article', { className: 'card-item' },
    el('div', { className: 'card-top' },
      el('div', { className: 'item-identity' },
        el('div', { className: `item-badge ${badge}` }, createSvgIcon(icon, 'icon')),
        el('div', { style: 'min-width:0' },
          el('div', { className: 'item-title', title: file.originalName, text: file.originalName }),
          el('div', {
            className: 'item-meta',
            text: `${formatBytes(file.sizeBytes)} • ${formatDateTime(file.createdAt)}`
          })
        )
      )
    ),
    el('div', { className: 'card-actions' }, ...buildFileActionButtons(file))
  );
}

function renderFoldersAndFiles(folders, files, paginationMeta = null, onPageChange = null) {
  if ((!folders || folders.length === 0) && (!files || files.length === 0)) {
    const cta = state.activeTab === 'drive'
      ? el('button', {
          type: 'button',
          className: 'btn btn-primary',
          text: 'Upload Files',
          onClick: () => dom.fileUploadInput.click()
        })
      : null;
    renderEmpty(
      state.activeTab === 'search' ? 'No matching results' : 'Nothing here yet',
      state.activeTab === 'search'
        ? 'Try another search keyword or category filter.'
        : 'Upload files or create a folder to start organizing your cloud storage.',
      cta
    );
    return;
  }

  const fragments = [];

  if (state.viewMode === 'grid') {
    if (folders && folders.length > 0) {
      fragments.push(
        el('section', { className: 'section-block' },
          el('h2', { className: 'section-title', text: `Folders (${folders.length})` }),
          el('div', { className: 'item-grid' }, ...folders.map(renderFolderCard))
        )
      );
    }
    if (files && files.length > 0) {
      fragments.push(
        el('section', { className: 'section-block' },
          el('h2', { className: 'section-title', text: `Files (${paginationMeta ? paginationMeta.totalElements : files.length})` }),
          el('div', { className: 'item-grid' }, ...files.map(renderFileCard))
        )
      );
    }
  } else {
    const tbody = el('tbody');
    for (const folder of folders || []) {
      const renameBtn = el('button', {
        type: 'button',
        className: 'btn-icon',
        title: 'Rename or Move folder',
        onClick: () => openRenameMoveFolderModal(folder)
      }, createSvgIcon('edit', 'icon-sm'));
      const deleteBtn = el('button', {
        type: 'button',
        className: 'btn-icon',
        title: 'Delete folder',
        onClick: () => openDeleteConfirmModal({
          title: 'Delete Folder',
          message: `Delete "${folder.name}" and everything inside it?`,
          onConfirm: async () => {
            await apiFetch(`/api/v1/folders/${folder.id}`, { method: 'DELETE' });
            showToast(`Deleted folder "${folder.name}"`, 'success');
            await Promise.all([loadCurrentTab(), refreshStorageSummary()]);
          }
        })
      }, createSvgIcon('trash', 'icon-sm'));

      tbody.appendChild(
        el('tr', {},
          el('td', {},
            el('button', {
              type: 'button',
              className: 'table-name-btn',
              onClick: () => navigateToFolder(folder.id)
            },
              el('span', { className: 'item-badge folder' }, createSvgIcon('folder', 'icon-sm')),
              el('span', { text: folder.name, title: folder.name })
            )
          ),
          el('td', { text: 'Folder' }),
          el('td', { text: '—' }),
          el('td', { text: formatDateTime(folder.updatedAt) }),
          el('td', {}, el('div', { className: 'table-actions' }, renameBtn, deleteBtn))
        )
      );
    }

    for (const file of files || []) {
      const { icon, badge } = fileIconType(file);
      tbody.appendChild(
        el('tr', {},
          el('td', {},
            el('div', { className: 'table-name-btn', style: 'cursor: default;' },
              el('span', { className: `item-badge ${badge}` }, createSvgIcon(icon, 'icon-sm')),
              el('span', { text: file.originalName, title: file.originalName })
            )
          ),
          el('td', { text: file.contentType || 'application/octet-stream' }),
          el('td', { text: formatBytes(file.sizeBytes) }),
          el('td', { text: formatDateTime(file.createdAt) }),
          el('td', {}, el('div', { className: 'table-actions' }, ...buildFileActionButtons(file)))
        )
      );
    }

    fragments.push(
      el('div', { className: 'table-wrap' },
        el('table', { className: 'data-table' },
          el('thead', {},
            el('tr', {},
              el('th', { text: 'Name' }),
              el('th', { text: 'Type' }),
              el('th', { text: 'Size' }),
              el('th', { text: 'Modified' }),
              el('th', { style: 'text-align:right', text: 'Actions' })
            )
          ),
          tbody
        )
      )
    );
  }

  if (paginationMeta && paginationMeta.totalPages > 1 && onPageChange) {
    fragments.push(
      el('div', { className: 'pagination-bar' },
        el('span', {
          text: `Page ${paginationMeta.page + 1} of ${paginationMeta.totalPages} (${paginationMeta.totalElements} files)`
        }),
        el('div', { className: 'toolbar-controls' },
          el('button', {
            type: 'button',
            className: 'btn btn-secondary btn-sm',
            disabled: paginationMeta.first,
            text: 'Previous',
            onClick: () => onPageChange(paginationMeta.page - 1)
          }),
          el('button', {
            type: 'button',
            className: 'btn btn-secondary btn-sm',
            disabled: paginationMeta.last,
            text: 'Next',
            onClick: () => onPageChange(paginationMeta.page + 1)
          })
        )
      )
    );
  }

  dom.contentRegion.replaceChildren(...fragments);
}

function buildPublicSharePageUrl(token) {
  return `${window.location.origin}/share.html?token=${encodeURIComponent(token)}`;
}

async function copyTextToClipboard(text) {
  if (navigator.clipboard && navigator.clipboard.writeText) {
    await navigator.clipboard.writeText(text);
    return;
  }
  const helper = document.createElement('textarea');
  helper.value = text;
  helper.style.position = 'fixed';
  helper.style.opacity = '0';
  document.body.appendChild(helper);
  helper.select();
  document.execCommand('copy');
  helper.remove();
}

function renderSharesList(shares) {
  if (!shares || shares.length === 0) {
    renderEmpty(
      'No shared links yet',
      'Click the Share icon on any file to create a public or password-protected link.'
    );
    return;
  }

  const tbody = el('tbody');
  for (const share of shares) {
    const sharePageUrl = buildPublicSharePageUrl(share.token);
    const copyBtn = el('button', {
      type: 'button',
      className: 'btn btn-secondary btn-sm',
      onClick: async () => {
        try {
          await copyTextToClipboard(sharePageUrl);
          showToast('Public share link copied!', 'success');
        } catch {
          showToast('Could not copy link automatically.', 'error');
        }
      }
    }, createSvgIcon('copy', 'icon-sm'), el('span', { text: 'Copy Link' }));

    const revokeBtn = el('button', {
      type: 'button',
      className: 'btn btn-danger btn-sm',
      text: 'Revoke',
      onClick: () => openDeleteConfirmModal({
        title: 'Revoke Share Link',
        message: `Revoke public access for "${share.fileName}"?`,
        confirmLabel: 'Revoke Link',
        onConfirm: async () => {
          await apiFetch(`/api/v1/shares/${share.id}`, { method: 'DELETE' });
          showToast('Share link revoked', 'success');
          await loadCurrentTab();
        }
      })
    });

    tbody.appendChild(
      el('tr', {},
        el('td', {},
          el('div', { style: 'font-weight:600;', text: share.fileName }),
          el('div', { className: 'item-meta', text: formatBytes(share.sizeBytes) })
        ),
        el('td', {},
          el('span', {
            className: `status-badge ${share.passwordProtected ? 'protected' : 'public'}`,
            text: share.passwordProtected ? 'Password Protected' : 'Public'
          })
        ),
        el('td', { text: share.expiresAt ? formatDateTime(share.expiresAt) : 'Never' }),
        el('td', {}, el('span', { className: 'mono-badge', text: String(share.downloadCount ?? 0) })),
        el('td', {}, el('div', { className: 'table-actions' }, copyBtn, revokeBtn))
      )
    );
  }

  dom.contentRegion.replaceChildren(
    el('div', { className: 'table-wrap' },
      el('table', { className: 'data-table' },
        el('thead', {},
          el('tr', {},
            el('th', { text: 'File' }),
            el('th', { text: 'Access' }),
            el('th', { text: 'Expires' }),
            el('th', { text: 'Downloads' }),
            el('th', { style: 'text-align:right', text: 'Actions' })
          )
        ),
        tbody
      )
    )
  );
}

async function loadCurrentTab() {
  if (!state.user) return;
  updateActiveNav();
  renderToolbarVisibility();
  renderBreadcrumbs();
  renderSearchPills();
  renderLoading();

  const { seq, signal } = startNewRequest();
  try {
    if (state.activeTab === 'drive') {
      const path = state.currentFolderId
        ? `/api/v1/folders/${state.currentFolderId}`
        : '/api/v1/folders';
      const data = await apiFetch(path, { signal });
      if (!isLatestRequest(seq)) return;
      state.breadcrumbs = Array.isArray(data.breadcrumbs) ? data.breadcrumbs : [];
      renderBreadcrumbs();
      renderFoldersAndFiles(data.folders || [], data.files || []);
    } else if (state.activeTab === 'files') {
      const params = new URLSearchParams({
        page: String(state.filesPage),
        size: String(state.filesSize),
        sortBy: 'createdAt',
        direction: 'desc'
      });
      const pageData = await apiFetch(`/api/v1/files?${params}`, { signal });
      if (!isLatestRequest(seq)) return;
      renderFoldersAndFiles([], pageData.items || [], pageData, (nextPage) => {
        state.filesPage = Math.max(0, nextPage);
        loadCurrentTab();
      });
    } else if (state.activeTab === 'shares') {
      const shares = await apiFetch('/api/v1/shares', { signal });
      if (!isLatestRequest(seq)) return;
      renderSharesList(Array.isArray(shares) ? shares : []);
    } else if (state.activeTab === 'search') {
      const q = state.searchQuery.trim();
      if (!q) {
        renderEmpty(
          'Search your cloud storage',
          'Type in the search bar above to find files and folders across your entire drive.'
        );
        return;
      }
      const params = new URLSearchParams({
        q,
        type: state.searchType,
        page: String(state.searchPage),
        size: String(state.filesSize)
      });
      const res = await apiFetch(`/api/v1/search?${params}`, { signal });
      if (!isLatestRequest(seq)) return;
      const filesPage = res.files || { items: [] };
      renderFoldersAndFiles(res.folders || [], filesPage.items || [], filesPage, (nextPage) => {
        state.searchPage = Math.max(0, nextPage);
        loadCurrentTab();
      });
    }
  } catch (error) {
    if (error.name === 'AbortError' || !isLatestRequest(seq)) {
      return;
    }
    dom.contentRegion.replaceChildren(
      el('div', { className: 'alert alert-error', text: error.message || 'Failed to load data.' })
    );
  }
}

function navigateToFolder(folderId) {
  state.activeTab = 'drive';
  state.currentFolderId = folderId;
  loadCurrentTab();
}

async function handleDownloadFile(file) {
  try {
    showToast(`Downloading "${file.originalName}"...`, 'info', 2000);
    const response = await apiFetch(`/api/v1/files/${file.id}/download`, { rawResponse: true });
    await triggerResponseDownload(response, file.originalName);
  } catch (error) {
    showToast(error.message || 'Download failed.', 'error');
  }
}

async function handleUploadFiles(fileList) {
  const files = Array.from(fileList || []);
  if (files.length === 0 || state.isUploading) {
    return;
  }
  state.isUploading = true;
  dom.uploadTriggerBtn.disabled = true;

  let uploadedCount = 0;
  for (const file of files) {
    try {
      const formData = new FormData();
      formData.append('file', file);
      const query = state.activeTab === 'drive' && state.currentFolderId
        ? `?folderId=${encodeURIComponent(state.currentFolderId)}`
        : '';
      await apiFetch(`/api/v1/files/upload${query}`, {
        method: 'POST',
        body: formData
      });
      uploadedCount += 1;
      showToast(`Uploaded "${file.name}"`, 'success');
    } catch (error) {
      if (error.status === 401) {
        break;
      }
      showToast(`Failed to upload "${file.name}": ${error.message}`, 'error', 5000);
    }
  }

  state.isUploading = false;
  dom.uploadTriggerBtn.disabled = false;
  dom.fileUploadInput.value = '';

  if (uploadedCount > 0) {
    await Promise.all([loadCurrentTab(), refreshStorageSummary()]);
  }
}

function openCreateFolderModal() {
  const alertBox = el('div', { className: 'alert hidden' });
  const input = el('input', {
    type: 'text',
    className: 'input',
    placeholder: 'e.g. Project Documents',
    required: true,
    maxLength: '255'
  });

  const submitBtn = el('button', { type: 'submit', className: 'btn btn-primary', text: 'Create Folder' });
  const cancelBtn = el('button', {
    type: 'button',
    className: 'btn btn-secondary',
    text: 'Cancel',
    onClick: closeModal
  });

  const form = el('form', {},
    alertBox,
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Folder name' }),
      input
    )
  );

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = input.value.trim();
    if (!name) {
      renderAlert(alertBox, 'Folder name is required.');
      return;
    }
    submitBtn.disabled = true;
    try {
      await apiFetch('/api/v1/folders', {
        method: 'POST',
        body: {
          name,
          parentId: state.activeTab === 'drive' ? state.currentFolderId : null
        }
      });
      closeModal();
      showToast(`Created folder "${name}"`, 'success');
      if (state.activeTab !== 'drive') {
        state.activeTab = 'drive';
        state.currentFolderId = null;
      }
      await Promise.all([loadCurrentTab(), refreshStorageSummary()]);
    } catch (error) {
      renderAlert(alertBox, error.message, error.fieldErrors);
    } finally {
      submitBtn.disabled = false;
    }
  });

  submitBtn.addEventListener('click', () => form.requestSubmit());

  openModal({
    title: 'New Folder',
    bodyNodes: [form],
    footerNodes: [cancelBtn, submitBtn]
  });
  setTimeout(() => input.focus(), 30);
}

async function fetchFolderDestinationOptions(excludeFolderId = null) {
  const options = [{ id: '', label: 'My Drive (Root)' }];
  const queue = [{ id: null, prefix: '' }];
  const visited = new Set();

  while (queue.length > 0 && options.length < 150) {
    const current = queue.shift();
    const path = current.id ? `/api/v1/folders/${current.id}` : '/api/v1/folders';
    const data = await apiFetch(path);
    const children = Array.isArray(data.folders) ? data.folders : [];
    for (const child of children) {
      if (child.id === excludeFolderId || visited.has(child.id)) {
        continue;
      }
      visited.add(child.id);
      const label = current.prefix ? `${current.prefix} / ${child.name}` : child.name;
      options.push({ id: child.id, label });
      queue.push({ id: child.id, prefix: label });
    }
  }
  return options;
}

async function openRenameMoveFileModal(file) {
  const alertBox = el('div', { className: 'alert hidden' });
  const nameInput = el('input', {
    type: 'text',
    className: 'input',
    value: file.originalName,
    required: true
  });
  const folderSelect = el('select', { className: 'select' },
    el('option', { value: file.folderId || '', text: 'Loading folders...' })
  );

  const submitBtn = el('button', { type: 'button', className: 'btn btn-primary', text: 'Save Changes' });
  const cancelBtn = el('button', {
    type: 'button',
    className: 'btn btn-secondary',
    text: 'Cancel',
    onClick: closeModal
  });

  const form = el('form', {},
    alertBox,
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'File name' }),
      nameInput
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Destination folder' }),
      folderSelect
    )
  );

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const nextName = nameInput.value.trim();
    if (!nextName) {
      renderAlert(alertBox, 'File name cannot be empty.');
      return;
    }
    const targetFolderId = folderSelect.value || null;
    const payload = {};
    if (nextName !== file.originalName) {
      payload.name = nextName;
    }
    if (targetFolderId !== (file.folderId || null)) {
      if (targetFolderId === null) {
        payload.moveToRoot = true;
      } else {
        payload.folderId = targetFolderId;
      }
    }
    if (Object.keys(payload).length === 0) {
      closeModal();
      return;
    }

    submitBtn.disabled = true;
    try {
      await apiFetch(`/api/v1/files/${file.id}`, {
        method: 'PATCH',
        body: payload
      });
      closeModal();
      showToast('File updated', 'success');
      await loadCurrentTab();
    } catch (error) {
      renderAlert(alertBox, error.message, error.fieldErrors);
    } finally {
      submitBtn.disabled = false;
    }
  });

  submitBtn.addEventListener('click', () => form.requestSubmit());

  openModal({
    title: 'Rename or Move File',
    bodyNodes: [form],
    footerNodes: [cancelBtn, submitBtn]
  });

  try {
    const folderOptions = await fetchFolderDestinationOptions(null);
    folderSelect.replaceChildren(
      ...folderOptions.map((opt) => {
        const optionEl = el('option', { value: opt.id, text: opt.label });
        if ((file.folderId || '') === opt.id) {
          optionEl.selected = true;
        }
        return optionEl;
      })
    );
  } catch {
    folderSelect.replaceChildren(el('option', { value: file.folderId || '', text: 'Keep current location' }));
  }
}

async function openRenameMoveFolderModal(folder) {
  const alertBox = el('div', { className: 'alert hidden' });
  const nameInput = el('input', {
    type: 'text',
    className: 'input',
    value: folder.name,
    required: true
  });
  const parentSelect = el('select', { className: 'select' },
    el('option', { value: folder.parentId || '', text: 'Loading folders...' })
  );

  const submitBtn = el('button', { type: 'button', className: 'btn btn-primary', text: 'Save Changes' });
  const cancelBtn = el('button', {
    type: 'button',
    className: 'btn btn-secondary',
    text: 'Cancel',
    onClick: closeModal
  });

  const form = el('form', {},
    alertBox,
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Folder name' }),
      nameInput
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Parent folder' }),
      parentSelect
    )
  );

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const nextName = nameInput.value.trim();
    if (!nextName) {
      renderAlert(alertBox, 'Folder name cannot be empty.');
      return;
    }
    const targetParentId = parentSelect.value || null;
    const payload = {};
    if (nextName !== folder.name) {
      payload.name = nextName;
    }
    if (targetParentId !== (folder.parentId || null)) {
      if (targetParentId === null) {
        payload.moveToRoot = true;
      } else {
        payload.parentId = targetParentId;
      }
    }
    if (Object.keys(payload).length === 0) {
      closeModal();
      return;
    }

    submitBtn.disabled = true;
    try {
      await apiFetch(`/api/v1/folders/${folder.id}`, {
        method: 'PATCH',
        body: payload
      });
      closeModal();
      showToast('Folder updated', 'success');
      await loadCurrentTab();
    } catch (error) {
      renderAlert(alertBox, error.message, error.fieldErrors);
    } finally {
      submitBtn.disabled = false;
    }
  });

  submitBtn.addEventListener('click', () => form.requestSubmit());

  openModal({
    title: 'Rename or Move Folder',
    bodyNodes: [form],
    footerNodes: [cancelBtn, submitBtn]
  });

  try {
    const folderOptions = await fetchFolderDestinationOptions(folder.id);
    parentSelect.replaceChildren(
      ...folderOptions.map((opt) => {
        const optionEl = el('option', { value: opt.id, text: opt.label });
        if ((folder.parentId || '') === opt.id) {
          optionEl.selected = true;
        }
        return optionEl;
      })
    );
  } catch {
    parentSelect.replaceChildren(el('option', { value: folder.parentId || '', text: 'Keep current location' }));
  }
}

function openCreateShareModal(file) {
  const alertBox = el('div', { className: 'alert hidden' });
  const passwordInput = el('input', {
    type: 'password',
    className: 'input',
    placeholder: 'Optional password protection',
    autocomplete: 'new-password'
  });
  const expiresInput = el('input', {
    type: 'datetime-local',
    className: 'input'
  });

  const resultContainer = el('div', { className: 'hidden' });
  const createBtn = el('button', { type: 'button', className: 'btn btn-primary', text: 'Create Share Link' });
  const closeBtn = el('button', {
    type: 'button',
    className: 'btn btn-secondary',
    text: 'Close',
    onClick: closeModal
  });

  const form = el('form', {},
    alertBox,
    el('p', {
      className: 'item-meta',
      style: 'margin-top:0;margin-bottom:14px;',
      text: `Create a shareable public link for "${file.originalName}".`
    }),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Password (optional)' }),
      passwordInput
    ),
    el('div', { className: 'form-group' },
      el('label', { className: 'form-label', text: 'Expiration date & time (optional)' }),
      expiresInput
    ),
    resultContainer
  );

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    renderAlert(alertBox, null);
    const body = { fileId: file.id };
    const passwordVal = passwordInput.value.trim();
    if (passwordVal) {
      body.password = passwordVal;
    }
    if (expiresInput.value) {
      const parsed = new Date(expiresInput.value);
      if (Number.isNaN(parsed.getTime()) || parsed.getTime() <= Date.now()) {
        renderAlert(alertBox, 'Expiration must be a valid future date and time.');
        return;
      }
      body.expiresAt = parsed.toISOString();
    }

    createBtn.disabled = true;
    try {
      const created = await apiFetch('/api/v1/shares', {
        method: 'POST',
        body
      });
      const publicUrl = buildPublicSharePageUrl(created.token);
      const urlInput = el('input', {
        type: 'text',
        className: 'input',
        readOnly: true,
        value: publicUrl
      });
      const copyBtn = el('button', {
        type: 'button',
        className: 'btn btn-primary',
        text: 'Copy',
        onClick: async () => {
          try {
            await copyTextToClipboard(publicUrl);
            showToast('Share link copied to clipboard!', 'success');
          } catch {
            showToast('Failed to copy automatically.', 'error');
          }
        }
      });

      resultContainer.className = 'form-group';
      resultContainer.replaceChildren(
        el('div', { className: 'alert alert-success', text: 'Share link ready!' }),
        el('label', { className: 'form-label', text: 'Public Share URL' }),
        el('div', { className: 'copy-row' }, urlInput, copyBtn)
      );
      createBtn.classList.add('hidden');
      showToast('Share link created', 'success');
    } catch (error) {
      renderAlert(alertBox, error.message, error.fieldErrors);
    } finally {
      createBtn.disabled = false;
    }
  });

  createBtn.addEventListener('click', () => form.requestSubmit());

  openModal({
    title: 'Share File',
    bodyNodes: [form],
    footerNodes: [closeBtn, createBtn]
  });
}

function openDeleteConfirmModal({ title, message, confirmLabel = 'Delete', onConfirm }) {
  const alertBox = el('div', { className: 'alert hidden' });
  const confirmBtn = el('button', {
    type: 'button',
    className: 'btn btn-danger',
    text: confirmLabel
  });
  const cancelBtn = el('button', {
    type: 'button',
    className: 'btn btn-secondary',
    text: 'Cancel',
    onClick: closeModal
  });

  confirmBtn.addEventListener('click', async () => {
    confirmBtn.disabled = true;
    try {
      await onConfirm();
      closeModal();
    } catch (error) {
      renderAlert(alertBox, error.message || 'Action failed.');
    } finally {
      confirmBtn.disabled = false;
    }
  });

  openModal({
    title,
    bodyNodes: [alertBox, el('p', { style: 'margin:0;', text: message })],
    footerNodes: [cancelBtn, confirmBtn]
  });
}

function showAuthenticatedApp(user) {
  state.user = user;
  state.activeTab = 'drive';
  state.currentFolderId = null;
  state.breadcrumbs = [];
  state.filesPage = 0;

  dom.userDisplayName.textContent = user.fullName || user.email;
  dom.userAvatar.textContent = (user.fullName || user.email || '?').trim().charAt(0).toUpperCase();

  dom.authView.classList.add('hidden');
  dom.appShell.classList.remove('hidden');

  return Promise.all([loadCurrentTab(), refreshStorageSummary()]);
}

function showAuthView() {
  if (searchTimer) {
    clearTimeout(searchTimer);
    searchTimer = null;
  }
  if (state.activeController) {
    state.activeController.abort();
    state.activeController = null;
  }
  state.requestSeq += 1;
  state.user = null;
  state.activeTab = 'drive';
  state.currentFolderId = null;
  state.breadcrumbs = [];
  state.searchQuery = '';
  dom.searchInput.value = '';
  dom.searchClearBtn?.classList.add('hidden');
  dom.contentRegion?.replaceChildren();
  dom.breadcrumbs?.replaceChildren();
  dom.searchPills?.replaceChildren();
  dom.searchPills?.classList.add('hidden');
  dom.quotaCategories?.replaceChildren();
  if (dom.quotaPercentLabel) dom.quotaPercentLabel.textContent = '0.0%';
  if (dom.quotaUsedLabel) dom.quotaUsedLabel.textContent = '0 B';
  if (dom.quotaTotalLabel) dom.quotaTotalLabel.textContent = 'of 0 B';
  if (dom.quotaBarFill) {
    dom.quotaBarFill.style.width = '0%';
    dom.quotaBarFill.classList.remove('near-limit');
  }
  if (dom.userDisplayName) dom.userDisplayName.textContent = '';
  if (dom.userAvatar) dom.userAvatar.textContent = '?';
  closeModal();
  openMobileSidebar(false);
  dom.appShell.classList.add('hidden');
  dom.authView.classList.remove('hidden');
}

function bindEvents() {
  const initialTheme = applyTheme(getPreferredTheme());
  updateThemeIcons(initialTheme);

  for (const btn of dom.themeButtons) {
    btn.addEventListener('click', () => {
      updateThemeIcons(toggleTheme());
    });
  }

  dom.mobileMenuBtn?.addEventListener('click', () => openMobileSidebar(true));
  dom.sidebarCloseBtn?.addEventListener('click', () => openMobileSidebar(false));
  dom.sidebarBackdrop?.addEventListener('click', () => openMobileSidebar(false));

  dom.modalCloseBtn?.addEventListener('click', closeModal);
  dom.modalBackdrop?.addEventListener('click', (e) => {
    if (e.target === dom.modalBackdrop) {
      closeModal();
    }
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && !dom.modalBackdrop?.classList.contains('hidden')) {
      closeModal();
    }
  });

  for (const navBtn of dom.navButtons) {
    navBtn.addEventListener('click', () => {
      const target = navBtn.getAttribute('data-nav');
      if (!target) return;
      state.activeTab = target;
      if (target === 'drive') {
        state.currentFolderId = null;
      } else if (target === 'files') {
        state.filesPage = 0;
      } else if (target === 'search') {
        state.searchPage = 0;
      }
      openMobileSidebar(false);
      loadCurrentTab();
    });
  }

  dom.viewGridBtn?.addEventListener('click', () => {
    setViewMode('grid');
    loadCurrentTab();
  });
  dom.viewListBtn?.addEventListener('click', () => {
    setViewMode('list');
    loadCurrentTab();
  });

  dom.newFolderBtn?.addEventListener('click', () => {
    openMobileSidebar(false);
    openCreateFolderModal();
  });

  dom.uploadTriggerBtn?.addEventListener('click', () => {
    openMobileSidebar(false);
    dom.fileUploadInput.click();
  });
  dom.dropzoneBrowseBtn?.addEventListener('click', () => dom.fileUploadInput.click());
  dom.fileUploadInput?.addEventListener('change', (e) => handleUploadFiles(e.target.files));

  if (dom.dropzone) {
    ['dragenter', 'dragover'].forEach((evt) => {
      dom.dropzone.addEventListener(evt, (e) => {
        e.preventDefault();
        dom.dropzone.classList.add('drag-active');
      });
    });
    ['dragleave', 'drop'].forEach((evt) => {
      dom.dropzone.addEventListener(evt, (e) => {
        e.preventDefault();
        dom.dropzone.classList.remove('drag-active');
      });
    });
    dom.dropzone.addEventListener('drop', (e) => {
      if (e.dataTransfer?.files?.length) {
        handleUploadFiles(e.dataTransfer.files);
      }
    });
  }

  dom.searchInput?.addEventListener('input', () => {
    const val = dom.searchInput.value;
    dom.searchClearBtn?.classList.toggle('hidden', val.length === 0);
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
      state.searchQuery = val.trim();
      state.searchPage = 0;
      if (state.searchQuery) {
        state.activeTab = 'search';
        loadCurrentTab();
      } else if (state.activeTab === 'search') {
        state.activeTab = 'drive';
        loadCurrentTab();
      }
    }, 300);
  });

  dom.searchInput?.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      clearTimeout(searchTimer);
      state.searchQuery = dom.searchInput.value.trim();
      state.searchPage = 0;
      if (state.searchQuery) {
        state.activeTab = 'search';
        loadCurrentTab();
      }
    }
  });

  dom.searchClearBtn?.addEventListener('click', () => {
    clearTimeout(searchTimer);
    dom.searchInput.value = '';
    dom.searchClearBtn.classList.add('hidden');
    state.searchQuery = '';
    if (state.activeTab === 'search') {
      state.activeTab = 'drive';
      loadCurrentTab();
    }
  });
}

bindEvents();

const authController = initAuthController({
  onAuthenticated: showAuthenticatedApp,
  onSignedOut: showAuthView
});

setUnauthorizedHandler(() => {
  showAuthView();
  authController.showSessionExpiredNotice();
});

authController.bootstrapSession();
