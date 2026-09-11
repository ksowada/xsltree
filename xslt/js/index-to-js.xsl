<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="1.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="text" encoding="UTF-8"/>

    <xsl:template match="/pages">
const menuData = [ <xsl:apply-templates select="*"/> ];

    </xsl:template>

    <xsl:template match="page">
{
    "title": "<xsl:value-of select="@title"/>",
    "link": "<xsl:value-of select="@link"/>"<xsl:if test="page">,
    "children": [
        <xsl:for-each select="page">
            <xsl:apply-templates select="."/><xsl:if test="position() != last()">,</xsl:if>
        </xsl:for-each>
    ]</xsl:if>
}
    </xsl:template>

</xsl:stylesheet>