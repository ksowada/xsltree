<xsl:stylesheet
        version="3.0"
        xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
        xmlns:xs="http://www.w3.org/2001/XMLSchema"
        xmlns:h="http://www.w3.org/1999/xhtml"
        xmlns:func="urn:my-functions"
        xmlns:map="http://www.w3.org/2005/xpath-functions/map"
        exclude-result-prefixes="func h map xs">   <!-- Default XHTML -->
    <xsl:include href="../util/util.xsl"/>
    <xsl:output method="html" version="5" omit-xml-declaration="yes"/>

    <!-- Use the Java-generated image index when supplied; the local fallback supports standalone transforms. -->
    <xsl:param name="imageDimensionsFile" select="''"/>
    <!-- Java supplies a unique dest-local snapshot because Saxon forbids reading and writing one URI in a transform. -->
    <xsl:param name="sitemapHtmlFile" select="''"/>
    <!-- Keep the enhanced sitemap at its public dest URI while it is read from the separate snapshot above. -->
    <xsl:param name="sitemapOutputFile" select="''"/>
    <!-- Timestamps are captured from indexed source files by Java before generation. -->
    <xsl:param name="timestampsFile" select="''"/>
    <xsl:variable name="sourceTimestamps" select="if ($timestampsFile != '' and doc-available($timestampsFile)) then doc($timestampsFile)/timestamps/page else ()"/>
    <xsl:variable name="dimDoc" select="if ($imageDimensionsFile != '' and doc-available($imageDimensionsFile)) then doc($imageDimensionsFile) else if (doc-available('image-dimensions.xml')) then doc('image-dimensions.xml') else ()"/>
    <xsl:key name="image-dim" match="image" use="@path"/>
    <!-- Cache busting (opt-in per site via <all><assetVersioning>true</assetVersioning>): Java writes a short
         content hash per dest CSS/JS file; local stylesheet/script URLs get "?v=hash". Sites without the flag
         keep their previous output. -->
    <xsl:param name="assetVersionsFile" select="''"/>
    <xsl:variable name="assetVersioning" select="normalize-space(/pages/all/assetVersioning) = 'true'"/>
    <xsl:variable name="assetDoc" select="if ($assetVersioning and $assetVersionsFile != '' and doc-available($assetVersionsFile)) then doc($assetVersionsFile) else ()"/>
    <xsl:key name="asset-version" match="asset" use="@path"/>
    <!-- Full-text search (opt-in per site via <all><siteSearch>true</siteSearch>): Java then also supplies
         search-index.json and the page-search/ files referenced here. Without the flag the output is unchanged. -->
    <xsl:variable name="siteSearch" select="normalize-space(/pages/all/siteSearch) = 'true'"/>

    <!-- Table of contents (opt-in per site via <all><tableOfContents minSections="4">true</tableOfContents>).
         Without the flag headings keep their source markup and no contents list is written. -->
    <xsl:variable name="tableOfContents" select="normalize-space(/pages/all/tableOfContents) = 'true'"/>
    <xsl:variable name="tocMinSections" as="xs:integer" select="(/pages/all/tableOfContents/@minSections[. castable as xs:integer]/xs:integer(.), 4)[1]"/>

    <!-- Heading text for the contents list and its anchor. Emoji are dropped because Saxon 13.0 can fail
         with an ArrayIndexOutOfBoundsException when processing strings that contain them (see search-index.xsl). -->
    <xsl:function name="func:headingText" as="xs:string">
        <xsl:param name="text" as="xs:string"/>
        <xsl:sequence select="normalize-space(translate(codepoints-to-string(string-to-codepoints($text)[. lt 65536]), '&#160;&#173;', ' '))"/>
    </xsl:function>

    <!-- Readable anchor from heading text: "Größe & CO₂" becomes "groesse-co2". -->
    <xsl:function name="func:slug" as="xs:string">
        <xsl:param name="text" as="xs:string"/>
        <xsl:variable name="german" select="lower-case($text) => replace('ä', 'ae') => replace('ö', 'oe') => replace('ü', 'ue') => replace('ß', 'ss')"/>
        <xsl:variable name="ascii" select="replace(normalize-unicode($german, 'NFKD'), '\p{M}', '')"/>
        <xsl:variable name="slug" select="replace(replace($ascii, '[^a-z0-9]+', '-'), '^-|-$', '')"/>
        <xsl:sequence select="if ($slug != '') then $slug else 'abschnitt'"/>
    </xsl:function>

    <!-- First free anchor: $slug, else $slug-2, $slug-3 and so on. -->
    <xsl:function name="func:freeId" as="xs:string">
        <xsl:param name="slug" as="xs:string"/>
        <xsl:param name="number" as="xs:integer"/>
        <xsl:param name="used" as="xs:string*"/>
        <xsl:variable name="id" select="if ($number = 1) then $slug else concat($slug, '-', $number)"/>
        <xsl:sequence select="if ($id = $used) then func:freeId($slug, $number + 1, $used) else $id"/>
    </xsl:function>

    <!-- Anchors of all section headings of a page, keyed by generate-id(). They are assigned together because
         each one must differ from the others, from every id in the source and from ids of the generated page frame. -->
    <xsl:function name="func:headingIds" as="map(xs:string, xs:string)">
        <xsl:param name="body" as="element()"/>
        <xsl:iterate select="$body//h:h2">
            <xsl:param name="ids" as="map(xs:string, xs:string)" select="map {}"/>
            <xsl:param name="used" as="xs:string*" select="root($body)//@id/string(), 'sidebar', 'backdrop', 'related-topics', $tocSubpagesId"/>
            <xsl:on-completion select="$ids"/>
            <xsl:variable name="id" select="if (normalize-space(@id) != '') then string(@id) else func:freeId(func:slug(func:headingText(string(.))), 1, $used)"/>
            <xsl:next-iteration>
                <xsl:with-param name="ids" select="map:put($ids, generate-id(.), $id)"/>
                <xsl:with-param name="used" select="$used, $id"/>
            </xsl:next-iteration>
        </xsl:iterate>
    </xsl:function>
    <!-- Anchor of the generated subpage cards, which are listed as the last section. -->
    <xsl:variable name="tocSubpagesId" select="func:slug(func:label('Unterkategorien', 'Subpages'))"/>

    <!-- Append "?v=hash" to a local CSS/JS URL as seen from the page at $pageLink; other URLs are returned unchanged. -->
    <xsl:function name="func:assetUrl">
        <xsl:param name="url"/>
        <xsl:param name="pageLink"/>
        <xsl:variable name="u" select="string($url)"/>
        <xsl:variable name="local" select="exists($assetDoc) and $u != '' and not(contains($u, '?')) and not(contains($u, '#')) and not(starts-with($u, '//')) and not(matches($u, '^[a-zA-Z][a-zA-Z0-9+.-]*:'))"/>
        <xsl:variable name="resolved" select="if ($local) then replace(substring-after(resolve-uri($u, concat('http://dummy/', $pageLink)), 'http://dummy/'), '%20', ' ') else ''"/>
        <xsl:variable name="v" select="if ($resolved != '') then string((key('asset-version', $resolved, $assetDoc)/@v)[1]) else ''"/>
        <xsl:sequence select="if ($v != '') then concat($u, '?v=', $v) else $u"/>
    </xsl:function>

    <!-- Pass site metadata and root-page context through the page tree for each generated document. -->
    <xsl:template match="/pages">
        <xsl:variable name="all" select="all"/>
        <xsl:variable name="rootImg" select="(//page[@link='index.html']/@img)[1]"/>
        <xsl:variable name="topPages" select="page/page"/>
        <xsl:apply-templates select="page">
            <xsl:with-param name="all" select="$all"/>
            <xsl:with-param name="rootImg" select="$rootImg"/>
            <xsl:with-param name="topPages" select="$topPages"/>
        </xsl:apply-templates>
    </xsl:template>

    <!-- Enhance each indexed page; the sitemap uses its generated dest snapshot instead of a source file. -->
    <xsl:template match="page">
        <xsl:param name="all"/>
        <xsl:param name="rootImg"/>
        <xsl:param name="topPages"/>
        <xsl:variable name="page" select="."/>
        <xsl:variable name="src" select="@link"/>

        <!-- Pfadtiefe berechnen -->
        <xsl:variable name="depth" select="string-length(@link) - string-length(translate(@link, '/', ''))"/>
        <xsl:variable name="scriptPrefix" select="string-join(for $i in 1 to $depth return '..', '/')"/>

        <!-- Saxon rejects reading and writing the same URI in one transform, so read the sitemap snapshot. -->
        <xsl:variable name="doc" select="if ($src = 'sitemap/index.html' and $sitemapHtmlFile != '') then document($sitemapHtmlFile) else document($src)"/>
