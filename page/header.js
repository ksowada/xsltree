// 1. JSON-Struktur direkt im Script hinterlegt
// const menuData = [
//   { "title": "Home", "url": "/" },
//   { 
//     "title": "Leistungen", "url": "#", 
//     "children": [
//       { "title": "Webdesign", "url": "/webdesign" },
//       { "title": "SEO", "url": "/seo" },
//       { "title": "Hosting", "url": "/hosting" }
//     ] 
//   },
//   { "title": "Über uns", "url": "/about" },
//   { "title": "Kontakt", "url": "/kontakt" }
// ];

// SessionStorage Helpers
const STORAGE_KEY_EXPANDED = "sidebar_expanded_nodes";
const STORAGE_KEY_ACTIVE = "sidebar_active_link";

function getExpandedNodes() {
    try {
        return new Set(JSON.parse(sessionStorage.getItem(STORAGE_KEY_EXPANDED) || "[]"));
    } catch (e) {
        return new Set();
    }
}

function saveExpandedNodes(expandedSet) {
    sessionStorage.setItem(STORAGE_KEY_EXPANDED, JSON.stringify(Array.from(expandedSet)));
}

function setNodeExpandedState(nodeId, isExpanded) {
    const expandedSet = getExpandedNodes();
    if (isExpanded) {
        expandedSet.add(nodeId);
    } else {
        expandedSet.delete(nodeId);
    }
    saveExpandedNodes(expandedSet);
}

function getActiveLink() {
    return window.location.hash || sessionStorage.getItem(STORAGE_KEY_ACTIVE) || "#dashboard";
}

function setActiveLink(link) {
    sessionStorage.setItem(STORAGE_KEY_ACTIVE, link);
}

// DOM References
const sidebarDrawer = document.getElementById('sidebar-drawer');
const sidebarBackdrop = document.getElementById('sidebar-backdrop');
const sidebarToggleBtn = document.getElementById('sidebar-toggle');
const sidebarCloseBtn = document.getElementById('sidebar-close');
const sidebarTreeRoot = document.getElementById('sidebar-tree-root');
const searchInput = document.getElementById('sidebar-search-input');


// Sidebar Off-Canvas Open/Close Controls
function openSidebar() {
    sidebarDrawer.classList.add('is-open');
    sidebarBackdrop.classList.add('is-active');
    sidebarToggleBtn.setAttribute('aria-expanded', 'true');
    document.body.style.overflow = 'hidden';
}

function closeSidebar() {
    sidebarDrawer.classList.remove('is-open');
    sidebarBackdrop.classList.remove('is-active');
    sidebarToggleBtn.setAttribute('aria-expanded', 'false');
    document.body.style.overflow = '';
}

sidebarToggleBtn.addEventListener('click', () => {
    sidebarDrawer.classList.contains('is-open') ? closeSidebar() : openSidebar();
});

sidebarCloseBtn.addEventListener('click', closeSidebar);
sidebarBackdrop.addEventListener('click', closeSidebar);

document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && sidebarDrawer.classList.contains('is-open')) {
        closeSidebar();
    }
});


/**
 * Finds and expands parent nodes if a child is active
 */
function ensureParentsExpanded(items, targetLink, parentPath = []) {
    for (const item of items) {
        const currentPath = [...parentPath, item.id];
        if (item.link === targetLink) {
            const expandedSet = getExpandedNodes();
            parentPath.forEach(id => expandedSet.add(id));
            saveExpandedNodes(expandedSet);
            return true;
        }
        if (item.children && item.children.length > 0) {
            if (ensureParentsExpanded(item.children, targetLink, currentPath)) {
                return true;
            }
        }
    }
    return false;
}

/**
 * Main Recursive Function to build DOM elements from JSON
 */
