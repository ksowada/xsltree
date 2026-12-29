
function shortenLink(link) {
    if (link.endsWith('index.html')) {
        if (link === 'index.html') return pathToRoot // no trailing / for index.html
        return pathToRoot + link.slice(0, -'index.html'.length).replace(/\/+$/, '') + '/';
    }
    // use pathToRoot to create non-relative link
    // use trailing slash for unity with server without redirects
    return pathToRoot + link + '/';
}

// German unless the generated page declares English via uiLanguage (from the site's <locale>).
// Shared with keywords.js and site-search.js.
function uiText(german, english) {
    return typeof uiLanguage !== 'undefined' && uiLanguage === 'en' ? english : german;
}

/* ==========================================================================
   2. SESSION STORAGE MANAGEMENT
   ========================================================================== */
const STORAGE_KEY_EXPANDED = "expandedNodeIds";
const STORAGE_KEY_ACTIVE = "sidebar_active_node";

function getExpandedNodes() {
    try {
        const data = sessionStorage.getItem(STORAGE_KEY_EXPANDED);
        return data ? JSON.parse(data) : [];
    } catch (e) {
        return [];
    }
}

function saveExpandedNodes(nodesArray) {
    try {
        sessionStorage.setItem(STORAGE_KEY_EXPANDED, JSON.stringify(nodesArray));
    } catch (e) {}
}

function toggleNodeStorage(nodeId) {
    let expanded = getExpandedNodes();
    if (expanded.includes(nodeId)) {
        expanded = expanded.filter(id => id !== nodeId);
    } else {
        expanded.push(nodeId);
    }
    saveExpandedNodes(expanded);
}

function getActiveNode() {
    return sessionStorage.getItem(STORAGE_KEY_ACTIVE);
}

function setActiveNode(nodeId) {
    sessionStorage.setItem(STORAGE_KEY_ACTIVE, nodeId);
}

/* ==========================================================================
   3. RECURSIVE TREE GENERATOR
   ========================================================================== */
function createTreeNav(items) {
    const ul = document.createElement('ul');
    const expandedNodes = getExpandedNodes();
    const activeNodeId = getActiveNode();
    const iconEn = false;

    items.forEach(item => {
        const li = document.createElement('li');
        li.className = 'tree-node';
        li.dataset.id = item.id;
        li.dataset.title = navigationTitle(item).toLowerCase();

        const row = document.createElement('div');
        row.className = 'item-row';
        if (item.id === activeNodeId) {
            row.classList.add('is-active');
        }

        // Left Link Area (Text / Icon click)
        const a = document.createElement('a');
        a.className = 'item-link';
        a.href = shortenLink(item.link) || '#';

        // 20x20 Image Icon Rendering
        if (iconEn) {
            if (item.icon) {
                const img = document.createElement('img');
                img.src = item.icon;
                img.className = 'item-icon';
                img.alt = '';
                a.appendChild(img);
            } else {
                const placeholder = document.createElement('span');
                placeholder.className = 'item-icon-placeholder';
                a.appendChild(placeholder);
            }
        }
        const textSpan = document.createElement('span');
        textSpan.className = 'item-text';
        textSpan.textContent = navigationTitle(item);
        a.appendChild(textSpan);

        // Click Handler: Mark Active & Navigate
        a.addEventListener('click', () => {
            document.querySelectorAll('.item-row.is-active').forEach(el => el.classList.remove('is-active'));
            row.classList.add('is-active');
            setActiveNode(item.id);

            if (window.innerWidth < 1024) {
                closeSidebar();
            }
        });

        row.appendChild(a);

        // Right Toggle Button for Submenu (Accordion)
        if (item.children && item.children.length > 0) {
            const toggleBtn = document.createElement('button');
            toggleBtn.className = 'toggle-btn';
            toggleBtn.setAttribute('aria-label', `${navigationTitle(item)} ${uiText('Untermenü umschalten', 'toggle submenu')}`);
            toggleBtn.innerHTML = '<span class="arrow-icon"></span>';

            toggleBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                li.classList.toggle('is-expanded');
                toggleNodeStorage(item.id);
            });

            row.appendChild(toggleBtn);

            const submenuDiv = document.createElement('div');
            submenuDiv.className = 'submenu';
            submenuDiv.appendChild(createTreeNav(item.children));

            li.appendChild(row);
            li.appendChild(submenuDiv);

            // Restore expanded state
            if (expandedNodes.includes(item.id)) {
                li.classList.add('is-expanded');
            }
        } else {
            li.appendChild(row);
        }

        ul.appendChild(li);
    });

    return ul;
}

