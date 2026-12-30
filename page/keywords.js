/**
 * Keywords, Popups, Related Topics & Tag Cloud Client Engine
 * Mobile-First Interactive Logic
 */

(function () {
  'use strict';

  // Global state
  let modalBackdrop = null;
  let kwModal = null;
  let cloudModal = null;
  let activeTagFilter = 'all';

  function init() {
    createModals();
    bindKeywordSpans();
    bindTagCloudTriggers();
    renderRelatedTopics();
    checkInitialHash();
    window.addEventListener('hashchange', checkInitialHash);
  }

  function checkInitialHash() {
    if (!window.location.hash) return;
    const anchorId = window.location.hash.substring(1);
    if (!anchorId) return;
    const targetEl = document.getElementById(anchorId);
    // Contents list entries: the browser has already put the section heading below the header, and :target
    // highlights it. Centering it as for keywords would visibly move the page a second time.
    if (targetEl && targetEl.tagName === 'H2' && document.querySelector('nav.toc')) return;
    if (targetEl) {
      setTimeout(() => {
        targetEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        const highlightEl = (targetEl.classList.contains('kw-anchor') && targetEl.parentElement) ? targetEl.parentElement : targetEl;
        highlightEl.classList.add('kw-highlight');
        setTimeout(() => highlightEl.classList.remove('kw-highlight'), 3000);
      }, 200);
    }
  }

  // ---------------------------------------------------------------------------
  // 1. MODAL DOM CREATION
  // ---------------------------------------------------------------------------
  function createModals() {
    if (document.getElementById('kw-modal-backdrop')) return;

    // Backdrop
    modalBackdrop = document.createElement('div');
    modalBackdrop.id = 'kw-modal-backdrop';
    modalBackdrop.className = 'kw-modal-backdrop';
    modalBackdrop.addEventListener('click', closeAllModals);
    document.body.appendChild(modalBackdrop);

    // Keyword Occurrences Modal
    kwModal = document.createElement('div');
    kwModal.id = 'kw-modal';
    kwModal.className = 'kw-modal';
    kwModal.setAttribute('role', 'dialog');
    kwModal.setAttribute('aria-modal', 'true');
    kwModal.innerHTML = `
      <div class="kw-sheet-handle"></div>
      <div class="kw-modal-header">
        <div class="kw-modal-title-wrap">
          <h2 class="kw-modal-title" id="kw-modal-title"># ${uiText('Schlagwort', 'Keyword')}</h2>
          <span class="kw-modal-badge" id="kw-modal-badge">${uiText('Thema', 'Topic')}</span>
        </div>
        <button class="kw-modal-close" id="kw-modal-close" aria-label="${uiText('Schließen', 'Close')}">✕</button>
      </div>
      <div class="kw-modal-body" id="kw-modal-body"></div>
    `;
    document.body.appendChild(kwModal);

    document.getElementById('kw-modal-close').addEventListener('click', closeAllModals);

    // Tag Cloud Modal
    cloudModal = document.createElement('div');
    cloudModal.id = 'kw-cloud-modal';
    cloudModal.className = 'kw-modal';
    cloudModal.setAttribute('role', 'dialog');
    cloudModal.setAttribute('aria-modal', 'true');
    cloudModal.innerHTML = `
      <div class="kw-sheet-handle"></div>
      <div class="kw-modal-header">
        <div class="kw-modal-title-wrap">
          <h2 class="kw-modal-title"># ${uiText('Schlagwörter & Themen', 'Keywords & Topics')}</h2>
        </div>
        <button class="kw-modal-close" id="kw-cloud-close" aria-label="${uiText('Schließen', 'Close')}">✕</button>
      </div>
      <div class="kw-modal-body" id="kw-cloud-body">
        <div class="kw-cloud-tabs" id="kw-cloud-tabs">
          <button class="kw-cloud-tab is-active" data-cat="all">${uiText('Alle', 'All')}</button>
          <button class="kw-cloud-tab" data-cat="topic">${uiText('Themen', 'Topics')}</button>
          <button class="kw-cloud-tab" data-cat="function">${uiText('Rechner &amp; Tools', 'Calculators &amp; Tools')}</button>
          <button class="kw-cloud-tab" data-cat="object">${uiText('Bauteile &amp; Physik', 'Components &amp; Physics')}</button>
        </div>
        <div class="search-container" style="margin-bottom: 14px;">
          <input type="text" id="kw-cloud-search" class="search-input" placeholder="${uiText('Schlagwort filtern...', 'Filter keywords...')}" autocomplete="off">
        </div>
        <div class="kw-cloud-wrap" id="kw-cloud-tags"></div>
      </div>
    `;
    document.body.appendChild(cloudModal);

    document.getElementById('kw-cloud-close').addEventListener('click', closeAllModals);

    // Tag cloud category tabs
    const tabs = cloudModal.querySelectorAll('.kw-cloud-tab');
    tabs.forEach(tab => {
      tab.addEventListener('click', () => {
        tabs.forEach(t => t.classList.remove('is-active'));
        tab.classList.add('is-active');
        activeTagFilter = tab.dataset.cat;
        renderTagCloudContent();
      });
    });

    // Tag cloud search filter
    const searchInput = document.getElementById('kw-cloud-search');
    if (searchInput) {
      searchInput.addEventListener('input', () => {
        renderTagCloudContent(searchInput.value.trim().toLowerCase());
      });
    }

    // Escape key closes modal
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') closeAllModals();
    });
  }

  function openModal(modal) {
    if (!modalBackdrop || !modal) return;
    closeAllModals();
    modalBackdrop.classList.add('is-active');
    modal.classList.add('is-active');
    document.body.style.overflow = 'hidden'; // Prevent background scroll
    document.documentElement.style.overflow = 'hidden';
  }

  function closeAllModals() {
    if (modalBackdrop) modalBackdrop.classList.remove('is-active');
    if (kwModal) kwModal.classList.remove('is-active');
    if (cloudModal) cloudModal.classList.remove('is-active');
    document.body.style.overflow = '';
    document.documentElement.style.overflow = '';
  }

  // ---------------------------------------------------------------------------
  // 2. INLINE KEYWORDS BINDING
  // ---------------------------------------------------------------------------
  function bindKeywordSpans() {
    const spans = document.querySelectorAll('span.kw:not(.kw-anchor), span[keyword]:not(.kw-anchor)');
    spans.forEach(span => {
      if (!span.textContent.trim()) return;
      span.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopPropagation();
        const kw = span.getAttribute('keyword') || span.textContent.trim();
        openKeywordPopup(kw);
      });
    });
  }

  // ---------------------------------------------------------------------------
  // 3. KEYWORD POPUP RENDERING (ONLY DESCRIBING PAGES)
  // ---------------------------------------------------------------------------
  function openKeywordPopup(keyword) {
    if (typeof KEYWORDS_DATA === 'undefined' || !KEYWORDS_DATA.keywords) {
      console.warn('KEYWORDS_DATA not loaded yet');
      return;
    }

    const data = KEYWORDS_DATA.keywords[keyword];
    if (!data) {
      console.warn('Keyword not found in index:', keyword);
      return;
    }

    const titleEl = document.getElementById('kw-modal-title');
    const badgeEl = document.getElementById('kw-modal-badge');
    const bodyEl = document.getElementById('kw-modal-body');

    titleEl.textContent = '#' + keyword;

    let catLabel = uiText('Thema', 'Topic');
    if (data.toolType === 'rechner') {
      catLabel = uiText('Rechner', 'Calculator');
    } else if (data.toolType === 'diagramm') {
      catLabel = uiText('Diagramm', 'Diagram');
    } else {
      const catInfo = KEYWORDS_DATA.categories[data.category];
      if (catInfo) catLabel = catInfo.label;
    }

    badgeEl.textContent = catLabel;
    badgeEl.className = 'kw-modal-badge kw-badge-' + data.category;

    // Use describingPages so only authoritative pages describing this keyword are shown
    const targetPages = (data.describingPages && data.describingPages.length > 0)
      ? data.describingPages
      : (data.occurrences || []);

    // Group describing pages by topCategory
    const groups = {};
    targetPages.forEach(item => {
      const cat = item.topCategory || uiText('Hauptseite', 'Main page');
      if (!groups[cat]) groups[cat] = [];
      groups[cat].push(item);
    });

    let html = `<div style="font-size: 0.85rem; color: #64748b; margin-bottom: 12px; font-weight: 600; letter-spacing: 0.02em;">${uiText('Ausführliche Beschreibung &amp; Inhalte:', 'Detailed description &amp; content:')}</div>`;

    // Groups follow the order of the site's <keywords><category> elements; the list is absent without them.
    const pageCategories = KEYWORDS_DATA.pageCategories || [];
    const preferredOrder = [...pageCategories.map(c => c.name), uiText('Allgemein', 'General'), uiText('Hauptseite', 'Main page')];
    const sortedCats = Object.keys(groups).sort((a, b) => {
      const idxA = preferredOrder.indexOf(a);
      const idxB = preferredOrder.indexOf(b);
      return (idxA !== -1 ? idxA : 99) - (idxB !== -1 ? idxB : 99);
    });

    sortedCats.forEach(catName => {
      const items = groups[catName];
      const color = (pageCategories.find(c => c.name === catName) || {}).color;
      html += `<div class="kw-group" data-cat="${escapeHtml(catName)}"${color ? ` style="--kw-group-color: ${escapeHtml(color)}"` : ''}>`;
      html += `<div class="kw-group-title">${escapeHtml(catName)} (${items.length})</div>`;

      items.forEach(item => {
        const root = (typeof pathToRoot !== 'undefined') ? pathToRoot : '/';
        const pageUrl = formatPageUrl(root, item.page, item.anchor);

        let isCurrent = false;
        if (typeof pathToThis !== 'undefined' && pathToThis) {
          isCurrent = (item.page === pathToThis);
        }

        html += `
          <a href="${pageUrl}" class="kw-item-card" data-anchor="${escapeHtml(item.anchor || '')}">
            <div class="kw-item-breadcrumbs">
              ${escapeHtml(item.breadcrumbs)}
              ${isCurrent ? ` <span style="color: #0284c7; font-weight: 700;">${uiText('(Hier auf dieser Seite)', '(On this page)')}</span>` : ''}
            </div>
            <div class="kw-item-title">${escapeHtml(item.title)}</div>
            ${item.description ? `<p class="kw-item-desc">${escapeHtml(item.description)}</p>` : ''}
          </a>
        `;
      });
      html += `</div>`;
    });

    bodyEl.innerHTML = html;

    // Click handler on item cards: if link is on current page, smooth scroll to anchor
    bodyEl.querySelectorAll('.kw-item-card').forEach(card => {
      card.addEventListener('click', (e) => {
        const href = card.getAttribute('href');
        const hashIdx = href.indexOf('#');
        if (hashIdx !== -1) {
          const anchorId = href.substring(hashIdx + 1);

          let isSamePage = false;
          try {
            const urlObj = new URL(href, window.location.href);
            const currentPathNorm = window.location.pathname.replace(/\/+$/, '') + '/';
            const targetPathNorm = urlObj.pathname.replace(/\/+$/, '') + '/';
            isSamePage = (currentPathNorm === targetPathNorm);
          } catch (_) {
            isSamePage = href.startsWith('#');
          }

          if (isSamePage) {
            const targetEl = document.getElementById(anchorId);
            if (targetEl) {
              e.preventDefault();
              closeAllModals();
              targetEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
              targetEl.classList.add('kw-highlight');
              setTimeout(() => targetEl.classList.remove('kw-highlight'), 3000);
              if (history.pushState) {
                history.pushState(null, null, '#' + anchorId);
              }
            }
          } else {
            closeAllModals();
          }
        }
      });
    });

    openModal(kwModal);
  }

  // ---------------------------------------------------------------------------
  // 4. TAG CLOUD RENDERING
  // ---------------------------------------------------------------------------
  function bindTagCloudTriggers() {
    const trigger = document.getElementById('tagcloud-toggle');
    if (trigger) {
      trigger.addEventListener('click', (e) => {
        e.preventDefault();
        openTagCloud();
      });
    }

    // Also bind any element with class 'open-tag-cloud'
    document.querySelectorAll('.open-tag-cloud').forEach(el => {
      el.addEventListener('click', (e) => {
        e.preventDefault();
        if (typeof closeSidebar === 'function') closeSidebar();
        openTagCloud();
      });
    });
  }

  function openTagCloud() {
    renderTagCloudContent();
    openModal(cloudModal);
  }

  function renderTagCloudContent(query = '') {
    if (typeof KEYWORDS_DATA === 'undefined' || !KEYWORDS_DATA.keywords) return;

    const tagsContainer = document.getElementById('kw-cloud-tags');
    if (!tagsContainer) return;

    let keywordsList = Object.keys(KEYWORDS_DATA.keywords).map(kw => ({
      name: kw,
      ...KEYWORDS_DATA.keywords[kw]
    }));

    // Filter by category
    if (activeTagFilter !== 'all') {
      keywordsList = keywordsList.filter(k => k.category === activeTagFilter);
    }

    // Filter by search query
    if (query) {
      keywordsList = keywordsList.filter(k => k.name.toLowerCase().includes(query));
    }

    if (keywordsList.length === 0) {
      tagsContainer.innerHTML = `<p style="color: #94a3b8; text-align: center; width: 100%; padding: 20px;">${uiText('Keine Einträge gefunden.', 'No entries found.')}</p>`;
      return;
    }

    // Sort alphabetically for clean overview
    keywordsList.sort((a, b) => a.name.localeCompare(b.name, uiText('de', 'en')));

    let html = '';
    keywordsList.forEach(k => {
      let icon = '';
      if (k.toolType === 'rechner') {
        icon = ' 🧮';
      } else if (k.toolType === 'diagramm') {
        icon = ' 📈';
      }

      html += `
        <span class="kw kw-cloud-tag" keyword="${escapeHtml(k.name)}" category="${escapeHtml(k.category)}" title="${k.describingPages ? k.describingPages.length : 1} ${uiText('Seite(n)', 'page(s)')}">
          ${escapeHtml(k.name)}${icon}
        </span>
      `;
    });

    tagsContainer.innerHTML = html;

    // Attach click handlers
    tagsContainer.querySelectorAll('.kw-cloud-tag').forEach(tag => {
      tag.addEventListener('click', () => {
        const kw = tag.getAttribute('keyword');
        openKeywordPopup(kw);
      });
    });
  }

  // ---------------------------------------------------------------------------
  // 5. RELATED TOPICS RENDERING AT BOTTOM OF PAGE
  // ---------------------------------------------------------------------------
  function renderRelatedTopics() {
    const container = document.getElementById('related-topics');
    if (!container) return;

    if (typeof KEYWORDS_DATA === 'undefined' || !KEYWORDS_DATA.related) return;

    const currentKey = (typeof pathToThis !== 'undefined') ? pathToThis : '';
    const relatedList = KEYWORDS_DATA.related[currentKey];

    if (!relatedList || relatedList.length === 0) {
      container.style.display = 'none';
      return;
    }

    const root = (typeof pathToRoot !== 'undefined') ? pathToRoot : '/';

    let html = `
      <div class="related-topics-header">
        <h2 class="related-topics-title">${uiText('Ähnliche Themen &amp; Rechner', 'Related Topics &amp; Tools')}</h2>
        <p class="related-topics-subtitle">${uiText('Automatisch ermittelt anhand gemeinsamer Schlagworte', 'Automatically selected by shared keywords')}</p>
      </div>
      <div class="related-grid">
    `;

    relatedList.forEach(item => {
      const pageUrl = formatPageUrl(root, item.link, '');
      const imgUrl = item.img ? (root + item.img) : (root + 'pics/auto-mit-energielinien-vor-kurve.chatgpt.pn.webp');

      html += `
        <a href="${pageUrl}" class="related-card">
          <div class="related-img-wrap">
            <img src="${imgUrl}" alt="${escapeHtml(item.title)}" class="related-img" loading="lazy">
          </div>
          <div class="related-content">
            <h3 class="related-card-title">${escapeHtml(item.title)}</h3>
            ${item.description ? `<p class="related-card-desc">${escapeHtml(item.description)}</p>` : ''}
            <div class="related-tags">
              ${item.shared.map(s => `<span class="related-tag-pill">#${escapeHtml(s)}</span>`).join('')}
            </div>
          </div>
        </a>
      `;
    });

    html += `</div>`;
    container.innerHTML = html;
  }

  // ---------------------------------------------------------------------------
  // HELPER FUNCTIONS
  // ---------------------------------------------------------------------------
  function formatPageUrl(root, link, anchor) {
    let url = root;
    if (link.endsWith('index.html')) {
      if (link === 'index.html') {
        url = root;
      } else {
        url = root + link.slice(0, -'index.html'.length).replace(/\/+$/, '') + '/';
      }
    } else {
      url = root + link;
    }
    if (anchor) {
      url += '#' + anchor;
    }
    return url;
  }

  function escapeHtml(str) {
    if (!str) return '';
    return str
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  // Self-initialize when DOM is ready
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
