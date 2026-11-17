<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:map="http://www.w3.org/2005/xpath-functions/map"
    xmlns:f="urn:cms:index-json"
    exclude-result-prefixes="map f">

    <xsl:output method="text" encoding="UTF-8"/>

    <xsl:function name="f:menu-item" as="map(*)">
        <xsl:param name="page" as="element(page)"/>
        <xsl:variable name="children" as="element(page)*"
            select="$page/page[not(@link='404.html') and not(contains(@link, '404'))]"/>
        <xsl:sequence select="map:merge((
            map {
                'title': string($page/@title),
                'navtitle': if (normalize-space($page/@navtitle) != '') then normalize-space($page/@navtitle) else string($page/@title),
                'link': string($page/@link)
            },
            if (exists($children)) then map {'children': array {$children ! f:menu-item(.)}} else map {}
        ))"/>
    </xsl:function>

    <xsl:template match="/pages">
        <xsl:value-of select="serialize(array {page[not(@link='404.html') and not(contains(@link, '404'))] ! f:menu-item(.)}, map {'method': 'json'})"/>
    </xsl:template>
</xsl:stylesheet>