function autoExpandActivePath() {
    const activeNodeId = getActiveNode();
    if (!activeNodeId) return;

    const activeLi = document.querySelector(`.tree-node[data-id="${activeNodeId}"]`);
    if (activeLi) {
        let parent = activeLi.parentElement;
        let expandedNodes = getExpandedNodes();

        while (parent) {
            if (parent.classList && parent.classList.contains('tree-node')) {
                parent.classList.add('is-expanded');
                const parentId = parent.dataset.id;
                if (parentId && !expandedNodes.includes(parentId)) {
                    expandedNodes.push(parentId);
                }
            }
            parent = parent.parentElement;
        }
        saveExpandedNodes(expandedNodes);
    }
}

/* ==========================================================================
   4. REALTIME SEARCH & FILTER LOGIC
   ========================================================================== */
function initSearch() {
    const searchInput = document.getElementById('menu-search');
    if (!searchInput) return;

    searchInput.addEventListener('input', (e) => {
        const query = e.target.value.toLowerCase().trim();
        const allNodes = Array.from(document.querySelectorAll('.tree-node'));

        // 1. Suche geleert -> Zustand wiederherstellen
        if (!query) {
            allNodes.forEach(node => {
                node.classList.remove('is-hidden');
            });

            const expandedNodes = getExpandedNodes();
            allNodes.forEach(node => {
                if (expandedNodes.includes(node.dataset.id)) {
                    node.classList.add('is-expanded');
                } else {
                    node.classList.remove('is-expanded');
                }
            });
            return;
        }

        // 2. Alle Knoten temporär ausblenden
        allNodes.forEach(node => {
            node.classList.add('is-hidden');
        });

        // 3. Bottom-Up Matching: Treffer + alle Eltern anzeigen & aufklappen
        allNodes.forEach(node => {
            const title = node.dataset.title || '';

            if (title.includes(query)) {
                // Treffer selbst einblenden
                node.classList.remove('is-hidden');

                // Eltern-Hierarchie nach oben durchlaufen, einblenden & aufklappen
                let current = node.parentElement;
                while (current) {
                    if (current.classList && current.classList.contains('tree-node')) {
                        current.classList.remove('is-hidden');
                        current.classList.add('is-expanded');
                    }
                    current = current.parentElement;
                }
            }
        });
    });
}

/* ==========================================================================
   5. SIDEBAR DRAWER CONTROLLER
   ========================================================================== */
const sidebar = document.getElementById('sidebar');
const backdrop = document.getElementById('backdrop');
const toggleBtn = document.getElementById('sidebar-toggle');
const closeBtn = document.getElementById('sidebar-close');

function openSidebar() {
    sidebar.classList.add('is-open');
    backdrop.classList.add('is-open');
    document.body.style.overflow = 'hidden';
}

function closeSidebar() {
    sidebar.classList.remove('is-open');
    backdrop.classList.remove('is-open');
    document.body.style.overflow = '';
}

toggleBtn.addEventListener('click', openSidebar);
closeBtn.addEventListener('click', closeSidebar);
backdrop.addEventListener('click', closeSidebar);

function isMenuItem(item) {
    if (!item || typeof item !== 'object' || Array.isArray(item)
            || typeof item.title !== 'string' || typeof item.link !== 'string'
            || ('navtitle' in item && typeof item.navtitle !== 'string')) {
        return false;
    }
    return !('children' in item) || (Array.isArray(item.children) && item.children.every(isMenuItem));
}

// Older navigation JSON may omit navtitle; blank values also fall back to title.
function navigationTitle(item) {
    return typeof item.navtitle === 'string' && item.navtitle.trim() !== ''
        ? item.navtitle.trim()
        : item.title;
}

