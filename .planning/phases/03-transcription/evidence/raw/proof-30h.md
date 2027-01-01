VERDICT: NO-GO: three checks of the pass list failed on the 30-hour run: longest_gap_over_speech_ms (16,670 ms, at most 2,000 allowed), same_voice_pct (0.00%, at least 95 needed) and quiet_lines (5 of 6); the speaker clause is not guaranteed.

### D-10 30 hours started
- utc: 2027-01-01T06:22:58Z
- git: 2a1bb17-dirty

$ bash -c set -e; P="$HOME/Markora-private/phase3"; grep -E "^PROOF (shape_ms|shape_bytes|speech_s): " "$P/material/build30h.log"; grep -q -x "MATERIAL build30h finished: exit=0" "$P/material/build30h.log"; echo "PROOF quiet_lines_planted: $(grep -c "^LAYOUT quiet_line " "$P/material/thirty-hours.layout")"; L="$P/long30/run.log"; for k in restart_option material_ms parts_planned expected_usd; do grep -m 1 "^PROOF $k: " "$L"; done; echo "PROOF long30_started: yes"

```text
PROOF shape_ms: 108000003
PROOF shape_bytes: 460800609
PROOF speech_s: 104847 in 2251 stretches
PROOF quiet_lines_planted: 6
PROOF restart_option: once
PROOF material_ms: 108000003
PROOF parts_planned: 33
PROOF expected_usd: 9.692800
PROOF long30_started: yes
```
exit=0

### D-10 30 hours verdict
- utc: 2027-01-01T07:07:27Z
- git: 8d18019

$ bash -c grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/long30-report/run.log"

