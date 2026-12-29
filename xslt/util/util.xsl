<xsl:stylesheet
    version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:xs="http://www.w3.org/2001/XMLSchema"
    xmlns:func="urn:my-functions">

  <!-- Funktion: erzeugt einen Pfad wie ../meinScript.js -->
  <xsl:function name="func:pathToRoot" as="xs:string">
    <xsl:param name="prefix" as="xs:string?"/>
    <xsl:param name="file" as="xs:string?"/>
    <xsl:sequence select="
if (string($prefix) = '' and string($file) = '')
then '/'
else concat(
string($prefix),
if (string($prefix) != '') then '/' else '',
string($file)
)
"/>
  </xsl:function>
  <xsl:function name="func:relative-path">
    <xsl:param name="base"/>
    <xsl:param name="target"/>

    <!-- Basisverzeichnis: wenn kein '/', dann leer -->
    <xsl:variable name="baseDir"
                  select="
      if (contains($base, '/'))
      then replace($base, '/[^/]*$', '')
      else ''
    "/>

    <!-- Segmente, leere raus -->
    <xsl:variable name="baseSegs"   select="tokenize($baseDir, '/')[. != '']"/>
    <xsl:variable name="targetSegs" select="tokenize($target,   '/')[. != '']"/>

    <!-- gemeinsamer Präfix -->
    <xsl:variable name="common"
                  select="
      for $i in 1 to min((count($baseSegs), count($targetSegs)))
      return
        if ($baseSegs[$i] = $targetSegs[$i])
        then $baseSegs[$i]
        else ()
    "/>

    <xsl:variable name="commonLen" select="count($common)"/>

    <!-- wie oft hoch? -->
    <xsl:variable name="upCount" select="count($baseSegs) - $commonLen"/>

    <xsl:variable name="up"
                  select="string-join(for $i in 1 to $upCount return '..', '/')"/>

    <!-- Rest des Zielpfads -->
    <xsl:variable name="rest"
                  select="string-join(subsequence($targetSegs, $commonLen + 1), '/')"/>

    <!-- Ergebnis -->
    <xsl:sequence
            select="
      if ($up = '')
      then $rest
      else concat($up, '/', $rest)
    "/>
  </xsl:function>

  <!-- remove index.html or .html ending -->
  <xsl:function name="func:shortenUrl" as="xs:string">
    <xsl:param name="url"/>
    <xsl:sequence select="replace(
            replace($url, 'index\.html$', ''),'\.html$','')"/>
  </xsl:function>

  <!-- Generated interface text follows <all><locale>. German is the default because sites without a locale
       (and locales without a translation) have always received it. -->
  <xsl:variable name="siteLocale" select="normalize-space(/pages/all/locale)"/>
  <xsl:variable name="englishLabels" select="matches($siteLocale, '^en([_-]|$)', 'i')"/>
  <xsl:function name="func:label" as="xs:string">
    <xsl:param name="german" as="xs:string"/>
    <xsl:param name="english" as="xs:string"/>
    <xsl:sequence select="if ($englishLabels) then $english else $german"/>
  </xsl:function>

  <!-- BCP 47 language tag for structured data, e.g. en_US becomes en-US. -->
  <xsl:variable name="siteLanguageTag" select="if ($siteLocale != '') then translate($siteLocale, '_', '-') else 'de-DE'"/>


</xsl:stylesheet>
