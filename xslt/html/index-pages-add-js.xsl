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
    <xsl:apply-templates select="*"/>
  </xsl:template>
 
  <!-- Jede page erzeugt ein neues XHTML-Dokument -->
  <xsl:template match="page">
    <xsl:variable name="src" select="@link"/>

    <!-- Pfadtiefe berechnen -->
    <xsl:variable name="depth" select="string-length(@link) - string-length(translate(@link, '/', ''))"/>
    <xsl:variable name="scriptPrefix" select="string-join(for $i in 1 to $depth return '..', '/')"/>

    <xsl:variable name="doc" select="document($src)"/>
    <xsl:message>transform: <xsl:value-of select="$src"/></xsl:message>
    <xsl:result-document href="{$src}">
      <xsl:apply-templates select="$doc">
        <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
      </xsl:apply-templates>
    </xsl:result-document>
    <!-- Auch verschachtelte pages weiter verarbeiten -->
    <xsl:apply-templates select="page"/>
  </xsl:template>

  <!-- HEAD erweitern – ohne Prefix -->
  <xsl:template match="h:head">
    <xsl:param name="scriptPrefix"/>
    <head>

      <xsl:copy-of select="@*"/>
      <xsl:apply-templates select="node()"/>
      <xsl:text>
</xsl:text>
      <script>const pathToRoot = '<xsl:value-of select="func:pathToRoot($scriptPrefix,'')"/>';</script><xsl:text>
</xsl:text>
      <!-- Script einfügen -->
      <script src="{func:pathToRoot($scriptPrefix,'index.js')}"/><xsl:text>
</xsl:text>
      <script src="{func:pathToRoot($scriptPrefix,'header.js')}"/><xsl:text>
</xsl:text>
      <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'sitemenu.css')}"/><xsl:text>
</xsl:text>
    </head>
  </xsl:template>

<xsl:template match="h:body">
  <body>
    <!-- Header einfügen -->
    <xsl:call-template name="menu-header"/>

    <!-- Originaler Body-Inhalt -->
    <xsl:apply-templates select="@* | node()"/>
  </body>
</xsl:template>

<xsl:template name="menu-header">
  <header class="site-header">
    <div class="logo">MeinLogo</div>
    
    <button class="menu-toggle" id="menuToggle" aria-label="Menü öffnen" aria-expanded="false">
      <span class="hamburger"></span>
    </button>
    
    <nav class="nav-menu" id="navMenu"></nav>
  </header>
</xsl:template>

<xsl:template match="*">
  <xsl:param name="scriptPrefix"/>
  <xsl:element name="{local-name()}">
    <xsl:apply-templates select="@* | node()">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
    </xsl:apply-templates>
  </xsl:element>
</xsl:template>

  <!-- Standard-Kopie -->
<xsl:template match="node()|@*" priority="-1">
  <xsl:param name="scriptPrefix"/>
  <xsl:copy>
    <xsl:apply-templates select="node()|@*">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
    </xsl:apply-templates>
  </xsl:copy>
</xsl:template>


</xsl:stylesheet>
