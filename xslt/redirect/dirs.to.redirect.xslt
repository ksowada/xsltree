<xsl:stylesheet version="3.0"
                xmlns:func="urn:my-functions"
                xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="text" encoding="UTF-8"/>
    <xsl:include href="../util/util.xsl"/>

    <xsl:template match="/">
        <xsl:for-each select="//file[ends-with(@rel, '.html')]">
Redirect 301 <xsl:value-of select="@rel"/><xsl:text> </xsl:text><xsl:value-of select="lower-case(func:shortenUrl(@rel))"/>
        </xsl:for-each>
    </xsl:template>

</xsl:stylesheet>