```text
PROOF restart_option: none
PROOF wall_s: 2394.913
PROOF gaps_over_2s: 75 total_ms: 367586
PROOF gap_1: at_ms=4016390 len_ms=16670 source=talk source_s=416
PROOF gap_2: at_ms=101215880 len_ms=16430 source=talk source_s=416
PROOF gap_3: at_ms=84087005 len_ms=14840 source=book source_s=3705
PROOF gap_4: at_ms=7306125 len_ms=14790 source=book source_s=3705
PROOF gap_5: at_ms=4984425 len_ms=13640 source=talk source_s=1384
PROOF gap_6: at_ms=50840945 len_ms=13410 source=book source_s=47240
PROOF gap_7: at_ms=102097705 len_ms=13020 source=talk source_s=1298
PROOF gap_8: at_ms=55898560 len_ms=12320 source=book source_s=52298
PROOF gap_9: at_ms=5690900 len_ms=12100 source=talk source_s=2090
PROOF gap_10: at_ms=82036225 len_ms=8400 source=book source_s=1654
PROOF gap_11: at_ms=7208522 len_ms=8398 source=book source_s=3608
PROOF gap_12: at_ms=62907595 len_ms=8045 source=book source_s=59307
PROOF gap_13: at_ms=81999514 len_ms=7511 source=book source_s=1618
PROOF gap_14: at_ms=1618000 len_ms=7455 source=book source_s=1618
PROOF gap_15: at_ms=56507665 len_ms=7235 source=book source_s=52907
PROOF gap_16: at_ms=53781522 len_ms=6978 source=book source_s=50181
PROOF gap_17: at_ms=53773750 len_ms=6772 source=book source_s=50173
PROOF gap_18: at_ms=1639540 len_ms=6560 source=book source_s=1639
PROOF gap_19: at_ms=82021060 len_ms=6480 source=book source_s=1639
PROOF gap_20: at_ms=6157170 len_ms=5280 source=talk source_s=2557
PROOF gap_21: at_ms=102186700 len_ms=5280 source=talk source_s=1387
PROOF gap_22: at_ms=55994665 len_ms=4645 source=book source_s=52394
PROOF gap_23: at_ms=103446630 len_ms=4480 source=talk source_s=2647
PROOF gap_24: at_ms=6247220 len_ms=4400 source=talk source_s=2647
PROOF gap_25: at_ms=28854325 len_ms=4355 source=book source_s=25253
PROOF gap_26: at_ms=103095385 len_ms=4165 source=talk source_s=2295
PROOF gap_27: at_ms=28603395 len_ms=4127 source=book source_s=25002
PROOF gap_28: at_ms=56501985 len_ms=4000 source=book source_s=52901
PROOF gap_29: at_ms=55931885 len_ms=3920 source=book source_s=52331
PROOF gap_30: at_ms=28842600 len_ms=3805 source=book source_s=25242
PROOF gap_31: at_ms=56518580 len_ms=3755 source=book source_s=52918
PROOF gap_32: at_ms=62714505 len_ms=3600 source=book source_s=59113
PROOF gap_33: at_ms=84538730 len_ms=3360 source=book source_s=4157
PROOF gap_34: at_ms=7757760 len_ms=3325 source=book source_s=4157
PROOF gap_35: at_ms=103076000 len_ms=3280 source=talk source_s=2276
PROOF gap_36: at_ms=103317235 len_ms=3280 source=talk source_s=2517
PROOF gap_37: at_ms=28504360 len_ms=3235 source=book source_s=24903
PROOF gap_38: at_ms=6117745 len_ms=3120 source=talk source_s=2517
PROOF gap_39: at_ms=57683905 len_ms=3120 source=book source_s=54083
PROOF gap_40: at_ms=73925175 len_ms=3085 source=book source_s=70324
PROOF gap_41: at_ms=29083685 len_ms=3040 source=book source_s=25483
PROOF gap_42: at_ms=56580685 len_ms=3040 source=book source_s=52980
PROOF gap_43: at_ms=63396495 len_ms=3027 source=book source_s=59795
PROOF gap_44: at_ms=5007825 len_ms=2915 source=talk source_s=1407
PROOF gap_45: at_ms=29459575 len_ms=2880 source=book source_s=25859
PROOF gap_46: at_ms=29639960 len_ms=2845 source=book source_s=26039
PROOF gap_47: at_ms=102207555 len_ms=2755 source=talk source_s=1408
PROOF gap_48: at_ms=56529535 len_ms=2720 source=book source_s=52929
PROOF gap_49: at_ms=2207530 len_ms=2695 source=book source_s=2207
PROOF gap_50: at_ms=6097125 len_ms=2675 source=talk source_s=2497
PROOF gap_51: at_ms=65226520 len_ms=2640 source=book source_s=61625
PROOF gap_52: at_ms=6081990 len_ms=2495 source=talk source_s=2481
PROOF gap_53: at_ms=4252345 len_ms=2480 source=talk source_s=652
PROOF gap_54: at_ms=5949405 len_ms=2480 source=talk source_s=2349
PROOF gap_55: at_ms=103281530 len_ms=2445 source=talk source_s=2482
PROOF gap_56: at_ms=5897645 len_ms=2415 source=talk source_s=2297
PROOF gap_57: at_ms=6878540 len_ms=2400 source=talk source_s=3278
PROOF gap_58: at_ms=103442150 len_ms=2400 source=talk source_s=2642
PROOF gap_59: at_ms=28538915 len_ms=2320 source=book source_s=24938
PROOF gap_60: at_ms=100963185 len_ms=2320 source=talk source_s=163
PROOF gap_61: at_ms=5876510 len_ms=2240 source=talk source_s=2276
PROOF gap_62: at_ms=62592545 len_ms=2240 source=book source_s=58992
PROOF gap_63: at_ms=50866035 len_ms=2215 source=book source_s=47265
PROOF gap_64: at_ms=29522522 len_ms=2198 source=book source_s=25922
PROOF gap_65: at_ms=51605650 len_ms=2160 source=book source_s=48005
PROOF gap_66: at_ms=63619875 len_ms=2160 source=book source_s=60019
PROOF gap_67: at_ms=8977860 len_ms=2135 source=book source_s=5377
PROOF gap_68: at_ms=36020395 len_ms=2115 source=book source_s=32419
PROOF gap_69: at_ms=101002945 len_ms=2095 source=talk source_s=203
PROOF gap_70: at_ms=62580620 len_ms=2085 source=book source_s=58980
PROOF gap_71: at_ms=4160510 len_ms=2080 source=talk source_s=560
PROOF gap_72: at_ms=101360000 len_ms=2080 source=talk source_s=560
PROOF gap_73: at_ms=28675160 len_ms=2075 source=book source_s=25074
PROOF gap_74: at_ms=85758870 len_ms=2025 source=book source_s=5377
PROOF gap_75: at_ms=101172175 len_ms=2025 source=talk source_s=372
PROOF voices_from_0_s: part=1 repeat_part=25 same_pct=0.00 compared_s=1919 voices=13 repeat_voices=12
PROOF voices_from_2118_s: part=1 repeat_part=26 same_pct=0.00 compared_s=1005 voices=4 repeat_voices=3
PROOF voices_from_3300_s: part=2 repeat_part=26 same_pct=0.00 compared_s=250 voices=4 repeat_voices=2
PROOF rebuilt_lines: equal
PROOF rebuilt_same_voice_pct: 0.00
SPEND long30: expected_usd=9.989200 ledger_usd=13.752015 stop_usd=60
PROOF parts_done: 33/33
PROOF slowest_part_s: 400.218
PROOF last_word_gap_ms: -484
PROOF times_go_back: 0
PROOF longest_gap_over_speech_ms: 16670
PROOF longest_gap_at_ms: 4016390
PROOF same_voice_pct: 0.00
PROOF quiet_lines: 5/6
PROOF forced_kills: 1
PROOF requests_source: usage_log
PROOF requests: 34 submissions: 34 no_answer: 1 absent: 0
PROOF cannot_prove: accuracy on Plaud's microphone
PROOF cannot_prove: far or overlapping voices over a day
PROOF cannot_prove: Hinglish at length
PROOF cannot_prove: Plaud's own 30-hour file layout
PROOF cannot_prove: the Fold transcribing 30 hours alone
PROOF checks_failed: longest_gap_over_speech_ms,same_voice_pct,quiet_lines
PROOF passed: no
PROOF speaker_clause: not_guaranteed
PROOF finished: yes
```
exit=0

