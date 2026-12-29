/**
 * Optional full-text site search in the sidebar (<all><siteSearch>true</siteSearch>).
 *
 * header.js keeps filtering the menu titles in the same input field; this script adds the
 * pages whose text matches below the menu. The index is fetched on first use of the field,
 * so visitors who do not search do not download it. Uses shortenLink() and uiText() from header.js.
 */
(function () {
    'use strict';

    const MIN_QUERY_LENGTH = 2;
    const MAX_RESULTS = 20;
    const EXCERPT_BEFORE = 50;
    const EXCERPT_LENGTH = 150;

    const input = document.getElementById('menu-search');
    const container = document.getElementById('site-search-results');
    if (!input || !container) return;

    let pages = null;
    let loading = null;

    function loadIndex() {
        if (pages || loading) return loading;
        const searchUrl = document.querySelector('script[data-search-url]').dataset.searchUrl;
        loading = fetch(searchUrl)
            .then(response => {
                if (!response.ok) throw new Error(`HTTP ${response.status}`);
                return response.json();
            })
            .then(data => {
                // Lower-case once per page view instead of on every key press.
                pages = data.map(page => ({
                    ...page,
                    titleLower: page.title.toLowerCase(),
                    descriptionLower: page.description.toLowerCase(),
                    headingsLower: page.headings.join('\n').toLowerCase(),
                    textLower: page.text.toLowerCase()
                }));
            })
            .finally(() => { loading = null; }); // a failed download is retried on the next input
        return loading;
    }

    /** Accept "ae", "oe", "ue" and "ss" for umlauts and ß; the typed spelling always stays valid. */
    function spellings(term) {
        const umlauts = term.replace(/ae/g, 'ä').replace(/oe/g, 'ö').replace(/ue/g, 'ü');
        return [...new Set([term, umlauts, term.replace(/ss/g, 'ß'), umlauts.replace(/ss/g, 'ß')])];
    }

    /**
     * Find all occurrences. Matches inside words are wanted (German compounds), but matches at the
     * start of a word count more, so that "Rad" ranks "Radfahrer" above "Grad".
     */
    function findTerm(text, variants) {
        let first = -1;
        let firstLength = 0;
        let firstAtWordStart = false;
        let weight = 0;
        variants.forEach(variant => {
            for (let i = text.indexOf(variant); i !== -1; i = text.indexOf(variant, i + variant.length)) {
                const atWordStart = i === 0 || !/[\p{L}\p{N}]/u.test(text[i - 1]);
                weight += atWordStart ? 3 : 1;
                if (first === -1 || (atWordStart && !firstAtWordStart)) {
                    first = i;
                    firstLength = variant.length;
                    firstAtWordStart = atWordStart;
                }
            }
        });
        return { first, length: firstLength, weight };
    }

    /** Every term must occur on the page; title matches rank before headings, description and text. */
    function search(terms) {
        const results = [];
        pages.forEach(page => {
            let score = 0;
            let excerptAt = null;
            for (const variants of terms) {
                const title = findTerm(page.titleLower, variants).weight;
                const headings = findTerm(page.headingsLower, variants).weight;
                const description = findTerm(page.descriptionLower, variants).weight;
                const text = findTerm(page.textLower, variants);
                if (!title && !headings && !description && !text.weight) return;
                score += Math.min(title, 3) * 100 + Math.min(headings, 6) * 10
                    + Math.min(description, 3) * 5 + Math.min(text.weight, 30);
                if (!excerptAt && text.weight) excerptAt = text;
            }
            results.push({ page, score, excerptAt });
        });
        return results.sort((a, b) => b.score - a.score);
    }

    function excerpt(page, match) {
        // Lower-casing can change the length of rare characters; positions are then unusable.
        if (!match || page.text.length !== page.textLower.length) return page.description;
        let start = Math.max(0, match.first - EXCERPT_BEFORE);
        if (start > 0) {
            const space = page.text.indexOf(' ', start);
            if (space !== -1 && space < match.first) start = space + 1;
        }
        let end = Math.min(page.text.length, Math.max(start + EXCERPT_LENGTH, match.first + match.length));
        if (end < page.text.length) {
            const space = page.text.lastIndexOf(' ', end);
            if (space >= match.first + match.length) end = space;
        }
        return (start > 0 ? '… ' : '') + page.text.slice(start, end) + (end < page.text.length ? ' …' : '');
    }

    /** Append text with the matches in <mark>; built from text nodes, so page text is never parsed as HTML. */
    function appendMarked(parent, text, terms) {
        const escaped = terms.flat()
            .sort((a, b) => b.length - a.length)
            .map(term => term.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
        text.split(new RegExp(`(${escaped.join('|')})`, 'gi')).forEach((part, i) => {
            if (i % 2 === 0) {
                parent.append(part);
            } else {
                const mark = document.createElement('mark');
                mark.textContent = part;
                parent.appendChild(mark);
            }
        });
    }

    function showMessage(text) {
        const message = document.createElement('p');
        message.className = 'site-search-status';
        message.setAttribute('role', 'status');
        message.textContent = text;
        container.replaceChildren(message);
        container.hidden = false;
    }

    function render() {
        const query = input.value.toLowerCase().trim();
        if (query.length < MIN_QUERY_LENGTH) {
            container.hidden = true;
            container.replaceChildren();
            return;
        }
        if (!pages) {
            showMessage(uiText('Suche wird geladen …', 'Loading search …'));
            loadIndex().then(render, error => {
                console.error('Unable to load the search index.', error);
                showMessage(uiText('Die Suche ist gerade nicht verfügbar.', 'Search is currently unavailable.'));
            });
            return;
        }

        const terms = query.split(/\s+/).map(spellings);
        const results = search(terms);
        if (results.length === 0) {
            showMessage(uiText('Keine Seite mit diesem Text gefunden.', 'No page containing this text was found.'));
            return;
        }
        showMessage(results.length > MAX_RESULTS
            ? uiText(`Die ${MAX_RESULTS} besten von ${results.length} Seiten`, `Top ${MAX_RESULTS} of ${results.length} pages`)
            : results.length === 1 ? uiText('1 Seite gefunden', '1 page found') : `${results.length} ${uiText('Seiten gefunden', 'pages found')}`);

        const list = document.createElement('ul');
        results.slice(0, MAX_RESULTS).forEach(({ page, excerptAt }) => {
            const link = document.createElement('a');
            link.className = 'site-search-result';
            link.href = shortenLink(page.link);
            const title = document.createElement('span');
            title.className = 'site-search-title';
            appendMarked(title, page.title, terms);
            const text = document.createElement('span');
            text.className = 'site-search-excerpt';
            appendMarked(text, excerpt(page, excerptAt), terms);
            link.append(title, text);
            const item = document.createElement('li');
            item.appendChild(link);
            list.appendChild(item);
        });
        container.appendChild(list);
    }

    // Start the download on focus so the index is usually ready when the first letters are typed.
    input.addEventListener('focus', () => { loadIndex()?.catch(() => {}); });
    input.addEventListener('input', render);

    document.getElementById('search-toggle')?.addEventListener('click', () => {
        openSidebar();
        // The sidebar is still sliding in; scrolling to the field would shift the page.
        input.focus({ preventScroll: true });
    });
})();