<!--        <xsl:message>transform: <xsl:value-of select="$src"/></xsl:message>-->
        <!-- Preserve the sitemap's final dest path; other pages keep their existing indexed result URI. -->
        <xsl:result-document href="{if ($src = 'sitemap/index.html' and $sitemapOutputFile != '') then $sitemapOutputFile else $src}">
            <xsl:apply-templates select="$doc">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
                <xsl:with-param name="topPages" select="$topPages"/>
            </xsl:apply-templates>
        </xsl:result-document>
        <!-- Auch verschachtelte pages weiter verarbeiten -->
        <xsl:apply-templates select="page">
            <xsl:with-param name="all" select="$all"/>
            <xsl:with-param name="rootImg" select="$rootImg"/>
            <xsl:with-param name="topPages" select="$topPages"/>
        </xsl:apply-templates>
    </xsl:template>

    <!-- HEAD erweitern – ohne Prefix -->
    <xsl:template match="h:head">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>

        <xsl:variable name="pageUrl" select="concat($all/address,func:shortenUrl($page/@link))"/>
        <xsl:variable name="desc" select="if (string(//h:meta[@name='description']/@content) != '') then string(//h:meta[@name='description']/@content) else string($page/@description)"/>
        <xsl:variable name="fallbackImg" select="if (string($rootImg) != '') then $rootImg else string(($page/ancestor-or-self::pages/page[@link='index.html']/@img)[1])"/>
        <xsl:variable name="resolvedImg" select="if (string($page/@img) != '') then $page/@img else $fallbackImg"/>
        <head>
            <xsl:copy-of select="@*"/>
            <xsl:apply-templates select="node()">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
            <xsl:if test="not(//h:meta[@name='description']) and string($desc) != ''">
                <meta name="description" content="{$desc}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='viewport'])">
                <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
            </xsl:if> <!-- extreme important for mobile first indexing -->
            <xsl:if test="not(//h:meta[@name='robots'])">
                <meta name="robots" content="index, follow"/>
            </xsl:if>

            <xsl:if test="not(//h:link[@rel='canonical'])">
                <link rel="canonical" href="{$pageUrl}"/>
            </xsl:if> <!-- avoid duplicate content. remove file-ending. f.e. https://football-better.com/index -->

            <!-- OPEN GRAPH (Social Media Vorschau) / Facebook / LinkedIn -->
            <xsl:if test="not(//h:meta[@property='og:type'])">
                <meta property="og:type" content="website"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:url'])">
                <meta property="og:url" content="{$pageUrl}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:title'])">
                <meta property="og:title" content="{//h:title}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:description']) and string($desc) != ''">
                <meta property="og:description" content="{$desc}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:image'])">
                <meta property="og:image" content="{concat($all/address,$resolvedImg)}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:locale'])">
                <meta property="og:locale" content="{$all/locale}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@property='og:site_name'])">
                <meta property="og:site_name" content="{$all/name}"/>
            </xsl:if>

            <!-- Twitter / X -->
            <xsl:if test="not(//h:meta[@name='twitter:card'])">
                <meta name="twitter:card" content="summary_large_image"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='twitter:url'])">
                <meta name="twitter:url" content="{$pageUrl}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='twitter:title'])">
                <meta name="twitter:title" content="{//h:title}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='twitter:description']) and string($desc) != ''">
                <meta name="twitter:description" content="{$desc}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='twitter:image'])">
                <meta name="twitter:image" content="{concat($all/address,$resolvedImg)}"/>
            </xsl:if>
            <xsl:if test="not(//h:meta[@name='twitter:creator'])">
                <meta name="twitter:creator" content="{$all/twitter_creator}"/>
            </xsl:if>

            <!-- Standard-Favicon für Browser-Tabs (.ico oder .png) -->
            <link rel="icon" href="{func:pathToRoot($scriptPrefix,'favicon.ico')}" sizes="any"/>

            <!-- Für Apple-Geräte (Home-Bildschirm) -->
            <link rel="apple-touch-icon" href="{func:pathToRoot($scriptPrefix,'apple-touch-icon.png')}"/>

            <!-- scripts and css-links -->
            <xsl:text>&#10;</xsl:text>
            <!-- uiLanguage is read by uiText() in header.js; without it the scripts use their German texts. -->
            <script>const pathToRoot = '<xsl:value-of select="func:pathToRoot($scriptPrefix,'')"/>';
                const pathToThis = '<xsl:value-of select="$page/@link"/>';<xsl:if test="$englishLabels">
                const uiLanguage = 'en';</xsl:if><xsl:text>
            </xsl:text></script>
            <xsl:text>&#10;</xsl:text>
            <!-- Script einfügen -->
            <script src="{func:assetUrl(func:pathToRoot($scriptPrefix,'header.js'), $page/@link)}"
                    data-menu-url="{func:pathToRoot($scriptPrefix,'index.json')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <!-- After header.js, whose functions it uses. -->
            <xsl:if test="$siteSearch">
                <script src="{func:assetUrl(func:pathToRoot($scriptPrefix,'site-search.js'), $page/@link)}"
                        data-search-url="{func:pathToRoot($scriptPrefix,'search-index.json')}" defer="defer"/>
                <link rel="stylesheet" href="{func:assetUrl(func:pathToRoot($scriptPrefix,'site-search.css'), $page/@link)}"/>
                <xsl:text>&#10;</xsl:text>
            </xsl:if>
            <script src="{func:pathToRoot($scriptPrefix,'keywords-data.js')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <script src="{func:assetUrl(func:pathToRoot($scriptPrefix,'keywords.js'), $page/@link)}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <link rel="stylesheet" href="{func:assetUrl(func:pathToRoot($scriptPrefix,'menu.css'), $page/@link)}"/>
            <xsl:text>&#10;</xsl:text>
            <link rel="stylesheet" href="{func:assetUrl(func:pathToRoot($scriptPrefix,'keywords.css'), $page/@link)}"/>
            <!--       <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'style.css')}"/>-->

            <!-- <script type="application/ld+json"> -->
            <xsl:text>&#10;</xsl:text>
            <xsl:if test="not(//h:script[@type='application/ld+json'])">
                <xsl:call-template name="ld-json">
                    <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                    <xsl:with-param name="all" select="$all"/>
                    <xsl:with-param name="page" select="$page"/>
                    <xsl:with-param name="rootImg" select="$rootImg"/>
                    <xsl:with-param name="desc" select="$desc"/>
                </xsl:call-template>
            </xsl:if>
            <xsl:text>&#10;</xsl:text>

            <!-- Read Matomo settings from this site's index and omit tracking unless both values are configured.
                 The host of the site address is required too, because tracking is limited to that host. -->
            <xsl:variable name="siteHost" select="lower-case(replace(normalize-space($all/address), '^([a-z]+:)?//(www\.)?([^/:]+).*$', '$3', 'i'))"/>
            <xsl:if test="normalize-space($all/matomo/url) != '' and normalize-space($all/matomo/siteId) != '' and $siteHost != ''">
                <script defer="defer">
                    var _paq = window._paq = window._paq || [];
                    /* tracker methods like "setCustomDimension" should be called before "trackPageView" */
                    <!-- Opt-in cookieless tracking: disableCookies must precede trackPageView so that the
                         first request already sets no cookies. Sites without the flag keep the previous output. -->
                    <xsl:if test="normalize-space($all/matomo/disableCookies) = 'true'">
                    _paq.push(['disableCookies']);
                    </xsl:if>
                    _paq.push(['trackPageView']);
                    _paq.push(['enableLinkTracking']);
                    (function() {
                    <!-- Local previews use the same generated pages as production, so the check must run in the
                         browser. Returning before matomo.js is loaded keeps test visits out of the live statistics.
                         Only the site's own host is allowed: a list of local names would miss LAN addresses,
                         machine names and file://. -->
                    if (location.hostname.replace(/^www\./, '') !== '<xsl:value-of select="$siteHost"/>') return;
                    var u="<xsl:value-of select="$all/matomo/url"/>";
                    _paq.push(['setTrackerUrl', u+'matomo.php']);
                    _paq.push(['setSiteId', '<xsl:value-of select="$all/matomo/siteId"/>']);
                    var d=document, g=d.createElement('script'), s=d.getElementsByTagName('script')[0];
                    g.async=true; g.src=u+'matomo.js'; s.parentNode.insertBefore(g,s);
                    })();
                </script>
            </xsl:if>
        </head>
    </xsl:template>

    <xsl:template match="h:body">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:param name="topPages"/>
        <xsl:variable name="hasSubpages" select="$page/page and not($page/@link = 'index.html')"/>
        <!-- The home page and the sitemap are navigation themselves; toc="false" on a <page> excludes others. -->
        <xsl:variable name="tocIds" as="map(xs:string, xs:string)" select="if ($tableOfContents) then func:headingIds(.) else map {}"/>
        <xsl:variable name="showToc" select="$tableOfContents and .//h:h2 and not($page/@toc = 'false')
            and not($page/@link = ('index.html', 'sitemap/index.html'))
            and count(.//h:h2) + (if ($hasSubpages) then 1 else 0) ge $tocMinSections"/>
        <!-- The list goes before the first section, so the intro stays at the top of the page. The first h2 may
             be wrapped, therefore this is the body child that contains it. -->
        <xsl:variable name="firstSection" select="if ($showToc) then *[descendant-or-self::h:h2][1] else ()"/>
        <xsl:variable name="tocSide" as="element()?">
            <xsl:if test="$showToc and h:h1[. &lt;&lt; $firstSection]">
                <nav class="toc-side" aria-label="{func:label('Inhaltsverzeichnis', 'Contents')}">
                    <div class="toc-side-title"><xsl:value-of select="func:label('Inhaltsverzeichnis', 'Contents')"/></div>
                    <xsl:call-template name="toc-list">
                        <xsl:with-param name="headings" select=".//h:h2"/>
                        <xsl:with-param name="tocIds" select="$tocIds"/>
                        <xsl:with-param name="hasSubpages" select="$hasSubpages"/>
                    </xsl:call-template>
                </nav>
            </xsl:if>
        </xsl:variable>
        <body class="{if ($page/@link = 'index.html') then 'page-index' else 'page-sub'}">
            <!-- header insert -->
            <xsl:call-template name="menu-header">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="topPages" select="$topPages"/>
            </xsl:call-template>

            <xsl:call-template name="menu-sidebar">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
            </xsl:call-template>

            <!-- Breadcrumbs directly below header, only on subpages -->
            <xsl:call-template name="breadcrumb-bar">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
            </xsl:call-template>

            <!-- move former body content into main -->
            <main>
                <xsl:apply-templates select="@* | node()[empty($firstSection) or . &lt;&lt; $firstSection]">
                    <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                    <xsl:with-param name="all" select="$all"/>
                    <xsl:with-param name="page" select="$page"/>
                    <xsl:with-param name="rootImg" select="$rootImg"/>
                    <xsl:with-param name="tocIds" select="$tocIds" tunnel="yes"/>
                    <xsl:with-param name="tocSide" select="$tocSide" tunnel="yes"/>
                </xsl:apply-templates>
                <xsl:if test="$showToc">
                    <xsl:call-template name="table-of-contents">
                        <xsl:with-param name="headings" select=".//h:h2"/>
                        <xsl:with-param name="tocIds" select="$tocIds"/>
                        <xsl:with-param name="hasSubpages" select="$hasSubpages"/>
                    </xsl:call-template>
                    <xsl:apply-templates select="node()[not(. &lt;&lt; $firstSection)]">
                        <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                        <xsl:with-param name="all" select="$all"/>
                        <xsl:with-param name="page" select="$page"/>
                        <xsl:with-param name="rootImg" select="$rootImg"/>
                        <xsl:with-param name="tocIds" select="$tocIds" tunnel="yes"/>
                    </xsl:apply-templates>
                </xsl:if>
                <xsl:if test="$hasSubpages">
                    <h2><xsl:if test="$tableOfContents"><xsl:attribute name="id" select="$tocSubpagesId"/></xsl:if><xsl:value-of select="func:label('Unterkategorien', 'Subpages')"/></h2>
                    <div class="card-container">
                        <xsl:for-each select="$page/page">
                        <a href="{func:shortenUrl(func:relative-path($page/@link,@link))}">
                            <div class="card">
                                <!--            <xsl:message>base: <xsl:value-of select="$page/@link"/> target: <xsl:value-of select="@imgsmall"/> relative:<xsl:value-of select="func:relative-path($page/@link,@imgsmall)"/></xsl:message>-->
                                <xsl:variable name="cardImgPath" select="string(@imgsmall)"/>
                                <xsl:variable name="cardDim" select="if ($cardImgPath != '' and $dimDoc) then key('image-dim', $cardImgPath, $dimDoc) else ()"/>
                                <img src="{func:relative-path($page/@link,@imgsmall)}" class="card-image"
                                     alt="{concat(func:label('Vorschaubild für ', 'Preview image for '),@title)}"
                                     loading="lazy" decoding="async">
                                    <xsl:if test="$cardDim">
                                        <xsl:attribute name="width" select="$cardDim/@width"/>
                                        <xsl:attribute name="height" select="$cardDim/@height"/>
                                    </xsl:if>
                                </img>
                                <div class="card-content">
                                    <h3 class="card-title">
                                        <xsl:value-of select="@title"/>
                                    </h3>
                                    <p class="card-description">
                                        <xsl:value-of select="@description"/>
                                    </p>
                                </div>
                            </div>
                        </a>
                        </xsl:for-each>
                    </div>
                </xsl:if>

                <!-- Page navigation follows the subpage cards (or the article on leaf pages), before the related topics. -->
                <xsl:if test="not($page/@link = 'index.html')">
                    <div class="page-nav-container">
                        <nav class="page-nav" id="pageNav" aria-label="{func:label('Seiten-Navigation', 'Page navigation')}"></nav>
                    </div>
                </xsl:if>

                <div id="related-topics" class="related-topics-container"></div>
            </main>

        </body>
    </xsl:template>

    <!-- Contents list, expanded on load. <details> lets visitors collapse it without JavaScript.
         data-toc on an h2 supplies a shorter entry than the heading itself. -->
    <xsl:template name="table-of-contents">
        <xsl:param name="headings" as="element()*"/>
        <xsl:param name="tocIds" as="map(xs:string, xs:string)"/>
        <xsl:param name="hasSubpages" as="xs:boolean"/>
        <nav class="toc" aria-label="{func:label('Inhalt', 'Contents')}">
            <details open="open">
                <summary class="toc-summary">
                    <span class="toc-title"><xsl:value-of select="func:label('Inhalt', 'Contents')"/></span>
                    <span class="toc-count"><xsl:value-of select="count($headings) + (if ($hasSubpages) then 1 else 0), func:label('Abschnitte', 'sections')"/></span>
                </summary>
                <xsl:call-template name="toc-list">
                    <xsl:with-param name="headings" select="$headings"/>
                    <xsl:with-param name="tocIds" select="$tocIds"/>
                    <xsl:with-param name="hasSubpages" select="$hasSubpages"/>
                </xsl:call-template>
            </details>
        </nav>
    </xsl:template>

    <!-- Entries shared by the list after the intro and the box beside the title. -->
    <xsl:template name="toc-list">
        <xsl:param name="headings" as="element()*"/>
        <xsl:param name="tocIds" as="map(xs:string, xs:string)"/>
        <xsl:param name="hasSubpages" as="xs:boolean"/>
        <ol class="toc-list">
            <xsl:for-each select="$headings">
                <li><a href="#{$tocIds(generate-id(.))}"><xsl:value-of select="func:headingText(string((@data-toc[normalize-space(.) != ''], .)[1]))"/></a></li>
            </xsl:for-each>
            <xsl:if test="$hasSubpages">
                <li><a href="#{$tocSubpagesId}"><xsl:value-of select="func:label('Unterkategorien', 'Subpages')"/></a></li>
            </xsl:if>
        </ol>
    </xsl:template>

    <!-- Put the contents box for wide screens directly before the page title, so that it can float beside the
         title, the intro and the first sections. The site's stylesheet shows either this box or the list after
         the intro: a float cannot move up in the page, and on phones the title must come first. -->
    <xsl:template match="h:body/h:h1[$tableOfContents]">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:param name="tocSide" as="element()?" tunnel="yes"/>
        <xsl:if test="not(preceding-sibling::h:h1)">
            <xsl:copy-of select="$tocSide"/>
        </xsl:if>
        <xsl:next-match>
            <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
            <xsl:with-param name="all" select="$all"/>
            <xsl:with-param name="page" select="$page"/>
            <xsl:with-param name="rootImg" select="$rootImg"/>
        </xsl:next-match>
    </xsl:template>

    <!-- Give section headings their anchor, also on pages without a contents list, so sections can be linked.
         tocIds is a tunnel parameter because a heading can be nested below elements copied by other templates. -->
    <xsl:template match="h:h2[$tableOfContents]">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:param name="tocIds" as="map(xs:string, xs:string)" tunnel="yes"/>
        <h2 id="{$tocIds(generate-id(.))}">
            <xsl:apply-templates select="(@* except (@id, @data-toc)) | node()">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
        </h2>
    </xsl:template>

    <!-- append domain name to page title if not already contained -->
    <xsl:template match="h:title">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <title>
            <xsl:choose>
                <xsl:when test="contains(., $all/name)">
                    <xsl:value-of select="."/>
                </xsl:when>
                <xsl:otherwise>
                    <xsl:value-of select="."/>
                    <xsl:text> | </xsl:text>
                    <xsl:value-of select="$all/name"/>
                </xsl:otherwise>
            </xsl:choose>
        </title>
    </xsl:template>

    <xsl:template name="menu-header">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="topPages"/>
        <header class="site-header">
            <div class="header-container">
                <div class="header-left">
                    <button id="sidebar-toggle" class="menu-toggle" aria-label="{func:label('Menü öffnen', 'Open menu')}" title="{func:label('Menü', 'Menu')}">
                        <span>☰</span>
                    </button>
                    <a href="{func:pathToRoot($scriptPrefix,'')}" class="brand-link">
                        <div class="logo">
                            <xsl:if test="$all/logo">
                                <xsl:variable name="logoPath" select="string($all/logo)"/>
                                <xsl:variable name="logoDim" select="if ($logoPath != '' and $dimDoc) then key('image-dim', $logoPath, $dimDoc) else ()"/>
                                <img src="{func:pathToRoot($scriptPrefix,$all/logo)}" alt="logo" class="logo">
                                    <xsl:if test="$logoDim">
                                        <xsl:attribute name="width" select="$logoDim/@width"/>
                                        <xsl:attribute name="height" select="$logoDim/@height"/>
                                    </xsl:if>
                                </img>
                            </xsl:if>
                            <xsl:if test="$all/name">
                                <span class="logo-text">
                                    <xsl:value-of select="$all/name"/>
                                </span>
                            </xsl:if>
                        </div>
                    </a>
                </div>

                <nav class="site-nav" aria-label="{func:label('Hauptnavigation', 'Main navigation')}">
                    <xsl:for-each select="root($page)/pages/page/page">
                        <a href="{func:pathToRoot($scriptPrefix, func:shortenUrl(@link))}" class="nav-item">
                            <xsl:if test="$page/ancestor-or-self::page[@link = current()/@link]">
                                <xsl:attribute name="class">nav-item active</xsl:attribute>
                            </xsl:if>
                            <xsl:value-of select="if (normalize-space(@navtitle) != '') then normalize-space(@navtitle) else string(@title)"/>
                        </a>
                    </xsl:for-each>
                </nav>

                <div class="header-actions">
                    <xsl:if test="$siteSearch">
                        <!-- Shares the tag cloud button's class so both header buttons follow the site's styling. -->
                        <button id="search-toggle" class="tagcloud-btn" aria-label="{func:label('Suche öffnen', 'Open search')}" title="{func:label('Suche', 'Search')}">
                            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" aria-hidden="true">
                                <circle cx="10.5" cy="10.5" r="6.5"/>
                                <path d="M15.5 15.5 21 21"/>
                            </svg>
                        </button>
                    </xsl:if>
                    <button id="tagcloud-toggle" class="tagcloud-btn" aria-label="{func:label('Schlagwörter / Tag-Cloud öffnen', 'Open keywords / tag cloud')}" title="{func:label('Schlagwörter-Übersicht', 'Keyword overview')}">
                        <span>#</span>
                    </button>
                </div>
            </div>
        </header>
    </xsl:template>

    <xsl:template name="menu-sidebar">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>

        <!-- Sidebar Overlay Backdrop -->
        <div id="backdrop" class="backdrop"></div>

        <!-- Off-Canvas Sidebar -->
        <aside id="sidebar" class="sidebar">
            <div class="sidebar-header">
                <div class="sidebar-title">Navigation</div>
                <button id="sidebar-close" class="close-btn" aria-label="{func:label('Menü schließen', 'Close menu')}">✕</button>
            </div>

            <div class="search-container">
                <input type="text" id="menu-search" class="search-input" placeholder="{if ($siteSearch) then func:label('Seite durchsuchen...', 'Search site...') else func:label('Menü durchsuchen...', 'Search menu...')}">
                    <xsl:if test="$siteSearch">
                        <xsl:attribute name="aria-label" select="func:label('Seite durchsuchen', 'Search site')"/>
                        <xsl:attribute name="autocomplete">off</xsl:attribute>
                    </xsl:if>
                </input>
            </div>

            <nav class="tree-nav">
                <ul class="tree-special-nav">
                    <li class="tree-node">
                        <div class="item-row">
                            <a class="item-link open-tag-cloud" href="#" role="button" aria-label="{func:label('Schlagwörter &amp; Rechner Übersicht öffnen', 'Open keywords &amp; tools overview')}">
                                <span class="item-menu-hash">#</span>
                                <span class="item-text"><xsl:value-of select="func:label('Schlagwörter &amp; Rechner', 'Keywords &amp; Tools')"/></span>
                            </a>
                        </div>
                    </li>
                </ul>
                <ul id="tree-root"></ul>
                <xsl:if test="$siteSearch">
                    <div id="site-search-results" class="site-search-results" hidden="hidden"></div>
                </xsl:if>
            </nav>
        </aside>
    </xsl:template>

    <xsl:template name="breadcrumb-bar">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>

        <xsl:if test="not($page/@link = 'index.html')">
            <div class="breadcrumb-bar">
                <div class="breadcrumb-container" id="breadcrumbNav">
                    <nav class="breadcrumb-trail" aria-label="Breadcrumb">
                        <ol class="breadcrumb-list" itemscope="" itemtype="https://schema.org/BreadcrumbList">
                            <!-- Home Token -->
                            <li class="breadcrumb-item breadcrumb-home" itemprop="itemListElement" itemscope="" itemtype="https://schema.org/ListItem">
                                <a href="{func:pathToRoot($scriptPrefix,'')}" class="breadcrumb-link" title="{func:label('Startseite', 'Home')}" aria-label="{func:label('Startseite', 'Home')}" itemprop="item">
                                    <svg class="breadcrumb-home-icon" viewBox="0 0 24 24" width="18" height="18" fill="currentColor" aria-hidden="true">
                                        <path d="M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z"/>
                                    </svg>
                                    <span class="visually-hidden" itemprop="name"><xsl:value-of select="func:label('Startseite', 'Home')"/></span>
                                </a>
                                <meta itemprop="position" content="1"/>
                            </li>

                            <!-- Ancestor Pages -->
                            <xsl:for-each select="$page/ancestor::page[not(@link = 'index.html')]">
                                <li class="breadcrumb-separator" aria-hidden="true">
                                    <span class="chevron">›</span>
                                </li>
                                <li class="breadcrumb-item" itemprop="itemListElement" itemscope="" itemtype="https://schema.org/ListItem">
                                    <a href="{func:pathToRoot($scriptPrefix, func:shortenUrl(@link))}" class="breadcrumb-link" itemprop="item">
                                        <span itemprop="name"><xsl:value-of select="if (normalize-space(@navtitle) != '') then normalize-space(@navtitle) else string(@title)"/></span>
                                    </a>
                                    <meta itemprop="position" content="{position() + 1}"/>
                                </li>
                            </xsl:for-each>

                            <!-- Current Page Token (Clickable) -->
                            <li class="breadcrumb-separator" aria-hidden="true">
                                <span class="chevron">›</span>
                            </li>
                            <li class="breadcrumb-item active" itemprop="itemListElement" itemscope="" itemtype="https://schema.org/ListItem">
                                <a href="{func:pathToRoot($scriptPrefix, func:shortenUrl($page/@link))}" class="breadcrumb-link active" aria-current="page" itemprop="item">
                                    <span itemprop="name"><xsl:value-of select="if (normalize-space($page/@navtitle) != '') then normalize-space($page/@navtitle) else string($page/@title)"/></span>
                                </a>
                                <meta itemprop="position" content="{count($page/ancestor::page[not(@link = 'index.html')]) + 2}"/>
                            </li>
                        </ol>
                    </nav>

                </div>
            </div>
        </xsl:if>
    </xsl:template>

    <!-- Build Schema.org as XSLT maps and arrays so Saxon handles JSON value types and escaping. -->
    <xsl:template name="ld-json">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <!-- Same value as the page's meta description, including its index.xml fallback. -->
        <xsl:param name="desc" as="xs:string"/>
        <xsl:if test="not($page/@schema = 'none')">
            <xsl:variable name="pageUrl" select="concat($all/address,func:shortenUrl($page/@link))"/>
            <xsl:variable name="fallbackImg" select="if (string($rootImg) != '') then $rootImg else string(($page/ancestor-or-self::pages/page[@link='index.html']/@img)[1])"/>
            <xsl:variable name="resolvedImg" select="if (string($page/@img) != '') then $page/@img else $fallbackImg"/>
            <xsl:variable name="schemaType" select="if ($page/@schema) then string($page/@schema) else (if ($page/page) then 'CollectionPage' else 'TechArticle')"/>
            <xsl:variable name="pageTimestamp" select="string($sourceTimestamps[@link = string($page/@link)][1]/@modified)"/>
            <xsl:variable name="pageObjectBase" as="map(*)">
                <xsl:choose>
                    <xsl:when test="$page/page">
                        <xsl:sequence select="map {
                            '@type': $schemaType,
                            '@id': concat($pageUrl, '#webpage'),
                            'url': $pageUrl,
                            'name': string(//h:title),
                            'headline': string(//h:title),
                            'description': $desc,
                            'inLanguage': $siteLanguageTag,
                            'publisher': map {
                                '@type': 'Organization',
                                'name': string($all/name),
                                'url': string($all/address)
                            },
                            'author': map {
                                '@type': 'Organization',
                                'name': string($all/name),
                                'url': string($all/address)
                            },
                            'isPartOf': map {
                                '@type': 'WebSite',
                                '@id': concat($all/address, '#website')
                            },
                            'image': concat($all/address, $resolvedImg),
                            'primaryImageOfPage': map {
                                '@type': 'ImageObject',
                                'url': concat($all/address, $resolvedImg)
                            }
                        }"/>
                    </xsl:when>
                    <xsl:otherwise>
                        <xsl:sequence select="map {
                            '@type': $schemaType,
                            '@id': concat($pageUrl, if ($schemaType = 'TechArticle') then '#article' else '#webpage'),
                            'url': $pageUrl,
                            'name': string(//h:title),
                            'headline': string(//h:title),
                            'description': $desc,
                            'isPartOf': map {
                                '@type': 'WebSite',
                                '@id': concat($all/address, '#website')
                            },
                            'image': concat($all/address, $resolvedImg),
                            'primaryImageOfPage': map {
                                '@type': 'ImageObject',
                                'url': concat($all/address, $resolvedImg)
                            },
                            'mainEntityOfPage': $pageUrl,
                            'inLanguage': $siteLanguageTag,
                            'publisher': map {
                                '@type': 'Organization',
                                'name': string($all/name),
                                'url': string($all/address)
                            },
                            'author': map {
                                '@type': 'Organization',
                                'name': string($all/name),
                                'url': string($all/address)
                            }
                        }"/>
                    </xsl:otherwise>
                </xsl:choose>
            </xsl:variable>
            <!-- Add a modification date only when Java found a source XHTML timestamp. -->
            <xsl:variable name="pageObject" as="map(*)" select="if ($pageTimestamp != '') then map:put($pageObjectBase, 'dateModified', $pageTimestamp) else $pageObjectBase"/>
            <!-- Collections include their child pages as ItemList entries; leaf pages contain only their page object. -->
            <xsl:variable name="graph" as="array(*)">
                <xsl:choose>
                    <xsl:when test="$page/page">
                        <xsl:sequence select="array {
                            $pageObject,
                            map {
                                '@type': 'ItemList',
                                '@id': concat($pageUrl, '#topics'),
                                'name': func:label('Spartipps nach Kategorien', 'Subpages'),
                                'itemListElement': array {
                                    for $topic in $page/page
                                    return map {
                                        '@type': 'ListItem',
                                        'position': count($topic/preceding-sibling::page) + 1,
                                        'name': string($topic/@title),
                                        'url': func:shortenUrl($topic/@link)
                                    }
                                }
                            }
                        }"/>
                    </xsl:when>
                    <xsl:otherwise>
                        <xsl:sequence select="[$pageObject]"/>
                    </xsl:otherwise>
                </xsl:choose>
            </xsl:variable>
            <xsl:variable name="jsonLd" select="map {
                '@context': 'https://schema.org',
                '@graph': $graph
            }"/>
            <!-- Serialize the structured map as JSON rather than assembling JSON text by concatenation. -->
            <script type="application/ld+json">
                <xsl:value-of select="serialize($jsonLd, map {'method': 'json'})"/>
            </script>
        </xsl:if>
    </xsl:template>


    <!-- Enhanced IMG handling: width, height, lazy-loading -->
    <xsl:template match="h:img">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>

        <xsl:variable name="src" select="string(@src)"/>
        <xsl:variable name="resolvedPath" select="if (starts-with($src, 'http://') or starts-with($src, 'https://')) then '' else replace(substring-after(resolve-uri($src, concat('http://dummy/', $page/@link)), 'http://dummy/'), '%20', ' ')"/>
        <xsl:variable name="dim" select="if ($resolvedPath != '' and $dimDoc) then key('image-dim', $resolvedPath, $dimDoc) else ()"/>

        <img>
            <xsl:copy-of select="@*"/>
            <!-- Add width and height if not present -->
            <xsl:if test="not(@width) and $dim">
                <xsl:attribute name="width" select="$dim/@width"/>
            </xsl:if>
            <xsl:if test="not(@height) and $dim">
                <xsl:attribute name="height" select="$dim/@height"/>
            </xsl:if>

            <!-- Lazy loading: all images except the first image on the page -->
            <xsl:if test="not(@loading)">
                <xsl:choose>
                    <xsl:when test="count(preceding::h:img) = 0">
                        <xsl:attribute name="fetchpriority" select="'high'"/>
                    </xsl:when>
                    <xsl:otherwise>
                        <xsl:attribute name="loading" select="'lazy'"/>
                        <xsl:if test="not(@decoding)">
                            <xsl:attribute name="decoding" select="'async'"/>
                        </xsl:if>
                    </xsl:otherwise>
                </xsl:choose>
            </xsl:if>
            <xsl:apply-templates select="node()">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
        </img>
    </xsl:template>

    <!-- Cache busting for stylesheet and script URLs written in the source pages (e.g. style.css, scripts.min.js). -->
    <xsl:template match="h:link/@href | h:script/@src">
        <xsl:param name="page"/>
        <xsl:attribute name="{local-name()}" select="func:assetUrl(., string($page/@link))"/>
    </xsl:template>

    <xsl:template match="*">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:element name="{local-name()}">
            <xsl:apply-templates select="@* | node()">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
        </xsl:element>
    </xsl:template>

    <!-- Standard-Kopie -->
    <xsl:template match="node()|@*" priority="-1">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:copy>
            <xsl:apply-templates select="node()|@*">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
        </xsl:copy>
    </xsl:template>


</xsl:stylesheet>