### D-10 what lies behind the failed checks
- utc: 2027-01-01T07:07:36Z
- git: 8d18019-dirty

$ bash -c for s in gapwords one voices quiet enone; do echo "== $s"; python3 -I build/$s.py || exit 1; done

```text
== gapwords
raw words 302434 in utterances 302434 in cores 292234
gaps 75 total_s 367.586 with raw words inside 1 raw words 12
   (102186700, 5280, 'talk', 1387) 12
book 46 224.141
talk 29 143.445
over 10000 9 127.22
over 5000 21 211.614
over 2000 75 367.586
in the two measured places 3 42.65 [(84087005, 14840), (7306125, 14790), (102097705, 13020)]
places 63 seen twice 12
speech_s 104847.008 share_pct 0.351
by 3 h: [122.7, 0.0, 30.9, 2.1, 31.5, 65.9, 5.7, 42.6, 0.0, 66.1]
== one
part 31 [{'role': 'OVERLAP', 'srcStartMs': 98880000, 'srcEndMs': 99000000}, {'role': 'CORE', 'srcStartMs': 99000000, 'srcEndMs': 102300000}] seam {'prevEnd': 9570, 'nextStart': 198, 'atMs': 98952827}
   OVERLAP words 102175-102200 s: 0 [] []
   CORE words 102175-102200 s: 48 [102176915, 102177195, 102177315] [102199475, 102199835, 102199995]
part 32 [{'role': 'OVERLAP', 'srcStartMs': 102180000, 'srcEndMs': 102300000}, {'role': 'CORE', 'srcStartMs': 102300000, 'srcEndMs': 105600000}] seam {'prevEnd': 8198, 'nextStart': 88, 'atMs': 102215560}
   OVERLAP words 102175-102200 s: 47 [102181240, 102182960, 102183840] [102198975, 102199455, 102199855]
   CORE words 102175-102200 s: 0 [] []
== voices
source book: voices=166 no_voice_s=0 spoken_s=93775 voices_for_90_pct=45 under_10_s=31
source talk: voices=21 no_voice_s=0 spoken_s=6652 voices_for_90_pct=11 under_10_s=3
source quiet: voices=2 no_voice_s=0 spoken_s=41 voices_for_90_pct=2 under_10_s=0
piece 0 book 0-3600: voices=16 no_voice_s=0 spoken_s=3219 voices_for_90_pct=4 under_10_s=7
piece 1 talk 3600-7200: voices=10 no_voice_s=0 spoken_s=3313 voices_for_90_pct=6 under_10_s=1
piece 2 book 7200-80381: voices=104 no_voice_s=0 spoken_s=68718 voices_for_90_pct=34 under_10_s=17
piece 3 book 80381-100199: voices=40 no_voice_s=0 spoken_s=18483 voices_for_90_pct=7 under_10_s=10
piece 4 quiet 100199-100799: voices=2 no_voice_s=0 spoken_s=41 voices_for_90_pct=2 under_10_s=0
piece 5 talk 100799-104400: voices=11 no_voice_s=0 spoken_s=3338 voices_for_90_pct=5 under_10_s=2
piece 6 book 104400-108000: voices=13 no_voice_s=0 spoken_s=3354 voices_for_90_pct=5 under_10_s=2
voices in book and talk: 10
part labels with_5s_evidence carried_over enough_but_new pct_of_talk_by_known_voices
2 11 1 1 0 8
3 8 3 3 0 45
4 9 1 1 0 18
5 8 3 3 0 90
6 8 3 3 0 88
7 7 3 3 0 92
8 7 1 1 0 28
9 12 3 6 0 83
10 7 3 3 0 59
11 9 3 4 0 50
12 8 4 4 0 66
13 7 4 4 0 60
14 7 3 3 0 63
15 5 3 3 0 76
16 4 3 3 0 99
17 7 3 3 0 50
18 10 2 3 0 40
19 5 1 1 0 41
20 7 2 3 0 75
21 4 1 1 0 41
22 4 2 2 0 93
23 6 3 3 0 58
24 5 3 3 0 100
25 11 1 1 0 15
26 5 2 3 0 96
27 6 3 4 0 99
28 10 2 2 0 87
29 8 1 1 0 64
30 7 4 4 0 96
31 9 2 3 0 50
32 12 3 3 0 43
33 10 3 4 0 64
repeat 0-2118: shared_s=1930 same_id_s=0 best_one_to_one_pct=73.9
repeat 2118-3300: shared_s=1008 same_id_s=0 best_one_to_one_pct=96.1
repeat 3300-3600: shared_s=253 same_id_s=0 best_one_to_one_pct=96.0
== quiet
part 31 [('OVERLAP', 98880000, 99000000), ('CORE', 99000000, 102300000)]
1 100249478 lines 0 raw words 0 conf [] raw words within 30 s 0 first/last rel s []
2 100349478 lines 1 raw words 22 conf [0.97, 0.97, 1.0, 1.0, 0.99, 1.0, 0.96, 0.99, 1.0, 1.0, 1.0, 1.0] raw words within 30 s 22 first/last rel s [0.9, 7.9]
3 100449478 lines 4 raw words 15 conf [0.28, 0.83, 1.0, 1.0, 0.49, 0.81, 1.0, 1.0, 1.0, 0.99, 1.0, 0.99] raw words within 30 s 15 first/last rel s [-0.2, 7.3]
4 100549478 lines 1 raw words 32 conf [0.97, 0.99, 0.87, 0.74, 0.79, 0.96, 0.98, 0.82, 0.92, 1.0, 1.0, 0.97] raw words within 30 s 32 first/last rel s [-0.2, 7.9]
5 100649478 lines 4 raw words 16 conf [0.58, 0.97, 0.84, 0.49, 0.69, 0.77, 0.6, 0.67, 0.76, 0.99, 0.99, 0.75] raw words within 30 s 16 first/last rel s [-0.1, 6.8]
6 100749478 lines 2 raw words 25 conf [0.65, 1.0, 0.96, 0.99, 0.99, 1.0, 1.0, 1.0, 0.8, 0.78, 1.0, 0.99] raw words within 30 s 25 first/last rel s [-0.2, 7.7]
raw words in the 10 min 110 outside the six lines 0
== enone
levels in recording, line 1, per s [-64.3, -59.5, -59.6, -56.7, -56.0, -62.7, -63.5, -64.0]
noise -64.7
EN-1 level -31.4 corr with line 1 (0.767, 49)
EN-2 level -27.5 corr with line 1 (0.045, 109)
HE-5 level -22.1 corr with line 1 None
HI-1 level -21.8 corr with line 1 (0.054, 328)
HI-2 level -20.9 corr with line 1 None
HI-3 level -26.7 corr with line 1 None
golden clips through the app, EN-1, words 121-129: 27 min conf 0.29467773 | 60-68: 26
```
exit=0

