<xsl:stylesheet
    version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:xs="http://www.w3.org/2001/XMLSchema"
    xmlns:func="urn:my-functions">

  <!-- Funktion: erzeugt einen Pfad wie ../meinScript.js -->
  <xsl:function name="func:pathToRoot" as="xs:string">
    <xsl:param name="prefix"/>
    <xsl:param name="file"/>
    <xsl:sequence
      select="concat($prefix,
                     if ($prefix != '') then '/' else '',
                     $file)"/>
  </xsl:function>

</xsl:stylesheet>
