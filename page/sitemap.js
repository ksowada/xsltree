/**
 * Sitemap Interactive Features:
 * - Live real-time search & filtering with counter
 * - Expand / Collapse all subtrees
 * - Quick jump smooth navigation
 */
(function() {
    'use strict';

    // Sites may leave the sitemap out of index.xml; it then has no header.js, so uiText() is unavailable here.
    const english = document.documentElement.lang === 'en';

    let allSubtreesExpanded = true;
    let totalItemsCount = 0;

    function init() {
        const searchInput = document.getElementById('sitemap-search');
        const clearBtn = document.getElementById('sitemap-clear-search');
        const toggleBtn = document.getElementById('sitemap-toggle-subtrees');
        const counterBadge = document.getElementById('sitemap-counter');
        const noResults = document.getElementById('sitemap-no-results');
        const resetSearchBtn = document.querySelector('.sitemap-reset-search-btn');

        // Count total indexable pages
        const allItems = Array.from(document.querySelectorAll('.sitemap-item'));
        totalItemsCount = allItems.length;

        // 1. Search Filter Listener
        if (searchInput) {
            searchInput.addEventListener('input', (e) => {
                const query = e.target.value.trim().toLowerCase();
                filterSitemap(query);
            });

            if (clearBtn) {
                clearBtn.addEventListener('click', () => {
                    searchInput.value = '';
                    filterSitemap('');
                    searchInput.focus();
                });
            }
        }

        if (resetSearchBtn && searchInput) {
            resetSearchBtn.addEventListener('click', () => {
                searchInput.value = '';
                filterSitemap('');
                searchInput.focus();
            });
        }

        // 2. Toggle Subtrees (Expand / Collapse Level 3)
        if (toggleBtn) {
            toggleBtn.addEventListener('click', () => {
                const subtrees = document.querySelectorAll('.level-3-subtree');
                allSubtreesExpanded = !allSubtreesExpanded;

                subtrees.forEach(tree => {
                    if (allSubtreesExpanded) {
                        tree.classList.remove('is-collapsed');
                    } else {
                        tree.classList.add('is-collapsed');
                    }
                });

                const icon = toggleBtn.querySelector('.btn-icon');
                const text = toggleBtn.querySelector('.btn-text');
                if (icon) icon.textContent = allSubtreesExpanded ? '▼' : '▶';
                if (text) text.textContent = allSubtreesExpanded
                    ? (english ? 'Collapse all' : 'Alle einklappen')
                    : (english ? 'Expand all' : 'Alle ausklappen');
            });
        }

        // 3. Smooth scrolling for quicknav links
        document.querySelectorAll('.quicknav-chip').forEach(chip => {
            chip.addEventListener('click', (e) => {
                const targetId = chip.getAttribute('href');
                if (targetId && targetId.startsWith('#')) {
                    const targetEl = document.querySelector(targetId);
                    if (targetEl) {
                        e.preventDefault();
                        targetEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
                        history.pushState(null, '', targetId);
                    }
                }
            });
        });
    }

    function filterSitemap(query) {
        const searchInput = document.getElementById('sitemap-search');
        const clearBtn = document.getElementById('sitemap-clear-search');
        const counterBadge = document.getElementById('sitemap-counter');
        const noResults = document.getElementById('sitemap-no-results');

        if (clearBtn) {
            clearBtn.style.display = query ? 'inline-flex' : 'none';
        }

        const allSections = Array.from(document.querySelectorAll('.sitemap-section'));
        const allItems = Array.from(document.querySelectorAll('.sitemap-item'));
        const allLevel2Branches = Array.from(document.querySelectorAll('.level-2-branch'));
        const allSubtrees = Array.from(document.querySelectorAll('.level-3-subtree'));

        if (!query) {
            // Restore everything
            allSections.forEach(s => s.classList.remove('is-hidden'));
            allItems.forEach(item => {
                item.classList.remove('is-hidden', 'search-match');
            });
            allLevel2Branches.forEach(b => b.classList.remove('is-hidden'));
            allSubtrees.forEach(st => {
                if (!allSubtreesExpanded) {
                    st.classList.add('is-collapsed');
                } else {
                    st.classList.remove('is-collapsed');
                }
            });

            if (counterBadge) {
                counterBadge.textContent = totalItemsCount + (english ? ' pages' : ' Seiten');
            }
            if (noResults) {
                noResults.style.display = 'none';
            }
            return;
        }

        // Search active
        let matchCount = 0;

        // Auto-expand all subtrees during search so results are visible
        allSubtrees.forEach(st => st.classList.remove('is-collapsed'));

        allItems.forEach(item => {
            const title = (item.dataset.title || '').toLowerCase();
            const desc = (item.dataset.desc || '').toLowerCase();
            const isMatch = title.includes(query) || desc.includes(query);

            if (isMatch) {
                item.classList.remove('is-hidden');
                item.classList.add('search-match');
                matchCount++;
            } else {
                item.classList.add('is-hidden');
                item.classList.remove('search-match');
            }
        });

        // Ensure branches with matching children are visible
        allLevel2Branches.forEach(branch => {
            const hasMatchingChild = branch.querySelector('.sitemap-item:not(.is-hidden)');
            if (hasMatchingChild) {
                branch.classList.remove('is-hidden');
            } else {
                branch.classList.add('is-hidden');
            }
        });

        // Ensure sections with matching children are visible
        allSections.forEach(sec => {
            const hasMatchingChild = sec.querySelector('.sitemap-item:not(.is-hidden)');
            if (hasMatchingChild) {
                sec.classList.remove('is-hidden');
            } else {
                sec.classList.add('is-hidden');
            }
        });

        if (counterBadge) {
            counterBadge.textContent = matchCount === 1 ? (english ? '1 match' : '1 Treffer') : `${matchCount} ${english ? 'matches' : 'Treffer'}`;
        }

        if (noResults) {
            noResults.style.display = (matchCount === 0) ? 'block' : 'none';
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
