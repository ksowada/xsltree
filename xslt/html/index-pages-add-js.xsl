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
      <xsl:if test="not(//h:meta[@name='viewport'])"><meta name="viewport" content="width=device-width, initial-scale=1.0"/></xsl:if> <!-- extreme important for mobile first indexing -->
      <xsl:if test="not(//h:meta[@name='robots'])"><meta name="robots" content="index, follow"/></xsl:if>
      <xsl:if test="not(//h:link[@rel='canonical'])"><link rel="canonical" href="{$pageUrl}"/></xsl:if> <!-- avoid duplicate content. remove file-ending. f.e. https://football-better.com/index -->

      <!-- OPEN GRAPH (Social Media Vorschau) -->
      <xsl:if test="not(//h:meta[@property='og:type'])"><meta property="og:type" content="website"/></xsl:if>
      <xsl:if test="not(//h:meta[@property='og:title'])"><meta property="og:title" content="{//h:title}"/></xsl:if>
      <xsl:if test="not(//h:meta[@property='og:description'])"><meta property="og:description" content="{//h:meta[@name='description']/@content}"/></xsl:if>
      <xsl:if test="not(//h:meta[@property='og:url'])"><meta property="og:url" content="{$pageUrl}"/></xsl:if>
      <xsl:if test="not(//h:meta[@property='og:image'])"><meta property="og:image" content="{concat($all/address,$img)}"/></xsl:if>


      <!-- Standard-Favicon für Browser-Tabs (.ico oder .png) -->
      <link rel="icon" href="{func:pathToRoot($scriptPrefix,'favicon.ico')}" sizes="any"/>

      <!-- Für Apple-Geräte (Home-Bildschirm) -->
      <link rel="apple-touch-icon" href="{func:pathToRoot($scriptPrefix,'apple-touch-icon.png')}"/>

      <!-- scripts and css-links -->
      <xsl:text>&#10;</xsl:text>
      <script>const pathToRoot = '<xsl:value-of select="func:pathToRoot($scriptPrefix,'')"/>';
      const pathToThis = '<xsl:value-of select="$src"/>';
      </script>
      <xsl:text>&#10;</xsl:text>
      <!-- Script einfügen -->
      <script src="{func:pathToRoot($scriptPrefix,'index.js')}" defer="defer"/>
      <xsl:text>&#10;</xsl:text>
      <script src="{func:pathToRoot($scriptPrefix,'header.js')}" defer="defer"/>
      <xsl:text>&#10;</xsl:text>
     <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'menu.css')}"/>
<!--       <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'style.css')}"/>-->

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

    <xsl:call-template name="menu-sidebar">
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
      <div class="header-left">
        <button id="sidebar-toggle" class="btn-hamburger" aria-label="Menü öffnen" aria-expanded="false">
          <svg class="hamburger-icon" viewBox="0 0 24 24">
            <line x1="3" y1="12" x2="21" y2="12"></line>
            <line x1="3" y1="6" x2="21" y2="6"></line>
            <line x1="3" y1="18" x2="21" y2="18"></line>
          </svg>
        </button>
        <a href="{func:pathToRoot($scriptPrefix,'index.html')}">
          <div class="logo">
            <xsl:if test="$all/logo"><img src="{func:pathToRoot($scriptPrefix,$all/logo)}" alt="logo" class="logo" /></xsl:if>
            <xsl:if test="$all/name"><span class="logo"><xsl:value-of select="$all/name"/></span></xsl:if>
          </div>
        </a>
      </div>
    </header>
  </xsl:template>

  <xsl:template name="menu-sidebar">
    <xsl:param name="scriptPrefix"/>
    <xsl:param name="all"/>
    <xsl:param name="src"/>
    <xsl:param name="img"/>
    <!-- Sidebar Overlay Backdrop -->
    <div id="sidebar-backdrop" class="sidebar-backdrop"></div>

    <!-- Off-Canvas Sidebar Drawer -->
    <aside id="sidebar-drawer" class="sidebar-drawer" aria-label="Hauptnavigation">
      <div class="sidebar-header">
        <span class="sidebar-title">Menü Navigation</span>
        <button id="sidebar-close" class="sidebar-close-btn" aria-label="Menü schließen">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <line x1="18" y1="6" x2="6" y2="18"></line>
            <line x1="6" y1="6" x2="18" y2="18"></line>
          </svg>
        </button>
      </div>

      <!-- Live Search Filter -->
      <div class="sidebar-search-container">
        <div class="search-input-wrapper">
          <svg class="search-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
            <circle cx="11" cy="11" r="8"></circle>
            <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
          </svg>
          <input type="text" id="sidebar-search-input" class="sidebar-search-input" placeholder="Menü durchsuchen..."/>
        </div>
      </div>

      <nav id="sidebar-tree-root" class="sidebar-body"></nav>
    </aside>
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
