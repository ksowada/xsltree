// 1. JSON-Struktur direkt im Script hinterlegt
// const menuData = [
//   { "title": "Home", "url": "/" },
//   { 
//     "title": "Leistungen", 
//     "url": "#", 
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
function buildMenu(items) {
  const ul = document.createElement('ul');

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
      li.appendChild(buildMenu(item.children));
    }

    ul.appendChild(li);
  });

  return ul;
}

// 3. Menü initialisieren, sobald das DOM geladen ist
document.addEventListener('DOMContentLoaded', () => {

  // header insert automatically
  const header = document.createElement("header");
  header.className = "site-header";

  header.innerHTML = `
      <div class="logo">MeinLogo</div>

      <button class="menu-toggle" id="menuToggle" aria-label="Menü öffnen" aria-expanded="false">
          <span class="hamburger"></span>
      </button>

      <nav class="nav-menu" id="navMenu"></nav>
  `;
  document.body.prepend(header);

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