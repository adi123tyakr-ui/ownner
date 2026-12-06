# Final audit (Phase 1-2)
- Re-fetched all 252 posts in bulk (raw post_content) and compared to backups; all 252 Draft, 0 published.
- 248/248: valid JSON-LD, Recipe+FAQPage (except handwritten 19/24/70 by design), no visible placeholders/PDF text, no broken embeds, single H1 or none.
- Fixes this pass: 9601 (six hidden image-placeholder blocks removed), 30727 (FAQPage JSON-LD added for 9 visible FAQs), 30685 (title "3-Step" -> "Stovetop"; recipe has 7 steps).
- Audited, no change needed: 9305, 10001, 11001, 12001 (9305 keeps an original author image in its recipe card; left untouched).
- 14504-14516 (13 posts: PT 14504-6/10/11, ES 14507-9, FR 14512-15, JA 14516) are assigned category 6 (Blog) and Polylang language English. Correct categories: Receitas 25 (PT), Recetas 13 (ES), Recettes 21 (FR); no Japanese category exists. Not changed; needs Polylang language + translation-group review.
- Kayem recall posts 30664/30666/30667/30668: modified dates unchanged (Oct 24 / Nov 15), untouched.
- 14516 JA: ja-JP schema, Japanese body text, no stray ASCII punctuation.