function isMenuData(data) {
    return Array.isArray(data) && data.every(isMenuItem);
}

async function loadMenuData() {
    const menuUrl = document.querySelector('script[data-menu-url]')?.dataset.menuUrl;
    if (!menuUrl) {
        console.error('Navigation data URL is missing from the shared header script.');
        return null;
    }

    try {
        const response = await fetch(menuUrl);
        if (!response.ok) {
            throw new Error(`HTTP ${response.status} ${response.statusText}`);
        }
        const data = await response.json();
        if (!isMenuData(data)) {
            throw new Error('Navigation JSON has an unexpected structure.');
        }
        return data;
    } catch (error) {
        console.error(`Unable to load navigation data from "${menuUrl}".`, error);
        return null;
    }
}

/* ==========================================================================
   6. INITIALIZATION
   ========================================================================== */
document.addEventListener('DOMContentLoaded', () => {
    loadMenuData().then(menuData => {
        if (!menuData) return;

        const treeRoot = document.getElementById('tree-root');
        if (treeRoot) {
            // 1. Hauptkategorien aus den Kindern der Startseite aufbauen
            let items = [];
            if (menuData[0] && menuData[0].children) {
                items = [...menuData[0].children];
            } else {
                items = [...menuData];
            }

            // 2. Weitere Root-Seiten (Sitemap, Impressum, Datenschutz, Kontakt) einbinden, 404 ausschließen
            const rootExtraPages = menuData.slice(1).filter(p => p.link !== '404.html' && !p.link.includes('404'));
            items = items.concat(rootExtraPages);

            treeRoot.appendChild(createTreeNav(items));
            autoExpandActivePath();
            initSearch();
        }

        buildPageNavigation(menuData);
    }).catch(error => {
        console.error('Unable to initialize page navigation.', error);
    });
});
/* ==========================================================================
   6. IN-PAGE-NAVIGATION
   ========================================================================== */
// Helper: Traversiert den Baum, flacht ihn ab und speichert Eltern-Referenzen
function flattenMenu(items, parent = null, flatList = []) {
  items.forEach(item => {
    const node = { title: navigationTitle(item), link: item.link, parent: parent };
    flatList.push(node);

    if (item.children && item.children.length > 0) {
      flattenMenu(item.children, node, flatList);
    }
  });
  return flatList;
}

// 3. Untere Seiten-Navigation (Vorherige | Übergeordnete | Nächste)
function buildPageNavigation(data) {
  const pageNavContainer = document.getElementById('pageNav');
  if (!pageNavContainer) return;

  const flatList = flattenMenu(data);
  const currentPath = pathToThis;

    // Aktuelle Seite über 'link' anstelle von 'url' finden
    let currentIndex = flatList.findIndex(item => item.link === currentPath);
    if (currentIndex === -1) {
        currentIndex = flatList.findIndex(item => item.link === '/');
    }

    if (currentIndex === -1) return;

    const currentItem = flatList[currentIndex];
    const prevItem = flatList[currentIndex - 1] || null;
    const nextItem = flatList[currentIndex + 1] || null;
    const parentItem = currentItem.parent;

    const createLink = (item, arrow, label) => {
        if (!item) {
            const span = document.createElement('span');
            span.className = 'nav-placeholder';
            return span;
        }
        const a = document.createElement('a');
        a.href = shortenLink(item.link);
        const indicator = document.createElement('span');
        indicator.className = 'page-nav-arrow';
        indicator.setAttribute('aria-hidden', 'true');
        indicator.textContent = arrow;
        const description = document.createElement('span');
        description.className = 'page-nav-label';
        description.textContent = `${label} ${item.title}`;
        a.append(indicator, description);
        return a;
    };

    pageNavContainer.appendChild(createLink(prevItem, '←', uiText('Vorherige:', 'Previous:')));
    pageNavContainer.appendChild(createLink(parentItem, '↑', uiText('Übergeordnet:', 'Up:')));
    pageNavContainer.appendChild(createLink(nextItem, '→', uiText('Nächste:', 'Next:')));
}
