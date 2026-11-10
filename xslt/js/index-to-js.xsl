<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="1.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform">

    <xsl:output method="text" encoding="UTF-8"/>

    <xsl:template match="/pages">
const menuData = [
<xsl:apply-templates select="page[not(@link='404.html') and not(contains(@link, '404'))]"/><!-- main page will not be rendered in menu, so you have multiple cols build with subpages -->
];
    </xsl:template>

    <xsl:template match="page">
{
    "title": "<xsl:value-of select="@title"/>",
    "link": "<xsl:value-of select="@link"/>"<xsl:if test="page[not(@link='404.html') and not(contains(@link, '404'))]">,
    "children": [
        <xsl:apply-templates select="page[not(@link='404.html') and not(contains(@link, '404'))]"/>
    ]</xsl:if>
}
<xsl:if test="position() != last()">,</xsl:if>
    </xsl:template>

</xsl:stylesheet>