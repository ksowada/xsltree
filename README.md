# CMS

walk through static .xhtml files and transform them to html, with features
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
  </all>
  <page title="Einleitung" link="index.html"> <!-- always use index.html as mainpage, it is linked at click at logo -->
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
</pages>
```

## usage

```
java -jar /home/karl/Desktop/website/cms/cms/target/cms-1.0-SNAPSHOT.jar "content/index.json"
```