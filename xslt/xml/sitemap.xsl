<?xml version="1.1" encoding="UTF-8"?>
<!-- creates sitemap for google as described in https://support.google.com/webmasters/answer/183668?hl=de#sitemapformat -->
<!-- issue gives error empty image:image xmlns="" but seems to make no problem in fetching at google -->
<xsl:stylesheet
        xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
        xmlns:xs="http://www.w3.org/2001/XMLSchema"
        xmlns:func="urn:my-functions"
        xmlns="http://www.sitemaps.org/schemas/sitemap/0.9"
        expand-text="yes"
        version="3.0"
        exclude-result-prefixes="xs"
>

    <xsl:include href="../util/util.xsl"/>
    <xsl:param name="timestampsFile" select="''"/>
    <xsl:variable name="sourceTimestamps" select="if ($timestampsFile != '' and doc-available($timestampsFile)) then doc($timestampsFile)/timestamps/page else ()"/>
    <xsl:strip-space elements="*"/>
    <xsl:output method="xml" indent="yes" exclude-result-prefixes="xs"/>

    <!-- Root page -->
    <xsl:template match="/">
        <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9"
                xmlns:image="http://www.google.com/schemas/sitemap-image/1.1"
                xmlns:video="http://www.google.com/schemas/sitemap-video/1.1">
            <xsl:apply-templates/>
        </urlset>
    </xsl:template>

    <xsl:template match="page[@sitemap='no']">
        <!-- Skip pages marked with sitemap="no" -->
    </xsl:template>

    <xsl:template match="page">
        <xsl:variable name="src" select="@link"/>
        <xsl:variable name="pageUrl" select="concat(/pages/all/address,func:shortenUrl($src))"/>
        <url>
            <loc><xsl:value-of select="$pageUrl"/></loc>
            <xsl:variable name="lastmod" select="string($sourceTimestamps[@link = string($src)][1]/@modified)"/>
            <xsl:if test="$lastmod != ''"><lastmod><xsl:value-of select="$lastmod"/></lastmod></xsl:if>
        </url>
        <xsl:apply-templates/>
    </xsl:template>

    <xsl:template match="text()">
    </xsl:template>

</xsl:stylesheet>
