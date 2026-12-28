<?xml version="1.0" encoding="UTF-8"?>
<!-- Builds the full-text index for the optional site search (<all><siteSearch>true</siteSearch>).
     Reads the source pages instead of dest so that the generated header, menu, cards and
     related topics, which repeat on every page, do not produce false matches.
     Output: JSON array of {title, link, description, headings, text}, consumed by site-search.js. -->
<xsl:stylesheet version="3.0"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:xs="http://www.w3.org/2001/XMLSchema"
    xmlns:h="http://www.w3.org/1999/xhtml"
    xmlns:map="http://www.w3.org/2005/xpath-functions/map"
    xmlns:f="urn:cms:search-index"
    exclude-result-prefixes="xs h map f">

    <xsl:output method="text" encoding="UTF-8"/>

    <!-- Readable text of a node: no-break spaces become normal spaces and soft hyphens are dropped,
         otherwise words containing them could not be found. -->
    <xsl:function name="f:text" as="xs:string">
        <xsl:param name="nodes" as="node()*"/>
        <xsl:variable name="parts" as="xs:string*">
            <xsl:apply-templates select="$nodes" mode="text"/>
        </xsl:variable>
        <xsl:sequence select="normalize-space(translate(string-join($parts), '&#160;&#173;', ' '))"/>
    </xsl:function>

    <!-- Drop characters above U+FFFF (emoji). They are useless for searching, and Saxon 13.0 fails with an
         ArrayIndexOutOfBoundsException when normalizing or JSON-escaping some texts that contain them. -->
    <xsl:function name="f:bmp" as="xs:string">
        <xsl:param name="value" as="xs:string"/>
        <xsl:sequence select="codepoints-to-string(string-to-codepoints($value)[. lt 65536])"/>
    </xsl:function>

    <xsl:template match="text()" mode="text" as="xs:string">
        <xsl:sequence select="f:bmp(string(.))"/>
    </xsl:template>

    <!-- Separate neighbouring blocks such as list items and table cells, whose words would otherwise join. -->
    <xsl:template match="*" mode="text" as="xs:string*">
        <xsl:sequence select="' '"/>
        <xsl:apply-templates select="node()" mode="text"/>
        <xsl:sequence select="' '"/>
    </xsl:template>

    <!-- Inline markup can sit inside a word and must not split it. -->
    <xsl:template match="h:a | h:abbr | h:b | h:code | h:em | h:i | h:mark | h:small | h:span | h:strong | h:sub | h:sup | h:u | h:var | h:wbr"
                  mode="text" as="xs:string*">
        <xsl:apply-templates select="node()" mode="text"/>
    </xsl:template>

    <!-- Not visible as page text. -->
    <xsl:template match="h:script | h:style | h:noscript | h:template | h:option | comment() | processing-instruction()"
                  mode="text" as="xs:string*"/>

    <xsl:template match="/pages">
        <!-- The sitemap is generated and only repeats titles; the error page is no useful result. -->
        <xsl:variable name="pages" as="element(page)*"
            select=".//page[not(@link = 'sitemap/index.html') and not(contains(@link, '404'))]
                           [doc-available(resolve-uri(@link, base-uri(.)))]"/>
        <xsl:variable name="entries" as="map(*)*">
            <xsl:for-each select="$pages">
                <xsl:variable name="html" select="doc(resolve-uri(@link, base-uri(.)))"/>
                <xsl:variable name="metaDescription" select="string(($html//h:meta[@name = 'description']/@content)[1])"/>
                <xsl:sequence select="map {
                    'title': f:bmp(string(@title)),
                    'link': string(@link),
                    'description': normalize-space(f:bmp(if ($metaDescription != '') then $metaDescription else string(@description))),
                    'headings': array { $html//h:body//(h:h1 | h:h2 | h:h3 | h:h4) ! f:text(.)[. != ''] },
                    'text': f:text($html//h:body)
                }"/>
            </xsl:for-each>
        </xsl:variable>
        <xsl:value-of select="serialize(array { $entries }, map { 'method': 'json' })"/>
    </xsl:template>
</xsl:stylesheet>
