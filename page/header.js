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
          if (window.innerWidth <= 768 && item.url === '#') {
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

// 3. Menü initialisieren, sobald das DOM geladen ist
document.addEventListener('DOMContentLoaded', () => {

  const navMenu = document.getElementById('navMenu');
  const toggleBtn = document.getElementById('menuToggle');

  // Menü direkt aufbauen (ohne fetch)
  navMenu.appendChild(buildMenu(menuData));

  // Toggle für mobiles Hamburger-Menü
  toggleBtn.addEventListener('click', () => {
    const isActive = navMenu.classList.toggle('active');
    toggleBtn.setAttribute('aria-expanded', isActive);
  });
});