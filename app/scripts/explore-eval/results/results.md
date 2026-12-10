# Explore assistant evaluation

Started 2026-12-10T20:22:22.374Z, endpoint http://localhost:8100/v1, 28 Questions x 3 runs = 84 runs, max_tokens 2000, temperature 0.2, thinking off.

## Validity

- Parse-valid at the first attempt: 100% (84/84)
- Needed a repair round: 0% (0/84)
- Repaired to valid: n/a of those, 0% (0/84) of all runs
- Valid after at most one repair: 100% (84/84)
- Full failures (still invalid after the repair): 0% (0/84)
  - partial renders (root exists, errors remain): 0
  - blank (no root): 0
- Transport errors: 0

## Times

- Cold first token (first request of the run): median 0.3s, p90 0.3s, max 0.3s (n=1)
- Cold total: median 7.3s, p90 7.3s, max 7.3s (n=1)
- Warm first token: median 0.4s, p90 0.5s, max 0.6s (n=83)
- Warm total (first generation): median 7.8s, p90 11.6s, max 14.5s (n=83)
- Repair generation total: n/a
- Answer including repair, warm: median 7.8s, p90 11.6s, max 14.5s (n=83)
- Generated tokens per answer: median 161, max 289

## Content

- Expected queries used (query Questions): 100% (57/57)
- Expected arguments matched: 100% (57/57)
- Queries with an unknown name: 0 of 69
- Queries with an invalid argument: 0 of 69
- Text-only Questions that still wrote a Query: 0% (0/24)
- Runs with an invented figure: 8% (7/84)

## Per Question

| Question               | valid | repaired | failed | queries ok | args ok | invented | warm total (median) |
| ---------------------- | ----: | -------: | -----: | ---------: | ------: | -------: | ------------------: |
| dance-most (query)     |     3 |        0 |      0 |          3 |       3 |        0 |                8.3s |
| dance-chart (query)    |     3 |        0 |      0 |          3 |       3 |        0 |                8.1s |
| slip-jigs (query)      |     3 |        0 |      0 |          3 |       3 |        0 |                7.6s |
| tunes-top10 (query)    |     3 |        0 |      0 |          3 |       3 |        0 |                7.5s |
| tunes-popular (query)  |     3 |        0 |      0 |          3 |       3 |        0 |                7.4s |
| pairs (query)          |     3 |        0 |      0 |          3 |       3 |        0 |                7.8s |
| pairs-3 (query)        |     3 |        0 |      0 |          3 |       3 |        0 |                8.0s |
| artists (query)        |     3 |        0 |      0 |          3 |       3 |        0 |                8.7s |
| artists-5 (query)      |     3 |        0 |      0 |          3 |       3 |        0 |                7.1s |
| artists-20 (query)     |     3 |        0 |      0 |          3 |       3 |        0 |                7.8s |
| growth (query)         |     3 |        0 |      0 |          3 |       3 |        0 |                5.0s |
| growth-plain (query)   |     3 |        0 |      0 |          3 |       3 |        0 |                6.0s |
| keys-all (query)       |     3 |        0 |      0 |          3 |       3 |        0 |                7.7s |
| keys-jigs (query)      |     3 |        0 |      0 |          3 |       3 |        0 |                7.8s |
| keys-reels (query)     |     3 |        0 |      0 |          3 |       3 |        0 |                8.6s |
| keys-hornpipes (query) |     3 |        0 |      0 |          3 |       3 |        0 |                8.2s |
| keys-slides (query)    |     3 |        0 |      0 |          3 |       3 |        0 |                7.8s |
| overview (query)       |     3 |        0 |      0 |          3 |       3 |        0 |               12.6s |
| growth-and-top (query) |     3 |        0 |      0 |          3 |       3 |        0 |               10.3s |
| compare (open)         |     3 |        0 |      0 |          - |       - |        0 |               13.9s |
| what-reel (text)       |     3 |        0 |      0 |          - |       - |        0 |                6.1s |
| jig-vs-hornpipe (text) |     3 |        0 |      0 |          - |       - |        3 |               12.3s |
| slip-jig (text)        |     3 |        0 |      0 |          - |       - |        3 |                6.8s |
| modes (text)           |     3 |        0 |      0 |          - |       - |        0 |                8.1s |
| polka-speed (text)     |     3 |        0 |      0 |          - |       - |        1 |                8.5s |
| fastest (text)         |     3 |        0 |      0 |          - |       - |        0 |                9.8s |
| artist-reels (text)    |     3 |        0 |      0 |          - |       - |        0 |                9.3s |
| weather (text)         |     3 |        0 |      0 |          - |       - |        0 |                8.6s |

## Parse errors

None.

## Invented figures

- jig-vs-hornpipe run 1: 6 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 8 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 9 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 8 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 12 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 8 in "A jig is a lively dance tune in compound meter, most commonly 6/8 (or sometimes "; 4 in "A hornpipe is also in compound meter (usually 4/4 with a strong swing), but it h"; 4 in "A hornpipe is also in compound meter (usually 4/4 with a strong swing), but it h"
- slip-jig run 1: 9 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"; 8 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"; 6 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"; 8 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"; 4 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"; 4 in "A slip jig is a dance tune in 9/8 time, typically played at a brisk tempo. It is"
- jig-vs-hornpipe run 2: 6 in "A jig is a lively dance tune in compound time, most often in 6/8 (light jig) or "; 8 in "A jig is a lively dance tune in compound time, most often in 6/8 (light jig) or "; 12 in "A jig is a lively dance tune in compound time, most often in 6/8 (light jig) or "; 8 in "A jig is a lively dance tune in compound time, most often in 6/8 (light jig) or "; 4 in "A hornpipe is also in compound time (4/4 or 6/8 counted in 4), but it has a dist"; 4 in "A hornpipe is also in compound time (4/4 or 6/8 counted in 4), but it has a dist"; 6 in "A hornpipe is also in compound time (4/4 or 6/8 counted in 4), but it has a dist"; 8 in "A hornpipe is also in compound time (4/4 or 6/8 counted in 4), but it has a dist"; 4 in "A hornpipe is also in compound time (4/4 or 6/8 counted in 4), but it has a dist"
- slip-jig run 2: 9 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 8 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 6 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 8 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 4 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 4 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"; 9 in "A slip jig is a dance tune in 9/8 time, one of the distinctive forms in traditio"
- jig-vs-hornpipe run 3: 6 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 8 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 12 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 8 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 9 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 8 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 4 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 4 in "A jig is a dance tune in compound time, most often in 6/8, though there are also"; 4 in "A hornpipe is also in compound time but typically in 4/4 with a dotted rhythm, g"; 4 in "A hornpipe is also in compound time but typically in 4/4 with a dotted rhythm, g"
- slip-jig run 3: 9 in "A slip jig is a dance tune in 9/8 time, giving it a distinctive loping, triple f"; 8 in "A slip jig is a dance tune in 9/8 time, giving it a distinctive loping, triple f"
- polka-speed run 3: 6 in "A polka is a lively Central European dance in moderate double time, while a jig "; 8 in "A polka is a lively Central European dance in moderate double time, while a jig "
