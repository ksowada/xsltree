<?xml version="1.0" encoding="UTF-8"?>
<!-- expand-text: the {func:label('German', 'English')} text below follows the site's locale. -->
<xsl:stylesheet version="3.0" expand-text="yes"
    xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
    xmlns:func="urn:my-functions"
    exclude-result-prefixes="func">

    <xsl:include href="../util/util.xsl"/>
    <xsl:output method="xml" encoding="UTF-8" indent="yes" omit-xml-declaration="yes"/>

    <xsl:template match="/pages">
        <xsl:variable name="all" select="all"/>
        <xsl:variable name="siteName" select="if (normalize-space($all/name) != '') then normalize-space($all/name) else 'this website'"/>
        <xsl:variable name="siteAddress" select="normalize-space($all/address)"/>
        <xsl:variable name="homePage" select="page[@link='index.html']"/>
        <xsl:variable name="metaPages" select="page[@link!='index.html' and @link!='404.html' and @link!='sitemap/index.html']"/>
        <xsl:variable name="totalCount" select="count(//page[not(@link='404.html') and not(@link='sitemap/index.html')])"/>

        <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="{func:label('de', 'en')}" lang="{func:label('de', 'en')}">
            <head>
                <title><xsl:value-of select="concat('Sitemap | ', $siteName)"/></title>
                <meta name="description" content="{concat(func:label('Vollständige Übersicht der Seiten und Themen auf ', 'Complete overview of the pages and topics on '), $siteName, if ($siteAddress != '') then concat(' (', $siteAddress, ')') else '', func:label(' in übersichtlicher hierarchischer Struktur.', ' in a clear hierarchical structure.'))}"/>
                <link rel="stylesheet" href="../style.css"/>
                <link rel="stylesheet" href="../sitemap.css"/>
                <script src="../sitemap.js" defer="defer">&#160;</script>
            </head>
            <body>
                <div class="sitemap-page">
                    <!-- Hero / Intro -->
                    <header class="sitemap-hero">
                        <div class="sitemap-hero-icon" aria-hidden="true">🗺️</div>
                        <h1 class="sitemap-title">{func:label('Sitemap &amp; Inhaltsverzeichnis', 'Sitemap &amp; Table of Contents')}</h1>
                        <p class="sitemap-lead">
                            {func:label('Vollständige Übersicht aller Seiten und Themen auf', 'Complete overview of all pages and topics on')} <strong><xsl:value-of select="$siteName"/></strong> {func:label('in übersichtlicher Hierarchie.', 'in a clear hierarchy.')}
                        </p>

                        <!-- Quick Jump Bar -->
                        <nav class="sitemap-quicknav" aria-label="{func:label('Schnellzugriff auf Kategorien', 'Quick access to categories')}">
                            <span class="quicknav-label">{func:label('Schnellzugriff:', 'Quick access:')}</span>
                            <div class="quicknav-chips">
                                <a href="#sec-home" class="quicknav-chip">🏠 {func:label('Startseite', 'Home')}</a>
                                <xsl:for-each select="$homePage/page">
                                    <xsl:variable name="catId" select="replace(replace(@link, '/index\.html$', ''), '/', '-')"/>
                                    <xsl:variable name="catIcon">
                                        <xsl:choose>
                                            <xsl:when test="contains(lower-case(@title), 'fahrweise')">🚗 </xsl:when>
                                            <xsl:when test="contains(lower-case(@title), 'physik')">⚙️ </xsl:when>
                                            <xsl:when test="contains(lower-case(@title), 'fahrten')">🚲 </xsl:when>
                                            <xsl:otherwise>📂 </xsl:otherwise>
                                        </xsl:choose>
                                    </xsl:variable>
                                    <a href="#sec-{$catId}" class="quicknav-chip">
                                        <xsl:value-of select="concat($catIcon, @title)"/>
                                    </a>
                                </xsl:for-each>
                                <a href="#sec-meta" class="quicknav-chip">ℹ️ {func:label('Rechtliches &amp; Kontakt', 'Legal &amp; Contact')}</a>
                            </div>
                        </nav>

                        <!-- Search / Filter & Actions Toolbar -->
                        <div class="sitemap-toolbar">
                            <div class="sitemap-search-wrap">
                                <span class="search-icon" aria-hidden="true">🔍</span>
                                <input type="search" id="sitemap-search" class="sitemap-search-input" placeholder="{func:label('In Sitemap suchen (z. B. Rechner, Motor, Autobahn, Rollwiderstand...)', 'Search sitemap...')}" aria-label="{func:label('In Sitemap suchen', 'Search sitemap')}" autocomplete="off"/>
                                <button type="button" id="sitemap-clear-search" class="sitemap-clear-btn" aria-label="{func:label('Suche zurücksetzen', 'Reset search')}" style="display:none;">✕</button>
                            </div>
                            <div class="sitemap-toolbar-actions">
                                <button type="button" id="sitemap-toggle-subtrees" class="sitemap-action-btn" aria-label="{func:label('Alle Unterebenen ein- oder ausklappen', 'Expand or collapse all sublevels')}">
                                    <span class="btn-icon">▼</span>
                                    <span class="btn-text">{func:label('Alle einklappen', 'Collapse all')}</span>
                                </button>
                                <span id="sitemap-counter" class="sitemap-counter-badge" title="{func:label('Gesamtzahl aller indizierten Seiten', 'Total number of indexed pages')}">
                                    <xsl:value-of select="concat($totalCount, func:label(' Seiten', if ($totalCount = 1) then ' page' else ' pages'))"/>
                                </span>
                            </div>
                        </div>
                    </header>

                    <!-- Root Home Page Card -->
                    <section class="sitemap-section section-home" id="sec-home">
                        <div class="sitemap-card root-card sitemap-item" data-title="{$homePage/@title}" data-desc="{$homePage/@description}">
                            <div class="card-thumb-wrap">
                                <xsl:variable name="homeImg" select="if ($homePage/@imgsmall and string($homePage/@imgsmall) != '') then func:relative-path('sitemap/index.html', $homePage/@imgsmall) else ''"/>
                                <xsl:choose>
                                    <xsl:when test="$homeImg != ''">
                                        <img src="{$homeImg}" alt="{$homePage/@title}" class="sitemap-thumb" loading="lazy" width="200" height="108"/>
                                    </xsl:when>
                                    <xsl:otherwise>
                                        <div class="sitemap-thumb-placeholder">🏠</div>
                                    </xsl:otherwise>
                                </xsl:choose>
                            </div>
                            <div class="card-body">
                                <div class="card-meta">
                                    <span class="sitemap-badge badge-root">{func:label('Portal-Startseite', 'Home page')}</span>
                                </div>
                                <h2 class="card-title">
                                    <a href="{func:shortenUrl(func:relative-path('sitemap/index.html', $homePage/@link))}">
                                        <xsl:value-of select="$homePage/@title"/>
                                    </a>
                                </h2>
                                <p class="card-desc">
                                    <xsl:value-of select="$homePage/@description"/>
                                </p>
                            </div>
                        </div>
                    </section>

                    <!-- Categories (Level 1) -->
                    <div class="sitemap-categories-wrap">
                        <xsl:for-each select="$homePage/page">
                            <xsl:variable name="catIndex" select="position()"/>
                            <xsl:variable name="catId" select="replace(replace(@link, '/index\.html$', ''), '/', '-')"/>
                            <xsl:variable name="subCount" select="count(.//page)"/>
                            <xsl:variable name="catLink" select="func:shortenUrl(func:relative-path('sitemap/index.html', @link))"/>
                            <xsl:variable name="catImg" select="if (@imgsmall and string(@imgsmall) != '') then func:relative-path('sitemap/index.html', @imgsmall) else ''"/>

                            <section class="sitemap-section cat-section" id="sec-{$catId}">
                                <!-- Category Banner -->
                                <div class="cat-banner sitemap-item" data-title="{@title}" data-desc="{@description}">
                                    <div class="cat-banner-inner">
                                        <div class="cat-banner-body">
                                            <div class="cat-badge-row">
                                                <span class="sitemap-badge badge-cat">{func:label('Hauptkategorie', 'Main category')} <xsl:value-of select="$catIndex"/></span>
                                                <span class="sitemap-badge badge-count"><xsl:value-of select="$subCount"/> {func:label('Themen &amp; Rechner', 'topics &amp; tools')}</span>
                                            </div>
                                            <h2 class="cat-title">
                                                <a href="{$catLink}">
                                                    <xsl:value-of select="@title"/>
                                                </a>
                                            </h2>
                                            <p class="cat-desc">
                                                <xsl:value-of select="@description"/>
                                            </p>
                                        </div>
                                        <xsl:if test="$catImg != ''">
                                            <div class="cat-banner-thumb">
                                                <a href="{$catLink}">
                                                    <img src="{$catImg}" alt="{@title}" class="cat-thumb-img" loading="lazy" width="200" height="108"/>
                                                </a>
                                            </div>
                                        </xsl:if>
                                    </div>
                                </div>

                                <!-- Level 2 & 3 Tree Container -->
                                <div class="sitemap-tree">
                                    <xsl:for-each select="page">
                                        <xsl:call-template name="render-level-2-node"/>
                                    </xsl:for-each>
                                </div>
                            </section>
                        </xsl:for-each>
                    </div>

                    <!-- Meta / Service Pages Section -->
                    <section class="sitemap-section meta-section" id="sec-meta">
                        <div class="meta-section-header">
                            <h2 class="meta-section-title">{func:label('Rechtliches, Kontakt &amp; Service', 'Legal, Contact &amp; Service')}</h2>
                            <p class="meta-section-desc">{func:label('Impressum, Datenschutzerklärung und Kontaktmöglichkeiten.', 'Legal notice, privacy policy and contact options.')}</p>
                        </div>
                        <div class="meta-cards-grid">
                            <xsl:for-each select="$metaPages">
                                <xsl:variable name="metaLink" select="func:shortenUrl(func:relative-path('sitemap/index.html', @link))"/>
                                <xsl:variable name="metaIcon">
                                    <xsl:choose>
                                        <xsl:when test="contains(lower-case(@title), 'impressum')">📜</xsl:when>
                                        <xsl:when test="contains(lower-case(@title), 'datenschutz')">🔒</xsl:when>
                                        <xsl:when test="contains(lower-case(@title), 'kontakt')">✉️</xsl:when>
                                        <xsl:otherwise>📄</xsl:otherwise>
                                    </xsl:choose>
                                </xsl:variable>
                                <div class="sitemap-card meta-card sitemap-item" data-title="{@title}" data-desc="{@description}">
                                    <div class="meta-icon-wrap" aria-hidden="true">
                                        <span class="meta-icon"><xsl:value-of select="$metaIcon"/></span>
                                    </div>
                                    <div class="card-body">
                                        <h3 class="card-title">
                                            <a href="{$metaLink}"><xsl:value-of select="@title"/></a>
                                        </h3>
                                        <p class="card-desc">
                                            <xsl:choose>
                                                <xsl:when test="@description and string(@description) != ''">
                                                    <xsl:value-of select="@description"/>
                                                </xsl:when>
                                                <xsl:otherwise>
                                                    <xsl:value-of select="concat(func:label('Rechtliche Informationen und Hinweise zu ', 'Legal information and notes about '), @title, '.')"/>
                                                </xsl:otherwise>
                                            </xsl:choose>
                                        </p>
                                    </div>
                                </div>
                            </xsl:for-each>
                        </div>
                    </section>

                    <!-- No Results Placeholder for Live Search -->
                    <div id="sitemap-no-results" class="sitemap-no-results" style="display:none;">
                        <div class="no-results-icon" aria-hidden="true">🔍</div>
                        <h3>{func:label('Keine passenden Seiten gefunden', 'No matching pages found')}</h3>
                        <p>{func:label('Bitte versuchen Sie einen anderen Suchbegriff oder leeren Sie das Suchfeld.', 'Please try another search term or clear the search field.')}</p>
                        <button type="button" class="sitemap-reset-search-btn">{func:label('Suche zurücksetzen', 'Reset search')}</button>
                    </div>
                </div>
            </body>
        </html>
    </xsl:template>

    <!-- Template for Level 2 Nodes (Topic) -->
    <xsl:template name="render-level-2-node">
        <xsl:variable name="nodeLink" select="func:shortenUrl(func:relative-path('sitemap/index.html', @link))"/>
        <xsl:variable name="nodeImg" select="if (@imgsmall and string(@imgsmall) != '') then func:relative-path('sitemap/index.html', @imgsmall) else ''"/>
        <xsl:variable name="hasChildren" select="boolean(page)"/>
        <xsl:variable name="childCount" select="count(page)"/>
        <xsl:variable name="lowerTitle" select="lower-case(@title)"/>
        <xsl:variable name="isTool" select="contains($lowerTitle, 'rechner') or contains($lowerTitle, 'berechnen')"/>
        <xsl:variable name="isDiagram" select="contains($lowerTitle, 'diagramm')"/>

        <div class="tree-branch level-2-branch{if ($hasChildren) then ' has-children' else ''}">
            <div class="sitemap-card level-2-card sitemap-item" data-title="{@title}" data-desc="{@description}">
                <div class="tree-line-connector" aria-hidden="true"></div>
                <div class="card-thumb-wrap">
                    <xsl:choose>
                        <xsl:when test="$nodeImg != ''">
                            <a href="{$nodeLink}" tabindex="-1" aria-hidden="true">
                                <img src="{$nodeImg}" alt="{@title}" class="sitemap-thumb" loading="lazy" width="180" height="96"/>
                            </a>
                        </xsl:when>
                        <xsl:otherwise>
                            <div class="sitemap-thumb-placeholder">📄</div>
                        </xsl:otherwise>
                    </xsl:choose>
                </div>
                <div class="card-body">
                    <div class="card-meta">
                        <span class="sitemap-badge badge-topic">{func:label('Thema', 'Topic')}</span>
                        <xsl:if test="$isTool">
                            <span class="sitemap-badge badge-tool">🧮 {func:label('Rechner', 'Calculator')}</span>
                        </xsl:if>
                        <xsl:if test="$isDiagram">
                            <span class="sitemap-badge badge-diagram">📈 {func:label('Diagramm', 'Diagram')}</span>
                        </xsl:if>
                        <xsl:if test="$hasChildren">
                            <span class="sitemap-badge badge-subcount">
                                <xsl:value-of select="concat($childCount, func:label(' Unterseite', ' subpage'), if ($childCount &gt; 1) then func:label('n', 's') else '')"/>
                            </span>
                        </xsl:if>
                    </div>
                    <h3 class="card-title">
                        <a href="{$nodeLink}">
                            <xsl:value-of select="@title"/>
                        </a>
                    </h3>
                    <p class="card-desc">
                        <xsl:value-of select="@description"/>
                    </p>
                </div>
            </div>

            <!-- Nested Subtree for Level 3 Pages -->
            <xsl:if test="$hasChildren">
                <div class="sitemap-subtree level-3-subtree">
                    <xsl:for-each select="page">
                        <xsl:call-template name="render-level-3-node"/>
                    </xsl:for-each>
                </div>
            </xsl:if>
        </div>
    </xsl:template>

    <!-- Template for Level 3 Nodes (Subpage / Tool / Detail) -->
    <xsl:template name="render-level-3-node">
        <xsl:variable name="nodeLink" select="func:shortenUrl(func:relative-path('sitemap/index.html', @link))"/>
        <xsl:variable name="nodeImg" select="if (@imgsmall and string(@imgsmall) != '') then func:relative-path('sitemap/index.html', @imgsmall) else ''"/>
        <xsl:variable name="lowerTitle" select="lower-case(@title)"/>
        <xsl:variable name="isTool" select="contains($lowerTitle, 'rechner') or contains($lowerTitle, 'berechnen')"/>
        <xsl:variable name="isDiagram" select="contains($lowerTitle, 'diagramm')"/>

        <div class="tree-branch level-3-branch">
            <div class="sitemap-card level-3-card sitemap-item" data-title="{@title}" data-desc="{@description}">
                <div class="tree-subline-connector" aria-hidden="true"></div>
                <div class="card-thumb-wrap">
                    <xsl:choose>
                        <xsl:when test="$nodeImg != ''">
                            <a href="{$nodeLink}" tabindex="-1" aria-hidden="true">
                                <img src="{$nodeImg}" alt="{@title}" class="sitemap-thumb" loading="lazy" width="140" height="76"/>
                            </a>
                        </xsl:when>
                        <xsl:otherwise>
                            <div class="sitemap-thumb-placeholder sub-placeholder">🔹</div>
                        </xsl:otherwise>
                    </xsl:choose>
                </div>
                <div class="card-body">
                    <div class="card-meta">
                        <span class="sitemap-badge badge-detail">{func:label('Detailseite', 'Detail page')}</span>
                        <xsl:if test="$isTool">
                            <span class="sitemap-badge badge-tool">🧮 {func:label('Rechner', 'Calculator')}</span>
                        </xsl:if>
                        <xsl:if test="$isDiagram">
                            <span class="sitemap-badge badge-diagram">📈 {func:label('Diagramm', 'Diagram')}</span>
                        </xsl:if>
                    </div>
                    <h4 class="card-title">
                        <a href="{$nodeLink}">
                            <xsl:value-of select="@title"/>
                        </a>
                    </h4>
                    <p class="card-desc">
                        <xsl:value-of select="@description"/>
                    </p>
                </div>
            </div>
        </div>
    </xsl:template>

</xsl:stylesheet>
