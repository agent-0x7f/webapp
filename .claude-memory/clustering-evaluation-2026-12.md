# /populare clustering evaluation (2026-12-17)

/populare ranks stories by source count, so a false merge both inflates a story and pushes it up. Question: how well
does the clustering hold up, what does it miss, and what does it merge that isn't the same story.

## Method
- Replayed the page hourly over 8 weeks (a row counts from its `ingest_date`) with a Python port of
  `NewsClusterService`, checked identical to the live page (all clusters, except tie-breaks between a source's two
  rows with the same `publish_date`: eziarultau.ro and baiamaretv.ro sometimes store an article twice).
- Labeled by hand (titles, descriptions where needed), 2026-12-03..12-17: all 20 stories that reached #1, 40 random
  stories of ranks 2-10, and 85 cross-source pairs within 36 h that share rare words (IDF cosine >= 0.25) but were
  kept apart. Per member: same event as the cluster's main story, related (same occasion or episode), or unrelated.

## Results (before this change)
- No drift over 8 weeks: the #1 story averages 8-11 sources (max 11-14), ~35 stories on the page. In the top 10,
  28-42% of members link to the shown article only through other members (union-find chaining).
- #1 stories: 6 of 20 clean; ~25% of the counted sources (44-50 of 178) were other stories; 6 of 20 showed another
  story's headline. Ranks 2-10: 28 of 40 clean, 12% of sources other stories. Errors pile up at the top because a
  false merge makes a story bigger, which ranks it higher.
- Misses are small: of 2,321 such pairs, 96% were already clustered; of the 85 kept apart, 55 were the same story
  (~40 stories in 14 days, mostly a 2-source story left as two singles), 24 rightly apart, 6 unclear.

## Causes of false merges (the link that joined the wrong story)
- **Title words shared by any Baia Mare story.** "Baia Mare" is two words, so two short titles need one more:
  330984 "Preșcolari în vizită la Stația de tratare a apei din Baia Mare" ↔ 330991 "Furnizarea apei potabile,
  sistată pe patru străzi din Baia Mare": title word Dice 0.40 × 0.9 = 0.36. Also month names, "2026", "are loc",
  "000" (every "2.000 lei"), occasions ("Ziua Națională a României", "Crăciun"). One #1 story counted 11 sources for
  4: ISU promotions + gendarmes' and police promotions + an MP at Alba Iulia + an exhibition in Marseille.
- **Police press-release wording**, pasted verbatim by the sites ("La data de ... în jurul orei ..., polițiștii din
  cadrul Poliției ... au fost sesizați prin S.N.U.A.U. 112 cu privire la ..."): 329047 (Rohia accident) ↔ 329218
  (shepherd found dead) description word Dice 0.39; 331024 (Sighet hit-and-run) ↔ 331106 (assault) description
  trigrams 0.37 × 0.9.
- **Recurring notices** chain day to day: Vital water interruptions (4 of the 20 #1 stories), ANM warnings, roads.
- **Round-ups** covering several incidents link their clusters.
- **Display:** each source showed its latest article in the cluster, which could be another story's.

## Variants tried
Wrong / lost sources against the labels (raw counts: a source whose right article replaced a wrong one still
counts as wrong, so "wrong" is overstated). Recounted by hand: the cap ~22 wrong / 0 lost at #1 and ~9 / 1 in
ranks 2-10; full IDF ~17 / 1 and ~8 / 5 (it splits Vișeu de Sus 4 → 2+1+1). More than half of the cap's remaining
wrong sources are same-occasion stories (other institutions' National Day promotions, a previous day's Vital notice):

| variant | #1: wrong / lost | ranks 2-10: wrong / lost | #1 avg sources |
|---|---|---|---|
| before | 44 / 0 | 20 / 0 | 9.2 |
| word weights `idf` (full IDF, 30 days) | 28 / 1 | 10 / 7 | 8.4 |
| word weights `min(1, idf / 3)` (chosen) | 33 / 0 | 13 / 1 | 8.6 |
| idf + pairs > 18 h apart need 0.5 | 24 / 2 | 9 / 7 | 8.3 |
| thresholds 0.30 / 0.40 with idf | 42 / 0, 20 / 18 | 20 / 1, 5 / 23 | |
| average linkage 0.25 / 0.30 | 25 / 10, 22 / 16 | 14 / 2, 9 / 8 | |

- Full IDF gains the most but, with real word counts, breaks the handball test case (2 of 3 links drop to 0.32 and
  0.29: the score's numbers are common words) and merges the police local/national test case (0.34 → 0.37: the
  common words the titles don't share stop protecting them). The cap keeps both (0.36-0.44; 0.24 and 0.33).
- The TAROM "different angles" test case can't be kept by any weighting: it linked only through "Baia Mare" and
  "Satu Mare" (0.36 → 0.30 with the cap), the same mechanism behind most false merges.
- IDF from the 300 rows alone splits big stories (their own names become common): Zetea's pension statement
  8 → 7 + 1. Hence 30 days of articles, reloaded daily.
- Average linkage stops chaining but splits big stories and, at 0.25, merges pairs that should stay apart.
- Headline = the earliest article linked to the cluster's most central one: rejected (of 12 labeled changes,
  1 better, 2 worse; 9% of headlines changed). Per other source, its article closest to the headline: kept (9% of
  clusters change an article; of 10 sampled, 6-7 now match the headline's story, none worse).

## Still merged (not addressed)
- Police press-release wording: "polițiștii" is in 525 of 5,650 articles (weight 0.79), so the cap barely touches
  it, and description trigrams aren't weighted. The #1 story of 12-07 (Rohia accident + shepherd found dead + Borșa
  death + Strâmtura threat, 8 sources for 4) stays merged; full IDF split it.
- Small towns' names keep full weight: a Tăuții-Măgherăuș holiday-decorations article stays in a house fire there.
- Same-occasion stories (other institutions' National Day promotions), Vital's notices of consecutive days.
