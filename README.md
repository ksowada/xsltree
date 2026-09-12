# CMS

walk through static .xhtml files and transform them to HTML, with features
- site menu

## index.xml
you need this file, as index for menu
```xml
<?xml version="1.0" encoding="UTF-8"?>
<pages>
  <all>
    <logo>logo.png</logo> <!-- for header -->
    <name>football-better.com</name> <!-- for header -->
    <address>https://football-better.com/</address>
    <author>Karl Sowada</author> <!-- for copyright info in footer -->
    <copyright>2026</copyright> <!-- for copyright info in footer -->
    <social> <!-- added into footer -->
      <LinkedIn>https://www.linkedin.com/in/karl-sowada-8a7337117/</LinkedIn>
      <X.com>https://x.com/KarlSounds911</X.com>
      <GitHub>https://github.com/ksowada</GitHub>
    </social>
  </all>
  <page title="Einleitung" link="index.html" img="some-image-for-og-image-link.jpg"> <!-- always use index.html as mainpage, it is linked at click at logo -->
    <page title="Fussballwetten" link="Fussballwetten/Fussballwetten.html">
      <page title="Ergebniswette" link="Fussballwetten/Ergebniswette.html"/>
      <page title="Kombinationswetten" link="Fussballwetten/Kombinationswetten.html"/>
    </page>
    <page title="Slots" link="Slots/Einleitung/Einleitung.html">
      <page title="Einsatz" link="Slots/Einsatz/Einsatz.html"/>
      <page title="Chance-Grossgewinn" link="Slots/Glueck-Statistik/Chance-Grossgewinn.html"/>
    </page>
    <page title="MobilePlay" link="MobilePlay/MobilePlay.html"/>
  </page>
  <!-- other pages than page[1] will not appear in menu -->
  <page title="Impressum" link="Impressum.html"/> <!-- important as so in footer -->  
  <page title="Datenschutz" link="Datenschutz.html"/> <!-- important as so in footer -->
</pages>
```

## HTML files

- replace `&nbsp;` to Unicode `&#160;`

```html
<html xmlns="http://www.w3.org/1999/xhtml" lang="de"> <!-- needed for XSLT transformation -->

<head>
  <title>Slots und Wetten</title>
  <meta name="description" content="Erfahre alles über Fußballwetten, Slot-Automaten und den Hausvorteil. Tipps zu Gewinnchancen, Spielsuchtprävention und verantwortungsvollem Spielen."/>
</head>

<body>
  <h1>Slots und Wetten</h1>
  <p>Was ich über Fußballwetten und Spielautomaten gelernt habe: Glücksspiel kann unterhalten, doch langfristig entscheidet der Hausvorteil. Wer spielt, sollte sein Budget schützen und Verluste nicht zurückjagen.</p>
  <div class="card-container">
    <div class="card">
      <img src="Fussballwetten/football-sky-sports-equipment-cloud-plant-ball-1672462-pxhere.com.mn.jpg" class="card-image" alt="Fussball-Vorschaubild"/>
      <div class="card-content">
        <h2 class="card-title">Fußballwetten</h2>
        <p class="card-description">
          Fußballwetten können mehr Gewinn geben, als manch ein Lottogewinn. Doch Vorsicht mit jeder Kombination multipliziert sich nicht nur die Gewinnquote auch der Buchmacher profitiert prozentual von jeder Quote.
        </p>
        <a href="Fussballwetten/Fussballwetten.html" class="card-button">Fußballwetten</a>
      </div>
    </div>
    <div class="card">
      <img src="Slots/Einleitung/gluckliches-spiel-slot-maschine-mit-fallenden-wurfeln-und-jetons-1099748.mn.jpg" class="card-image" alt="Slots-Vorschaubild"/>
      <div class="card-content">
        <h2 class="card-title">Glücksspielautomaten</h2>
        <p class="card-description">
          Manche probieren ihr Glück im Casino, in der Bar oder im Internet am Glücksspielautomaten. Einiges über das Spielen, Einsetzen und Gewinnen hier.
        </p>
        <a href="Slots/Einleitung/Einleitung.html" class="card-button">Glücksspielautomaten</a>
      </div>
    </div>
  </div>
  <h2>Sprüche</h2>
  <blockquote>Neues Spiel, neues Glück.</blockquote>
 
</body>

</html>
```


## usage

```
java -jar /home/karl/Desktop/website/cms/cms/target/cms-1.0-SNAPSHOT.jar "content/index.json"
```