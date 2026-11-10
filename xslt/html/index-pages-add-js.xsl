<xsl:stylesheet
        version="3.0"
        xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
        xmlns:h="http://www.w3.org/1999/xhtml"
        xmlns:func="urn:my-functions"
        exclude-result-prefixes="func h">   <!-- Default XHTML -->
    <xsl:include href="../util/util.xsl"/>
    <xsl:output method="html" version="5" omit-xml-declaration="yes"/>

    <xsl:param name="imageDimensionsFile" select="''"/>
    <xsl:variable name="dimDoc" select="if ($imageDimensionsFile != '' and doc-available($imageDimensionsFile)) then doc($imageDimensionsFile) else if (doc-available('image-dimensions.xml')) then doc('image-dimensions.xml') else ()"/>
    <xsl:key name="image-dim" match="image" use="@path"/>

    <!-- Root page -->
    <xsl:template match="/pages">
        <xsl:variable name="all" select="all"/>
        <xsl:variable name="rootImg" select="(//page[@link='index.html']/@img)[1]"/>
        <xsl:apply-templates select="*">
            <xsl:with-param name="all" select="$all"/>
            <xsl:with-param name="rootImg" select="$rootImg"/>
        </xsl:apply-templates>
    </xsl:template>

    <!-- Jede page erzeugt ein neues XHTML-Dokument -->
    <xsl:template match="page">
        <xsl:param name="all"/>
        <xsl:param name="rootImg"/>
        <xsl:variable name="page" select="."/>
        <xsl:variable name="src" select="@link"/>

        <!-- Pfadtiefe berechnen -->
        <xsl:variable name="depth" select="string-length(@link) - string-length(translate(@link, '/', ''))"/>
        <xsl:variable name="scriptPrefix" select="string-join(for $i in 1 to $depth return '..', '/')"/>

        <xsl:variable name="doc" select="document($src)"/>
