# CMS

walk through static .XHTML files and transform them to HTML, with features
- site menu
- header
- footer
- head data
  - JSON-LD
  - common source files
- image gets html attributes width and height derived from image dimensions

## function
integrated JAVA app, that works through content to create a deployable copy, you may add it later to local server or deploy server
- uses XSLT and Java

## index.xml
you need this file, as index for menu
```xml
<?xml version="1.0" encoding="UTF-8"?>
<pages>
	<all>
		<logo>logo.png</logo>
		<name>spare-benzin.de</name>
		<address>https://spare-benzin.de/</address>
		<author>Karl Sowada</author>
		<copyright>2026</copyright>
		<locale>de_DE</locale>
		<twitter_creator>@KarlSounds911</twitter_creator>
		<social>
			<LinkedIn>https://www.linkedin.com/in/karl-sowada-8a7337117/</LinkedIn>
			<X.com>https://x.com/KarlSounds911</X.com>
			<Instagram>https://www.instagram.com/karlito.rt/</Instagram>
		</social>
		<datePublished>2026-09-26T08:00:00+01:00</datePublished>
	</all>
	<page title="spare-benzin.de" link="index.html" img="pics/auto-mit-energielinien-vor-kurve.chatgpt.pn.webp" imgsmall="pics/auto-mit-energielinien-vor-kurve.chatgpt.nl.webp" description="Wer spart kommt zu Geld. Man kann sehr viel Geld sparen, wenn man effizient fährt. Diese Seite beschreibt ausführlich wie man den Kraftstoffverbrauch senken kann. Auto fahren wird entspannt, wenn man bewusst fährt. Beim Tanken sieht man den Spritverbrauch. Wie kann man sparen?">
		<page title="Fahrweise" link="fahrweise/index.html" img="fahrweise/fahrt-auf-landstrasse-mit-tacho.pn.webp" imgsmall="fahrweise/fahrt-auf-landstrasse-mit-tacho.nl.webp" description="Die Fahrweise bestimmt den Verbrauch. Was man einspart, landet im Geldbeutel. Wer viel Gas gibt, verbraucht am meisten. Man muss das Gas streicheln, damit man weniger verbraucht.">
			<page title="Warnhinweise" link="fahrweise/warnhinweise/index.html" img="fahrweise/warnhinweise/uluru-warning-sign.pn.webp" imgsmall="fahrweise/warnhinweise/uluru-warning-sign.nl.webp" description="Beim Erstellen dieser Seite wurde große Sorgfalt auf Korrektheit gestellt. Jedoch können bei einem so umfangreichen Werk auch Fehler unterlaufen. Ich trage keine Verantwortung für eventuelle Schäden, die durch die Tipps entstehen."/>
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
java -jar /home/karl/Desktop/website/cms/cms/target/cms-1.0-SNAPSHOT.jar content/index.xml
```