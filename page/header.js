
function shortenLink(link) {
    if (link.endsWith('index.html')) {
        if (link === 'index.html') return pathToRoot // no trailing / for index.html
        return pathToRoot + link.slice(0, -'index.html'.length).replace(/\/+$/, '') + '/';
    }
    // use pathToRoot to create non-relative link
    // use trailing slash for unity with server without redirects
    return pathToRoot + link + '/';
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
        li.dataset.title = item.title.toLowerCase();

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
        textSpan.textContent = item.title;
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
            toggleBtn.setAttribute('aria-label', `${item.title} Untermenü umschalten`);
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

/* ==========================================================================
   6. INITIALIZATION
   ========================================================================== */
document.addEventListener('DOMContentLoaded', () => {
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
});
/* ==========================================================================
   6. IN-PAGE-NAVIGATION
   ========================================================================== */
// Helper: Traversiert den Baum, flacht ihn ab und speichert Eltern-Referenzen
function flattenMenu(items, parent = null, flatList = []) {
  items.forEach(item => {
    const node = { title: item.title, link: item.link, parent: parent };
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

    const createLink = (item, prefix) => {
        if (!item) {
            const span = document.createElement('span');
            span.className = 'nav-placeholder';
            return span;
        }
        const a = document.createElement('a');
        a.href = shortenLink(item.link);
        a.textContent = `${prefix} ${item.title}`;
        return a;
    };

    pageNavContainer.appendChild(createLink(prevItem, '← Vorherige:'));
    pageNavContainer.appendChild(createLink(parentItem, '↑ Übergeordnet:'));
    pageNavContainer.appendChild(createLink(nextItem, 'Nächste: →'));
}
// Hilfsfunktion: Findet den Pfad vom Root-Knoten bis zum aktuellen Link
function findPathInTree(nodes, targetLink, currentPath = []) {
    for (const node of nodes) {
        const newPath = [...currentPath, node];

        if (node.link === targetLink) {
            return newPath; // Ziel gefunden!
        }

        // Kinder-Array prüfen (passe 'children' an deinen Eigenschaftsnamen an)
        const children = node.children || node.subitems || node.items;
        if (children && children.length > 0) {
            const result = findPathInTree(children, targetLink, newPath);
            if (result) return result;
        }
    }
    return null;
}

function buildBreadcrumbs(data) {
    const breadcrumbContainer = document.getElementById('breadcrumbNav');
    if (!breadcrumbContainer) return;

    // 1. Pfad im un-geflachteten Menübaum suchen
    const breadcrumbs = findPathInTree(data, pathToThis) || [];

    // 2. Home am Anfang ergänzen, falls nicht vorhanden
    // if (!breadcrumbs.some(item => item.link === '/')) {
    //     breadcrumbs.unshift({ title: 'Home', link: '/' });
    // }

    // 3. HTML rendern
    const itemsHTML = breadcrumbs.map((item, index) => {
        const isLast = index === breadcrumbs.length - 1;
        const title = item.title || item.name || 'Unbenannt';

        if (isLast) {
            return `<li class="breadcrumb-item active" aria-current="page">${title}</li>`;
        }

        return `<li class="breadcrumb-item"><a href="${shortenLink(item.link)}">${title}</a></li>`;
    }).join('<span class="separator"> / </span>');

    breadcrumbContainer.innerHTML = `<nav aria-label="Breadcrumb"><ol class="breadcrumb">${itemsHTML}</ol></nav>`;
}
// 4. Initialisierung & Click-Outside Handhabung
document.addEventListener('DOMContentLoaded', () => {
    const navMenu = document.getElementById('navMenu');
    const toggleBtn = document.getElementById('menuToggle');
    const siteHeader = document.querySelector('.site-header');

    // Seiten-Navigation unten generieren
    buildPageNavigation(menuData);
    buildBreadcrumbs(menuData);
});