<!--        <xsl:message>transform: <xsl:value-of select="$src"/></xsl:message>-->
        <xsl:result-document href="{$src}">
            <xsl:apply-templates select="$doc">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
                <xsl:with-param name="rootImg" select="$rootImg"/>
            </xsl:apply-templates>
        </xsl:result-document>
        <!-- Auch verschachtelte pages weiter verarbeiten -->
        <xsl:apply-templates select="page">
            <xsl:with-param name="all" select="$all"/>
            <xsl:with-param name="rootImg" select="$rootImg"/>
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
        <xsl:message select="$pageUrl"/>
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
            <script>const pathToRoot = '<xsl:value-of select="func:pathToRoot($scriptPrefix,'')"/>';
                const pathToThis = '<xsl:value-of select="$page/@link"/>';
            </script>
            <xsl:text>&#10;</xsl:text>
            <!-- Script einfügen -->
            <script src="{func:pathToRoot($scriptPrefix,'index.js')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <script src="{func:pathToRoot($scriptPrefix,'header.js')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <script src="{func:pathToRoot($scriptPrefix,'keywords-data.js')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <script src="{func:pathToRoot($scriptPrefix,'keywords.js')}" defer="defer"/>
            <xsl:text>&#10;</xsl:text>
            <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'menu.css')}"/>
            <xsl:text>&#10;</xsl:text>
            <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'keywords.css')}"/>
            <!--       <link rel="stylesheet" href="{func:pathToRoot($scriptPrefix,'style.css')}"/>-->

            <!-- <script type="application/ld+json"> -->
            <xsl:text>&#10;</xsl:text>
            <xsl:if test="not(//h:script[@type='application/ld+json'])">
                <xsl:call-template name="ld-json">
                    <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                    <xsl:with-param name="all" select="$all"/>
                    <xsl:with-param name="page" select="$page"/>
                    <xsl:with-param name="rootImg" select="$rootImg"/>
                </xsl:call-template>
            </xsl:if>
            <xsl:text>&#10;</xsl:text>

            <!-- matomo tracking code -->
            <script defer="defer">
                var _paq = window._paq = window._paq || [];
                /* tracker methods like "setCustomDimension" should be called before "trackPageView" */
                _paq.push(['trackPageView']);
                _paq.push(['enableLinkTracking']);
                (function() {
                var u="//spare-benzin.de/matomo/";
                _paq.push(['setTrackerUrl', u+'matomo.php']);
                _paq.push(['setSiteId', '1']);
                var d=document, g=d.createElement('script'), s=d.getElementsByTagName('script')[0];
                g.async=true; g.src=u+'matomo.js'; s.parentNode.insertBefore(g,s);
                })();
            </script>
        </head>
    </xsl:template>

    <xsl:template match="h:body">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <body>
            <!-- header insert -->
            <xsl:call-template name="menu-header">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
            </xsl:call-template>

            <xsl:call-template name="menu-sidebar">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
            </xsl:call-template>


            <!-- move former body content into main -->
            <main>
                <xsl:apply-templates select="@* | node()">
                    <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                    <xsl:with-param name="all" select="$all"/>
                    <xsl:with-param name="page" select="$page"/>
                    <xsl:with-param name="rootImg" select="$rootImg"/>
                </xsl:apply-templates>
                <xsl:if test="$page/page">
                    <h2>Unterkategorien</h2>
                    <div class="card-container">
                        <xsl:for-each select="$page/page">
                        <a href="{func:shortenUrl(func:relative-path($page/@link,@link))}">
                            <div class="card">
                                <!--            <xsl:message>base: <xsl:value-of select="$page/@link"/> target: <xsl:value-of select="@imgsmall"/> relative:<xsl:value-of select="func:relative-path($page/@link,@imgsmall)"/></xsl:message>-->
                                <xsl:variable name="cardImgPath" select="string(@imgsmall)"/>
                                <xsl:variable name="cardDim" select="if ($cardImgPath != '' and $dimDoc) then key('image-dim', $cardImgPath, $dimDoc) else ()"/>
                                <img src="{func:relative-path($page/@link,@imgsmall)}" class="card-image"
                                     alt="{concat('Vorschaubild für ',@title)}"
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

                <div id="related-topics" class="related-topics-container"></div>
            </main>

            <!-- footer insert -->
            <xsl:call-template name="menu-footer">
                <xsl:with-param name="scriptPrefix" select="$scriptPrefix"/>
                <xsl:with-param name="all" select="$all"/>
                <xsl:with-param name="page" select="$page"/>
            </xsl:call-template>
        </body>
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
        <header class="site-header">
            <div class="header-container">
                <div class="button-group">
                    <button id="sidebar-toggle" class="menu-toggle" aria-label="Menü öffnen">
                        <span>☰</span>
                    </button>
                    <button id="tagcloud-toggle" class="tagcloud-btn" aria-label="Schlagwörter / Tag-Cloud öffnen" title="Schlagwörter-Übersicht">
                        <span>#</span>
                    </button>
                </div>
                <div id="breadcrumbNav"></div>
                
                <a href="{func:pathToRoot($scriptPrefix,'')}">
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
                            <span class="logo">
                                <xsl:value-of select="$all/name"/>
                            </span>
                        </xsl:if>
                    </div>
                </a>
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
                <button id="sidebar-close" class="close-btn" aria-label="Menü schließen">✕</button>
            </div>

            <div class="search-container">
                <input type="text" id="menu-search" class="search-input" placeholder="Menü durchsuchen..."/>
            </div>

            <nav class="tree-nav">
                <ul class="tree-special-nav">
                    <li class="tree-node">
                        <div class="item-row">
                            <a class="item-link open-tag-cloud" href="#" role="button" aria-label="Schlagwörter &amp; Rechner Übersicht öffnen">
                                <span class="item-menu-hash">#</span>
                                <span class="item-text">Schlagwörter &amp; Rechner</span>
                            </a>
                        </div>
                    </li>
                    <li class="tree-node">
                        <div class="item-row">
                            <a class="item-link" href="{func:pathToRoot($scriptPrefix,'sitemap/')}">
                                <span class="item-menu-sitemap">🗺️</span>
                                <span class="item-text">Sitemap</span>
                            </a>
                        </div>
                    </li>
                </ul>
                <ul id="tree-root"></ul>
            </nav>
        </aside>
    </xsl:template>

    <xsl:template name="menu-footer">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <!-- Seiten-Navigation vor dem Footer -->
        <div class="page-nav-container">
            <nav class="page-nav" id="pageNav" aria-label="Seiten-Navigation"></nav>
        </div>

        <footer>
            <div class="footer-container">

                <!-- Linke Seite: Copyright / Info -->
                <div class="footer-info">
                    <p>©
                        <xsl:value-of select="$all/copyright"/> -
                        <xsl:value-of select="$all/author"/>
                    </p>
                </div>

                <!-- Mitte: Social Media Links -->
                <div class="footer-social">
                    <xsl:for-each select="$all/social/*">
                        <a href="{.}" target="_blank" rel="noopener noreferrer">
                            <xsl:value-of select="name()"/>
                        </a>
                    </xsl:for-each>
                </div>

                <!-- Rechte Seite: Rechtliches -->
                <div class="footer-legal">
                    <a href="{func:pathToRoot($scriptPrefix,'sitemap/')}">Sitemap</a>
                    <a href="{func:pathToRoot($scriptPrefix,'impressum/')}">Impressum</a>
                    <a href="{func:pathToRoot($scriptPrefix,'datenschutz/')}">Datenschutz</a>
                    <a href="{func:pathToRoot($scriptPrefix,'contact/')}">Kontakt</a>
                </div>

            </div>
        </footer>
    </xsl:template>

    <xsl:template name="ld-json">
        <xsl:param name="scriptPrefix"/>
        <xsl:param name="all"/>
        <xsl:param name="page"/>
        <xsl:param name="rootImg"/>
        <xsl:if test="not($page/@schema = 'none')">
            <xsl:variable name="pageUrl" select="concat($all/address,func:shortenUrl($page/@link))"/>
            <xsl:variable name="fallbackImg" select="if (string($rootImg) != '') then $rootImg else string(($page/ancestor-or-self::pages/page[@link='index.html']/@img)[1])"/>
            <xsl:variable name="resolvedImg" select="if (string($page/@img) != '') then $page/@img else $fallbackImg"/>
            <xsl:variable name="schemaType" select="if ($page/@schema) then string($page/@schema) else (if ($page/page) then 'CollectionPage' else 'TechArticle')"/>
            <script type="application/ld+json">
                <xsl:if test="$page/page">
                    {
                    "@context": "https://schema.org",
                    "@graph": [
                    {
                    "@type": "<xsl:value-of select="$schemaType"/>",
                    "@id": "<xsl:value-of select="$pageUrl"/>#webpage",
                    "url": "<xsl:value-of select="$pageUrl"/>",
                    "name": "<xsl:value-of select="//h:title"/>",
                    "headline": "<xsl:value-of select="//h:title"/>",
                    "description": "<xsl:value-of select="//h:meta[@name='description']/@content"/>",
                    "inLanguage": "de-DE",
                    "datePublished": "<xsl:value-of select="$all/datePublished"/>",
                    "dateModified": "<xsl:value-of select="format-dateTime(current-dateTime(), '[Y0001]-[M01]-[D01]T[H01]:[m01]:[s01][Z]')"/>",
                    "publisher": {
                        "@type": "Organization",
                        "name": "<xsl:value-of select="$all/name"/>",
                        "url": "<xsl:value-of select="$all/address"/>"
                    },
                    "author": {
                        "@type": "Organization",
                        "name": "<xsl:value-of select="$all/name"/>",
                        "url": "<xsl:value-of select="$all/address"/>"
                    },
                    "isPartOf": {
                        "@type": "WebSite",
                        "@id": "<xsl:value-of select="$all/address"/>#website"
                    },
                    "image": "<xsl:value-of select="concat($all/address,$resolvedImg)"/>",
                    "primaryImageOfPage": {
                        "@type": "ImageObject",
                        "url": "<xsl:value-of select="concat($all/address,$resolvedImg)"/>"
                    }
                    },
                    {
                        "@type": "ItemList",
                        "@id": "<xsl:value-of select="$pageUrl"/>#topics",
                        "name": "Spartipps nach Kategorien",
                        "itemListElement": [
                            <xsl:for-each select="$page/page">
                                {
                                "@type": "ListItem",
                                "position": <xsl:value-of select="position()"/>,
                                "name": "<xsl:value-of select="@title"/>",
                                "url": "<xsl:value-of select="func:shortenUrl(@link)"/>"
                                }
                                <xsl:if test="position() != last()">,</xsl:if>
                            </xsl:for-each>
                        ]
                    }
                    ]
                    }
                </xsl:if>
                <xsl:if test="not($page/page)">
                        {
                            "@context": "https://schema.org",
                            "@graph": [
                                {
                                "@type": "<xsl:value-of select="$schemaType"/>",
                                "@id": "<xsl:value-of select="concat($pageUrl, if ($schemaType = 'TechArticle') then '#article' else '#webpage')"/>",
                                "url": "<xsl:value-of select="$pageUrl"/>",
                                "name": "<xsl:value-of select="//h:title"/>",
                                "headline": "<xsl:value-of select="//h:title"/>",
                                "description": "<xsl:value-of select="//h:meta[@name='description']/@content"/>",
                                "isPartOf": {
                                    "@type": "WebSite",
                                    "@id": "<xsl:value-of select="$all/address"/>#website"
                                },
                                "image": "<xsl:value-of select="concat($all/address,$resolvedImg)"/>",
                                "primaryImageOfPage": {
                                    "@type": "ImageObject",
                                    "url": "<xsl:value-of select="concat($all/address,$resolvedImg)"/>"
                                },
                                "datePublished": "<xsl:value-of select="$all/datePublished"/>",
                                "dateModified": "<xsl:value-of select="format-dateTime(current-dateTime(), '[Y0001]-[M01]-[D01]T[H01]:[m01]:[s01][Z]')"/>",
                                "mainEntityOfPage": "<xsl:value-of select="$pageUrl"/>",
                                "inLanguage": "de-DE",
                                "publisher": {
                                    "@type": "Organization",
                                    "name": "<xsl:value-of select="$all/name"/>",
                                    "url": "<xsl:value-of select="$all/address"/>"
                                },
                                "author": {
                                    "@type": "Organization",
                                    "name": "<xsl:value-of select="$all/name"/>",
                                    "url": "<xsl:value-of select="$all/address"/>"
                                }
                                }
                            ]
                        }
                </xsl:if>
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
