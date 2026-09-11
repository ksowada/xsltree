<xsl:stylesheet
    version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:h="http://www.w3.org/1999/xhtml">   <!-- Default XHTML -->
  <xsl:include href="../util/util.xsl"/>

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

      <!-- blank line   -->
      <xsl:text>
</xsl:text>
      <!-- Script einfügen -->
      <script src="{concat($scriptPrefix,
                         if ($scriptPrefix != '') then '/' else '',
                         'index.js')}"/>
      <xsl:text>
</xsl:text><script src="{concat($scriptPrefix,
                         if ($scriptPrefix != '') then '/' else '',
                         'header.js')}"/><xsl:text>
</xsl:text><link rel="stylesheet" href="{concat($scriptPrefix,
                         if ($scriptPrefix != '') then '/' else '',
                         'sitemenu.css')}"/>                               
      <!-- blank line   -->
      <xsl:text>
</xsl:text>
    </head>
  </xsl:template>

  <!-- Standard-Kopie -->
<xsl:template match="node()|@*">
  <xsl:param name="scriptPrefix"/>
  <xsl:copy>
    <xsl:apply-templates select="node()|@*">
      <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
    </xsl:apply-templates>
  </xsl:copy>
</xsl:template>

</xsl:stylesheet>