function createTree(items, level = 0) {
    const container = document.createElement('div');
    container.className = 'menu-tree';

    const expandedSet = getExpandedNodes();
    const currentActiveLink = getActiveLink();

    items.forEach(item => {
        const hasChildren = item.children && item.children.length > 0;
        const isExpanded = expandedSet.has(item.id);
        const isActive = (item.link === currentActiveLink);

        const itemWrapper = document.createElement('div');
        itemWrapper.className = 'menu-item-wrapper';
        itemWrapper.setAttribute('data-title', item.title.toLowerCase());

        // Row container
        const row = document.createElement('div');
        row.className = `menu-item-row ${isActive ? 'is-active' : ''}`;
        row.setAttribute('data-node-id', item.id);

        // 1. Text Link Target (<a href="...">)
        const linkBtn = document.createElement('a');
        linkBtn.className = 'menu-link-target';
        linkBtn.href = (pathToRoot + item.link) || '#';

        // Calculate left padding for indentation
        const paddingLeft = 12 + (level * 16);
        linkBtn.style.paddingLeft = `${paddingLeft}px`;

        // Render Image Icon (<img src="...">) or Bullet
        if (item.icon) {
            const imgEl = document.createElement('img');
            imgEl.src = item.icon;
            imgEl.alt = "";
            imgEl.className = 'menu-icon-img';
            linkBtn.appendChild(imgEl);
        } else if (level > 0) {
            const bullet = document.createElement('span');
            bullet.className = 'tree-bullet';
            linkBtn.appendChild(bullet);
        }

        const labelSpan = document.createElement('span');
        labelSpan.textContent = item.title;
        linkBtn.appendChild(labelSpan);

        // Click Event on Text Link -> Navigate & Save Active State
        linkBtn.addEventListener('click', (e) => {
            setActiveLink(item.link);
            updateActiveHighlight(item.link, item.title);
            closeSidebar();
        });

        row.appendChild(linkBtn);

        // 2. Expand/Collapse Arrow Button (Toggles Accordion & Storage)
        if (hasChildren) {
            const toggleBtn = document.createElement('button');
            toggleBtn.className = 'btn-toggle-accordion';
            toggleBtn.setAttribute('aria-label', `${item.title} Untermenü umschalten`);

            const arrowSvg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
            arrowSvg.setAttribute("class", `arrow-svg ${isExpanded ? 'is-rotated' : ''}`);
            arrowSvg.setAttribute("viewBox", "0 0 24 24");

            const polyline = document.createElementNS("http://www.w3.org/2000/svg", "polyline");
            polyline.setAttribute("points", "9 18 15 12 9 6");
            arrowSvg.appendChild(polyline);
            toggleBtn.appendChild(arrowSvg);

            // Submenu Container
            const submenuContainer = document.createElement('div');
            submenuContainer.className = `submenu-container ${isExpanded ? 'is-expanded' : ''}`;

            const submenuInner = document.createElement('div');
            submenuInner.className = 'submenu-inner';

            submenuInner.appendChild(createTree(item.children, level + 1));
            submenuContainer.appendChild(submenuInner);

            // Arrow Click Event -> Toggle Submenu & Save to sessionStorage
            toggleBtn.addEventListener('click', (e) => {
                e.stopPropagation();
                const nowExpanded = !submenuContainer.classList.contains('is-expanded');

                if (nowExpanded) {
                    submenuContainer.classList.add('is-expanded');
                    arrowSvg.classList.add('is-rotated');
                } else {
                    submenuContainer.classList.remove('is-expanded');
                    arrowSvg.classList.remove('is-rotated');
                }

                setNodeExpandedState(item.id, nowExpanded);
            });

            row.appendChild(toggleBtn);
            itemWrapper.appendChild(row);
            itemWrapper.appendChild(submenuContainer);
        } else {
            itemWrapper.appendChild(row);
        }

        container.appendChild(itemWrapper);
    });

    return container;
}

/**
 * Updates active class in DOM and main content status
 */
function updateActiveHighlight(activeLink, titleOverride) {
    document.querySelectorAll('.menu-item-row').forEach(row => {
        row.classList.remove('is-active');
    });

    // Find matching item by link attribute
    const matchingLink = document.querySelector(`.menu-link-target[href="${activeLink}"]`);
    if (matchingLink) {
        const parentRow = matchingLink.closest('.menu-item-row');
        if (parentRow) {
            parentRow.classList.add('is-active');
        }
    }
}

// searchInput.addEventListener('input', (e) => {
//     const query = e.target.value.toLowerCase().trim();
//     const allWrappers = sidebarTreeRoot.querySelectorAll('.menu-item-wrapper');
//
//     if (!query) {
//         // Restore default tree view
//         allWrappers.forEach(w => w.classList.remove('hidden'));
//         return;
//     }
//
//     allWrappers.forEach(wrapper => {
//         const title = wrapper.getAttribute('data-title') || "";
//         const matches = title.includes(query);
//
//         if (matches) {
//             wrapper.classList.remove('hidden');
//             // Expand parent submenus if a child matches search query
//             let parentSubmenu = wrapper.closest('.submenu-container');
//             while (parentSubmenu) {
//                 parentSubmenu.classList.add('is-expanded');
//                 const toggleArrow = parentSubmenu.previousElementSibling?.querySelector('.arrow-svg');
//                 if (toggleArrow) toggleArrow.classList.add('is-rotated');
//                 parentSubmenu = parentSubmenu.parentElement.closest('.submenu-container');
//             }
//         } else {
//             wrapper.classList.add('hidden');
//         }
//     });
// });

/* ==========================================================================
   4. REALTIME SEARCH & FILTER LOGIC
   ========================================================================== */
   // const searchInput = document.getElementById('menu-search');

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


// Initialize Menu on Page Load
function initSidebar() {
    const currentActive = getActiveLink();
    ensureParentsExpanded(menuData, currentActive);

    sidebarTreeRoot.innerHTML = '';

    // Menü erst ab den Kindern des 1. Elements aufbauen
    if (menuData[0] && menuData[0].children) {
        sidebarTreeRoot.appendChild(createTree(menuData[0].children));
    } else {
        sidebarTreeRoot.appendChild(createTree(menuData));
    }

    updateActiveHighlight(currentActive);
}

// Listen for hash changes (e.g. from test buttons)
window.addEventListener('hashchange', () => {
    const activeLink = window.location.hash;
    setActiveLink(activeLink);
    initSidebar();
});

window.addEventListener('DOMContentLoaded', initSidebar);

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
        a.href = pathToRoot + item.link;
        a.textContent = `${prefix} ${item.title}`;
        return a;
    };

    pageNavContainer.appendChild(createLink(prevItem, '← Vorherige:'));
    pageNavContainer.appendChild(createLink(parentItem, '↑ Übergeordnet:'));
    pageNavContainer.appendChild(createLink(nextItem, 'Nächste: →'));
}

// 4. Initialisierung & Click-Outside Handhabung
document.addEventListener('DOMContentLoaded', () => {
    const navMenu = document.getElementById('navMenu');
    const toggleBtn = document.getElementById('menuToggle');
    const siteHeader = document.querySelector('.site-header');

    // Seiten-Navigation unten generieren
    buildPageNavigation(menuData);
});