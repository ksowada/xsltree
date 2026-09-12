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

      // Prüfen, ob Unterpunkte existieren
      if (item.children && item.children.length > 0) {
        li.classList.add('has-children');
        
        // Mobile Klick-Interaktion für Untermenüs
        a.addEventListener('click', (e) => {
          if (window.innerWidth <= 768 && item.link === '#') {
            e.preventDefault();
            li.classList.toggle('open');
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

// 2. Erstellt die Bottom Navigation basierend auf der aktuellen URL
function buildPageNavigation(data) {
  const pageNavContainer = document.getElementById('pageNav');
  if (!pageNavContainer) return;

  const flatList = flattenMenu(data);
  const currentPath = pathToThis;

  // Aktuelle Seite in der Liste finden (Fallback auf Index/Home, falls Pfad "/")
  let currentIndex = flatList.findIndex(item => item.link === currentPath);
  if (currentIndex === -1) {
    currentIndex = flatList.findIndex(item => item.link === '/');
  }

  if (currentIndex === -1) return;

  const currentItem = flatList[currentIndex];
  const prevItem = flatList[currentIndex - 1] || null;
  const nextItem = flatList[currentIndex + 1] || null;
  const parentItem = currentItem.parent;

  // Link-Element Helfer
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

  // HTML aufbauen
  pageNavContainer.appendChild(createLink(prevItem, '← Vorherige:'));
  pageNavContainer.appendChild(createLink(parentItem, '↑ Übergeordnet:'));
  pageNavContainer.appendChild(createLink(nextItem, 'Nächste: →'));
}
// 3. Menü initialisieren, sobald das DOM geladen ist
document.addEventListener('DOMContentLoaded', () => {

  const navMenu = document.getElementById('navMenu');
  const toggleBtn = document.getElementById('menuToggle');

  // Prüfen, ob das erste Element Kinder hat, und erst ab dort rendern
  if (menuData[0] && menuData[0].children) {
    navMenu.appendChild(buildMenu(menuData[0].children));
  } else {
    // Fallback, falls keine Kinder vorhanden sind
    navMenu.appendChild(buildMenu(menuData));
  }

  // Toggle für mobiles Hamburger-Menü
  toggleBtn.addEventListener('click', () => {
    const isActive = navMenu.classList.toggle('active');
    toggleBtn.setAttribute('aria-expanded', isActive);
  });

  // Neue Seiten-Navigation unten
  buildPageNavigation(menuData);
});