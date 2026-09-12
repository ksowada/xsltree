<xsl:stylesheet
    version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:h="http://www.w3.org/1999/xhtml"
    xmlns:func="urn:my-functions"
    exclude-result-prefixes="func h">   <!-- Default XHTML -->
  <xsl:include href="../util/util.xsl"/>
  <xsl:output method="html" version="5" omit-xml-declaration="yes" />

  <!-- Root page -->
  <xsl:template match="/pages">
    <xsl:variable name="all" select="all"/>
    <xsl:apply-templates select="*">
        <xsl:with-param name="all" select="$all"/>
      </xsl:apply-templates>
  </xsl:template>
 
  <!-- Jede page erzeugt ein neues XHTML-Dokument -->
  <xsl:template match="page">
    <xsl:param name="all"/>
    <xsl:variable name="src" select="@link"/>
    <xsl:variable name="img" select="@img"/>

    <!-- Pfadtiefe berechnen -->
    <xsl:variable name="depth" select="string-length(@link) - string-length(translate(@link, '/', ''))"/>
    <xsl:variable name="scriptPrefix" select="string-join(for $i in 1 to $depth return '..', '/')"/>

    <xsl:variable name="doc" select="document($src)"/>
    <xsl:message>transform: <xsl:value-of select="$src"/></xsl:message>
    <xsl:result-document href="{$src}">
      <xsl:apply-templates select="$doc">
        <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
        <xsl:with-param name="all" select="$all"/>
        <xsl:with-param name="src" select="$src"/>
        <xsl:with-param name="img" select="$img"/>
      </xsl:apply-templates>
    </xsl:result-document>
    <!-- Auch verschachtelte pages weiter verarbeiten -->
    <xsl:apply-templates select="page">
        <xsl:with-param name="all" select="$all"/>
      </xsl:apply-templates>
  </xsl:template>

  <!-- HEAD erweitern – ohne Prefix -->
  <xsl:template match="h:head">
    <xsl:param name="scriptPrefix"/>
    <xsl:param name="all"/>
    <xsl:param name="src"/>
    <xsl:param name="img"/>

    <xsl:variable name="pageUrl" select="concat($all/address,replace($src, '\.[^.]*$', ''))"/>
    <head>
      <xsl:copy-of select="@*"/>
      <xsl:apply-templates select="node()"/>
      <xsl:text>&#10;</xsl:text>
      <meta name="viewport" content="width=device-width, initial-scale=1.0"/> <!-- extreme important for mobile first indexing -->
      <xsl:text>&#10;</xsl:text>
      <meta name="robots" content="index, follow"/>
      <xsl:text>&#10;</xsl:text>
      <link rel="canonical" href="{$pageUrl}"/> <!-- avoid duplicate content. remove file-ending. f.e. https://football-better.com/index -->
      <xsl:text>&#10;</xsl:text>

      <!-- OPEN GRAPH (Social Media Vorschau) -->
      <meta property="og:type" content="website"/>
      <meta property="og:title" content="{//h:title}"/>
      <meta property="og:description" content="{//h:meta[@name='description']/@content}"/>
      <meta property="og:url" content="{$pageUrl}"/>
      <meta property="og:image" content="{concat($all/address,$img)}"/>

      <!-- scripts and css-links -->
      <xsl:text>&#10;</xsl:text>
      <script>const pathToRoot = '<xsl:value-of select="func:pathToRoot($scriptPrefix,'')"/>';<xsl:text>&#10;</xsl:text>
      const pathToThis = '<xsl:value-of select="$src"/>';<xsl:text>&#10;</xsl:text>
      </script>
      <xsl:text>&#10;</xsl:text>
      <!-- Script einfügen -->
      <script src="{func:pathToRoot($scriptPrefix,'index.js')}" defer="defer"/>
      <xsl:text>&#10;</xsl:text>
      <script src="{func:pathToRoot($scriptPrefix,'header.js')}" defer="defer"/>
      <xsl:text>&#10;</xsl:text>
      <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'sitemenu.css')}"/>
      <xsl:text>&#10;</xsl:text>
      <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'style.css')}"/>
      <xsl:text>&#10;</xsl:text>

    </head>
  </xsl:template>

