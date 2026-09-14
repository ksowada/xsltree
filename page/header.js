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

// 2. Funktion zum Erstellen des Menüs aus den Daten
function buildMenu(items, depth=0) {
  const ul = document.createElement('ul');
  if (depth<2) {
    items.forEach(item => {
      const li = document.createElement('li');
      const a = document.createElement('a');
      a.href = pathToRoot + item.link;
      a.textContent = item.title;
      li.appendChild(a);

        // Untermenüs prüfen und verarbeiten
        if (item.children && item.children.length > 0) {
            li.classList.add('has-children');

            a.addEventListener('click', (e) => {
                const isMobile = window.innerWidth <= 768;

                if (isMobile || item.link === '#') {
                    if (!li.classList.contains('open')) {
                        e.preventDefault();
                        e.stopPropagation();

                        const siblings = li.parentElement.querySelectorAll(':scope > li.open');
                        siblings.forEach(sibling => sibling.classList.remove('open'));

                        li.classList.add('open');
                    } else if (item.link === '#') {
                        e.preventDefault();
                        li.classList.remove('open');
                    }
                }
            });

        // Rekursiver Aufruf für Unterpunkte
        if (depth<1) li.appendChild(buildMenu(item.children, depth+1));
      }

      ul.appendChild(li);
    });
  }
  return ul;
}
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

    // Menü erst ab den Kindern des 1. Elements aufbauen
    if (menuData[0] && menuData[0].children) {
        navMenu.appendChild(buildMenu(menuData[0].children));
    } else {
        navMenu.appendChild(buildMenu(menuData));
    }

    // Seiten-Navigation unten generieren
    buildPageNavigation(menuData);

    // Mobile Hamburger-Toggle
    toggleBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        const isActive = navMenu.classList.toggle('active');
        toggleBtn.setAttribute('aria-expanded', isActive);

        if (!isActive) {
            closeAllSubmenus();
        }
    });

    // Click Outside: Schließt Menü bei Klick außerhalb
    document.addEventListener('click', (e) => {
        if (siteHeader && !siteHeader.contains(e.target)) {
            if (navMenu.classList.contains('active')) {
                navMenu.classList.remove('active');
                toggleBtn.setAttribute('aria-expanded', 'false');
            }
            closeAllSubmenus();
        }
    });

    function closeAllSubmenus() {
        const openItems = navMenu.querySelectorAll('li.open');
        openItems.forEach(item => item.classList.remove('open'));
    }
});