<xsl:template match="h:body">
  <xsl:param name="scriptPrefix"/>
  <xsl:param name="all"/>
  <xsl:param name="src"/>
  <xsl:param name="img"/>
  <body>
    <!-- header insert -->
    <xsl:call-template name="menu-header">
        <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
        <xsl:with-param name="all" select="$all"/>
        <xsl:with-param name="src" select="$src"/>
        <xsl:with-param name="img" select="$img"/>
    </xsl:call-template>

    <!-- move former body content into main -->
    <main>
      <xsl:apply-templates select="@* | node()"/>
    </main>

    <!-- footer insert -->
    <xsl:call-template name="menu-footer">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
      <xsl:with-param name="all" select="$all"/>
      <xsl:with-param name="src" select="$src"/>
      <xsl:with-param name="img" select="$img"/>
    </xsl:call-template>
  </body>
</xsl:template>

<xsl:template name="menu-header">
  <xsl:param name="scriptPrefix"/>
  <xsl:param name="all"/>
  <xsl:param name="src"/>
  <xsl:param name="img"/>
  <header class="site-header">
    <a href="{func:pathToRoot($scriptPrefix,'index.html')}">
      <div class="logo">
        <xsl:if test="$all/logo"><img src="{func:pathToRoot($scriptPrefix,$all/logo)}" alt="logo" class="logo" /></xsl:if>
        <xsl:if test="$all/name"><span class="logo"><xsl:value-of select="$all/name"/></span></xsl:if>
      </div>
    </a>
    <button class="menu-toggle" id="menuToggle" aria-label="Menü öffnen" aria-expanded="false">
      <span class="hamburger"></span>
    </button>
    
    <nav class="nav-menu" id="navMenu"></nav>
  </header>
</xsl:template>

<xsl:template name="menu-footer">
  <xsl:param name="scriptPrefix"/>
  <xsl:param name="all"/>
  <xsl:param name="src"/>
  <xsl:param name="img"/>
  <!-- Seiten-Navigation vor dem Footer -->
  <nav class="page-nav" id="pageNav" aria-label="Seiten-Navigation"></nav>

  <footer>
    <div class="footer-container">
      
      <!-- Linke Seite: Copyright / Info -->
      <div class="footer-info">
        <p>© <xsl:value-of select="$all/copyright"/> - <xsl:value-of select="$all/author"/></p>
      </div>

      <!-- Mitte: Social Media Links -->
      <div class="footer-social">
          <xsl:for-each select="$all/social/*">
              <a href="{.}" target="_blank">
                <xsl:value-of select="name()"/>
              </a>
          </xsl:for-each>
      </div>

      <!-- Rechte Seite: Rechtliches -->
      <div class="footer-legal">
        <a href="{func:pathToRoot($scriptPrefix,'Impressum.html')}">Impressum</a>
        <a href="{func:pathToRoot($scriptPrefix,'Datenschutz.html')}">Datenschutz</a>
      </div>

    </div>
  </footer>
</xsl:template>

<xsl:template match="*">
  <xsl:param name="scriptPrefix"/>
  <xsl:param name="all"/>
  <xsl:param name="src"/>
  <xsl:param name="img"/>
  <xsl:element name="{local-name()}">
    <xsl:apply-templates select="@* | node()">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
      <xsl:with-param name="all" select="$all"/>
      <xsl:with-param name="src" select="$src"/>
      <xsl:with-param name="img" select="$img"/>
    </xsl:apply-templates>
  </xsl:element>
</xsl:template>

  <!-- Standard-Kopie -->
<xsl:template match="node()|@*" priority="-1">
  <xsl:param name="scriptPrefix"/>
  <xsl:param name="all"/>
  <xsl:param name="src"/>
  <xsl:param name="img"/>
  <xsl:copy>
    <xsl:apply-templates select="node()|@*">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
      <xsl:with-param name="all" select="$all"/>
      <xsl:with-param name="src" select="$src"/>
      <xsl:with-param name="img" select="$img"/>
    </xsl:apply-templates>
  </xsl:copy>
</xsl:template>


</xsl:stylesheet>
