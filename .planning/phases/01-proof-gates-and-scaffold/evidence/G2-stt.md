VERDICT: GO — default C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin, script policy P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%), FULL (7 clips), basis=public-set — public datasets, not Plaud audio: WER likely optimistic; re-score on at least 2 real Plaud recordings (D-07)

# G2 — STT gate (SC-2, STT-03) evidence

### converter self-test
- utc: 2026-12-01T22:33:22Z
- git: 3b6ebbd-dirty

$ python3 -I tools/stt-eval/test_fetch.py

```text
ok diarbench_gloss
ok diarbench_number_gloss
ok tags_fillers_stripped
ok speakers_first_appearance
ok diarbench_cut
ok mucs_codemix
ok ami_time_order
ok fleurs_transcription_verbatim
ok tar_member_guard
ok join_with_silence
ok refs_lock_written_once
ok ami_fallback_mix
ok no_signed_url_printed
ok tofu_record_then_refuse
ok route_single_file
ok route_multipart_long
ok route_ami_reconstruction_pinned
ok route_fleurs_member
ok manifest_public_only
ok stdlib_only
ok coverage_untested
ok manifest_hash_lines
```
exit=0

### public golden set fetched (D-07, D-34, D-35)
- utc: 2026-12-01T22:46:03Z
- git: 3b6ebbd-dirty

$ python3 -I tools/stt-eval/fetch_public.py --golden ~/HoloGolden

```text
ITEM HI-1 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.199 sha256=dad91212fc8be9495e0e3250bd35e0c6538ed1929674f2a2da0d83e7666fd996 route=direct fetch=downloaded
ITEM HI-2 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.063 sha256=ebbd89f351ae130506b65cc872514159cbf38e241e7d3abcbb6b006f40c609a4 route=direct fetch=downloaded
ITEM HI-3 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.514 sha256=e4b1e1b9893f1af7320146ee876b942ac199a28dd51b72b9cc411c1b8afc8b50 route=direct fetch=downloaded
ITEM HI-4 sarvamai/indic-diarbench CC-BY-4.0 audio_s=278.000 sha256=98dd557b9f63835940dfb3a48c79d4c6b28db7011b426a8cab65d18f95fab428 route=direct fetch=downloaded
ITEM EN-1 edinburghcstr/ami CC-BY-4.0 audio_s=300.000 sha256=a15017d0d3c871866971ee178052a0ce3a7e44d6fbf89fc23dcab326511b65f5 route=direct fetch=downloaded
ITEM EN-2 edinburghcstr/ami CC-BY-4.0 audio_s=300.000 sha256=07c2891ae6ad7c507b2a4f15b2dcd0a2343491df9e4e6a58f9db0d0b2c5e1382 route=direct fetch=downloaded
ITEM HE-5 dianavdavidson/MUCS-Hinglish CC-BY-SA-4.0 audio_s=298.225 sha256=35dd72af1f25a47b701bb43aa86c0e2fe2a2331d7992c0db2ad6b8f0eb80f949 route=direct fetch=downloaded
ITEM LONG sarvamai/indic-diarbench CC-BY-4.0 audio_s=3600.520 sha256=8570242b206d4a3fb4e9ba0b45e6512368435bb9156823016e932cb28eaff7ae route=direct fetch=downloaded
ITEM COV-af google/fleurs CC-BY-4.0 audio_s=27.880 sha256=2ccfbb6568b6aca991e611b2bbab05d3d52b9c78c861cc2e483918ebe4854134 route=direct fetch=downloaded
ITEM COV-am google/fleurs CC-BY-4.0 audio_s=28.240 sha256=3fb376b483acc12e2dec62ebccd08b442eb7cfa8af09da0ec135686e94157dea route=direct fetch=downloaded
ITEM COV-ar google/fleurs CC-BY-4.0 audio_s=23.320 sha256=4be8910a6f16e04996c2fbbc4fd66671f2338c026013ca7835e8411aec07247e route=direct fetch=downloaded
ITEM COV-as google/fleurs CC-BY-4.0 audio_s=22.000 sha256=32f47921ee539e1002b115d2c7b168a0b807c5645ce91715968063d25cd03b1b route=direct fetch=downloaded
ITEM COV-az google/fleurs CC-BY-4.0 audio_s=29.440 sha256=c75633ebc643c1a43410dfac068756bde25e698af8947614e8b23852f77e3c92 route=direct fetch=downloaded
ITEM COV-be google/fleurs CC-BY-4.0 audio_s=36.040 sha256=9acbd1847f5675b7b03e95ede916d62f73c22870406c4ed66feea86079e0f1fd route=direct fetch=downloaded
ITEM COV-bg google/fleurs CC-BY-4.0 audio_s=23.800 sha256=1e82ce734a6d0fc3046948d71310b2c37819d17962bfc0fe3b0acc5d09981f3f route=direct fetch=downloaded
ITEM COV-bn google/fleurs CC-BY-4.0 audio_s=27.640 sha256=9f4919cc4849bd15a598459e8ae103dcc1d0429dc58ea1752453619236d688b2 route=direct fetch=downloaded
ITEM COV-bs google/fleurs CC-BY-4.0 audio_s=33.520 sha256=94e5924ba7fbe0a3c1136b796260e770546c631d376ebad2c062fa411237f11d route=direct fetch=downloaded
ITEM COV-ca google/fleurs CC-BY-4.0 audio_s=30.760 sha256=7006cf20a21b2892b6fb8c8bc50ff918ae03394a4f85aa707f3cafe61d55031f route=direct fetch=downloaded
ITEM COV-ckb google/fleurs CC-BY-4.0 audio_s=23.080 sha256=ec33d0867663c79ff18646d2fb0d74e4ae9a24b86b163e956a72be071b1cbb9c route=direct fetch=downloaded
ITEM COV-zh google/fleurs CC-BY-4.0 audio_s=19.660 sha256=d7cc3d96866c471905b2f8742589c37ef9e799905cafaf35e4ec83d1a621ba49 route=direct fetch=downloaded
ITEM COV-cs google/fleurs CC-BY-4.0 audio_s=31.060 sha256=2f961b24e81d98c7eee6ce021c54792528c433155feeec2baab36683d9650d1c route=direct fetch=downloaded
ITEM COV-cy google/fleurs CC-BY-4.0 audio_s=23.440 sha256=5a87581605bc0fea2cb7826ad95d76ac0e4b9cde3fbede876bca06c3fc441798 route=direct fetch=downloaded
ITEM COV-da google/fleurs CC-BY-4.0 audio_s=24.340 sha256=b7ef2d7cf70b0ec4ef215363c4cbddb8eaacb867afa804d4a85cce45af5bb80a route=direct fetch=downloaded
ITEM COV-de google/fleurs CC-BY-4.0 audio_s=30.100 sha256=0a9bb8d1743255ad9610b7b8ad3da308a49b944737e4ae062032793746abf989 route=direct fetch=downloaded
ITEM COV-el google/fleurs CC-BY-4.0 audio_s=24.820 sha256=57d22d04648952781d10d3c95fd35dc9cfa65363c4a931495ee920f2b31e7775 route=direct fetch=downloaded
ITEM COV-en google/fleurs CC-BY-4.0 audio_s=20.320 sha256=cafecabae0ad9cb2af41565a8857f4ff6e26e7ab9990f35c1a3abdff102725bc route=direct fetch=downloaded
ITEM COV-es google/fleurs CC-BY-4.0 audio_s=35.200 sha256=925011e82b8bc603c67d0841556b210507e215290ced78138b242ec8d2ea03da route=direct fetch=downloaded
ITEM COV-et google/fleurs CC-BY-4.0 audio_s=27.040 sha256=e1692c6fee35ec72ccbad756437d372590772e59225add4630ad54401a5b1e9a route=direct fetch=downloaded
ITEM COV-fa google/fleurs CC-BY-4.0 audio_s=29.200 sha256=4b9c8162fde1adb90754b910802fd795dd3270bec39248971a8d463959cd062d route=direct fetch=downloaded
ITEM COV-fi google/fleurs CC-BY-4.0 audio_s=34.840 sha256=703d36fdb78c3704dfab94fe93de01c7db82f9d6be5df9b2900693f0b2415eb8 route=direct fetch=downloaded
ITEM COV-tl google/fleurs CC-BY-4.0 audio_s=37.720 sha256=b4381012bfb802661c545045696f0e06dbe0b20b0f05cd2e89e872c29b0f852b route=direct fetch=downloaded
ITEM COV-fr google/fleurs CC-BY-4.0 audio_s=34.600 sha256=4c27c12c2a871762db992868a37e98922e749dc4810b6504d3f912332935f0f2 route=direct fetch=downloaded
ITEM COV-gl google/fleurs CC-BY-4.0 audio_s=24.520 sha256=b4fdf360fc33a43c318855150fd95593d0641bbf1bf000b9ecee930217bea9b5 route=direct fetch=downloaded
ITEM COV-gu google/fleurs CC-BY-4.0 audio_s=20.560 sha256=bf0ac0eaf6984b8f99179bc09a686df6a3d03dbc666784624c36bc0078f7da72 route=direct fetch=downloaded
ITEM COV-ha google/fleurs CC-BY-4.0 audio_s=34.660 sha256=0ed17e8498efc1abc7fc1fc86f8a2ecd2dc6f19e3dd3283983a667466f92dd5f route=direct fetch=downloaded
ITEM COV-he google/fleurs CC-BY-4.0 audio_s=22.900 sha256=07131fed57fa7544652e594ba7159d43e26854454728211cbd0ead1d298e3dfc route=direct fetch=downloaded
ITEM COV-hi google/fleurs CC-BY-4.0 audio_s=23.920 sha256=1b720458200f163a1609b6740f1065c433089a5e364f19b65a0ff871edc98d14 route=direct fetch=downloaded
ITEM COV-hr google/fleurs CC-BY-4.0 audio_s=20.980 sha256=3799b1dfa0e060eeffdefe1c9eace5bd1b62c6389f7f7c94b3774fa0fa017cdf route=direct fetch=downloaded
ITEM COV-hu google/fleurs CC-BY-4.0 audio_s=25.180 sha256=5f9cc322556c6d52c16f128f2f658454c32cc9c7900fb8ef4ae4d1ee66af3d32 route=direct fetch=downloaded
ITEM COV-hy google/fleurs CC-BY-4.0 audio_s=17.560 sha256=3aab85d5e3ebbf0da81ce7ee176ae04d859ec70c44bde78be1c47ace19826480 route=direct fetch=downloaded
ITEM COV-id google/fleurs CC-BY-4.0 audio_s=17.260 sha256=a0e993cf9136f1bdde459099dfca614b50d0b6cf7fde227c1e2f4a31aa2c7543 route=direct fetch=downloaded
ITEM COV-is google/fleurs CC-BY-4.0 audio_s=24.880 sha256=95704e892d3fd97c7e594d5f31365289999b889330c4d16b8134651ead0e4942 route=direct fetch=downloaded
ITEM COV-it google/fleurs CC-BY-4.0 audio_s=28.600 sha256=feea21760c826f3d5338390d56df5fc66f4cab68c2b65b27563e9bdaec801359 route=direct fetch=downloaded
ITEM COV-ja google/fleurs CC-BY-4.0 audio_s=25.660 sha256=6e68789c1a1dac4d39efa3b4d19f3c5a4856d98305128d159078ae2ae1db3219 route=direct fetch=downloaded
ITEM COV-ka google/fleurs CC-BY-4.0 audio_s=28.360 sha256=fabc33ac8d6b1606f0effb3394f30051696a5e9cea93c1c21f65297ab8652267 route=direct fetch=downloaded
ITEM COV-kk google/fleurs CC-BY-4.0 audio_s=40.240 sha256=0c6cba1b38ac7e8eb8058c7c2c20114bf6f38b51c18eef09984dc7ebc326d49f route=direct fetch=downloaded
ITEM COV-kn google/fleurs CC-BY-4.0 audio_s=21.640 sha256=bdf548a9f1c2569c915a6b136ec38d4d4451b6b62da116e43b51181aa37127e1 route=direct fetch=downloaded
ITEM COV-ko google/fleurs CC-BY-4.0 audio_s=24.280 sha256=09a8397e58a8e946946c0bc11f731bc0741f60a3b6095b5e5d4f14c26a3510fb route=direct fetch=downloaded
ITEM COV-ky google/fleurs CC-BY-4.0 audio_s=21.160 sha256=fb78e52b8e4d8805c184039c310a82cb47fc75e53d8d37977f9d0ebd4a3c19cb route=direct fetch=downloaded
ITEM COV-lg google/fleurs CC-BY-4.0 audio_s=40.000 sha256=a7572343dff5fbb2f079769f9112ec423a4df281c9dcea14841ad9927bd0444b route=direct fetch=downloaded
ITEM COV-lt google/fleurs CC-BY-4.0 audio_s=15.400 sha256=e5fcd99960fc5e1ea43024274e61e6671137004a35efc40f221a7d3184b0efc2 route=direct fetch=downloaded
ITEM COV-luo google/fleurs CC-BY-4.0 audio_s=21.760 sha256=c6715054475671fbce63117985a6f5c28ffa66c50a438012993bdb125ab34d8d route=direct fetch=downloaded
ITEM COV-lv google/fleurs CC-BY-4.0 audio_s=25.120 sha256=77aa088e219c84668583c8ad7f9c03f588d2bc81e1979d271e88d3aefe3d0ff1 route=direct fetch=downloaded
ITEM COV-mk google/fleurs CC-BY-4.0 audio_s=19.060 sha256=03a791760ffb3b962d24b915cf06abd44ae1fe3d6c5174bd53a8ae2710117c61 route=direct fetch=downloaded
ITEM COV-ml google/fleurs CC-BY-4.0 audio_s=35.980 sha256=8c19486e460882ed5e6ee1bf7b005d0f59df1058ff14fde81a84ba991cce9658 route=direct fetch=downloaded
ITEM COV-mn google/fleurs CC-BY-4.0 audio_s=22.660 sha256=eaff1c242aa739dd25821b73858e6aa8f41a17acfe493b9c3436ff9dc5ecb6dd route=direct fetch=downloaded
ITEM COV-mr google/fleurs CC-BY-4.0 audio_s=16.360 sha256=ad7b2370f901e352a6f0d2dec3eb03880ef37ff92c46725d824aed64a63b2cc3 route=direct fetch=downloaded
ITEM COV-ms google/fleurs CC-BY-4.0 audio_s=17.500 sha256=8cfebe228213b5bd3fc4a3dd6daa372b6c34a4a6d38f31988fa1833a688646c4 route=direct fetch=downloaded
ITEM COV-no google/fleurs CC-BY-4.0 audio_s=27.400 sha256=621d61757a55361637e57f5149a36c43b153b456d50f7bbb4101146bf84a283d route=direct fetch=downloaded
ITEM COV-ne google/fleurs CC-BY-4.0 audio_s=26.920 sha256=11256558273e3b653fecf1a57a8d8b6ac06d128f485276042add7fd6b7f5fb21 route=direct fetch=downloaded
ITEM COV-nl google/fleurs CC-BY-4.0 audio_s=11.860 sha256=9d2e6c92edfe7989ccd22243bac3e12bd5c5bda6e4f685538b6086f0f5d1f28d route=direct fetch=downloaded
ITEM COV-or google/fleurs CC-BY-4.0 audio_s=25.060 sha256=700fb2b5a1c9a514e26deb42f01961b0e85efd6e1b02fd65907e47981d75a245 route=direct fetch=downloaded
ITEM COV-pa google/fleurs CC-BY-4.0 audio_s=18.460 sha256=d010f4a50af5e94b3c7c80ee2a8918fc73452fdbb19eb1f669cde914313aa241 route=direct fetch=downloaded
ITEM COV-pl google/fleurs CC-BY-4.0 audio_s=20.800 sha256=1a7079bb54fc3cb3af92ba029520d27df87384cffef7c9d827e95134290b49c7 route=direct fetch=downloaded
ITEM COV-ps google/fleurs CC-BY-4.0 audio_s=22.000 sha256=fd1ebae55679228ee65ac497ebaa09cb7bd9edaf09147a0a2340d781b284241e route=direct fetch=downloaded
ITEM COV-pt google/fleurs CC-BY-4.0 audio_s=32.380 sha256=0fc023146a53b18f7e2315f6cbb9861a2355ee6a0f168514497d048aaa78a7e3 route=direct fetch=downloaded
ITEM COV-ro google/fleurs CC-BY-4.0 audio_s=20.860 sha256=247debd587fb8e6696cb28c1e1701b8bba4046563d849e5494ce9a832cd187c3 route=direct fetch=downloaded
ITEM COV-ru google/fleurs CC-BY-4.0 audio_s=29.440 sha256=ac4dc700bc69fc6ee891fc51229a30e32024025efc4a595102d359eb3f88371f route=direct fetch=downloaded
ITEM COV-sd google/fleurs CC-BY-4.0 audio_s=22.000 sha256=26e7398611e297bca30cf8bcf0255616c924d0c9165e8654adc15bb2f193ba25 route=direct fetch=downloaded
ITEM COV-sk google/fleurs CC-BY-4.0 audio_s=27.580 sha256=e77258e872c0dccaa49efb5ec568d2d07be2667a6c2191b2f0a11f75777ecb1c route=direct fetch=downloaded
ITEM COV-sl google/fleurs CC-BY-4.0 audio_s=17.260 sha256=9d07798a73a122b592c4141b46fb005ae4142c4a0a516f53c3efa15e64142358 route=direct fetch=downloaded
ITEM COV-sr google/fleurs CC-BY-4.0 audio_s=25.700 sha256=b14b1a13bab44b7823c6bbb9513fbabc56e854c22e68dbd4e68db8c7d11b5344 route=direct fetch=downloaded
ITEM COV-sv google/fleurs CC-BY-4.0 audio_s=19.540 sha256=25ced90508a7b1acb2032e194e5e7214dba04b06c6124ccf2b16de183fcfa66e route=direct fetch=downloaded
ITEM COV-sw google/fleurs CC-BY-4.0 audio_s=31.960 sha256=119a40949c78049df0da9857d9ef20b924d31c54d24e0311f95306fd28733c7e route=direct fetch=downloaded
ITEM COV-ta google/fleurs CC-BY-4.0 audio_s=15.760 sha256=1c3704aee287958dfd97b27c524d015bfc003b708ef621eeabeb576d618ad9b2 route=direct fetch=downloaded
ITEM COV-te google/fleurs CC-BY-4.0 audio_s=16.000 sha256=b7a22d41f989808b11d3983269f865201629b0abbc275dad26ac2cb74e92e8b8 route=direct fetch=downloaded
ITEM COV-th google/fleurs CC-BY-4.0 audio_s=17.020 sha256=403411d0b0e152086074e3448680ebdfb66aade7ee5999c82c53a59fbf18a319 route=direct fetch=downloaded
ITEM COV-tr google/fleurs CC-BY-4.0 audio_s=27.520 sha256=8340aa0501a557506f82d6f5376a205033e4e3ddc46d3d601ff3d8793a22f165 route=direct fetch=downloaded
ITEM COV-uk google/fleurs CC-BY-4.0 audio_s=15.460 sha256=35b1a1169a49878ef1b77f1067e9d127d251971258e1c34352babe1bd26d6881 route=direct fetch=downloaded
ITEM COV-ur google/fleurs CC-BY-4.0 audio_s=19.480 sha256=53ff02798dc224753006bd3a52e525b85369295019832bbfe262c5afe1028a1a route=direct fetch=downloaded
ITEM COV-uz google/fleurs CC-BY-4.0 audio_s=21.280 sha256=ac84bc76756f811f75166babdd4f939dbfa418d8c316097ca8ae9fdf22dc2021 route=direct fetch=downloaded
ITEM COV-vi google/fleurs CC-BY-4.0 audio_s=19.600 sha256=d70387c8c370d5c28855bf7bfc823bb46e82f00493700bbf0616ce91640bd89a route=direct fetch=downloaded
ITEM COV-xh google/fleurs CC-BY-4.0 audio_s=36.580 sha256=488c4a5b18e99a73d14661afe2f36f3387265cbe4c375fe777b50c70c5215ae9 route=direct fetch=downloaded
ITEM COV-yo google/fleurs CC-BY-4.0 audio_s=36.700 sha256=8722ff9e2bca4d73b2ea2913160d3322f5671e23618b33c6f766637b7422b63e route=direct fetch=downloaded
ITEM COV-zh-HK google/fleurs CC-BY-4.0 audio_s=21.460 sha256=b4f6f92aabb31399725340c3276ca25e5dc5cfc2ebc197600566cd9b75b4725a route=direct fetch=downloaded
ITEM COV-zu google/fleurs CC-BY-4.0 audio_s=22.180 sha256=1a56cb11089c33210309f97063f237d0dc6e88fd4b2ef93156e8bdd675743de3 route=direct fetch=downloaded
ITEM COV-brx sarvamai/indic-diarbench CC-BY-4.0 audio_s=47.874 sha256=9a1170cf113f6db52604785d44dbe6a353854cc2e7dd08f7115254523d713307 route=direct fetch=downloaded
ITEM COV-ks sarvamai/indic-diarbench CC-BY-4.0 audio_s=179.328 sha256=81d7406a6309afdd49db6123c869c792bc4182e7d79fc40001d011f844bd710b route=direct fetch=downloaded
ITEM COV-kok sarvamai/indic-diarbench CC-BY-4.0 audio_s=55.810 sha256=288802a374eb60295c879798e365305d02eda91a37bb24ebdcd7508698ac9e23 route=direct fetch=downloaded
ITEM COV-sat sarvamai/indic-diarbench CC-BY-4.0 audio_s=112.866 sha256=636b852744e667ba2d206ab9f0a1c9e488a656a92284143c2672985db9653c58 route=direct fetch=downloaded
REFS-LOCK written 89
FETCH-SUMMARY items=90 clips=7 coverage=82 untested=19 downloaded_mb=474 ami_fallback=0
```
exit=0

### fetch re-run reproduces the set offline
- utc: 2026-12-01T22:46:19Z
- git: 3b6ebbd-dirty

$ python3 -I tools/stt-eval/fetch_public.py --golden ~/HoloGolden

```text
ITEM HI-1 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.199 sha256=dad91212fc8be9495e0e3250bd35e0c6538ed1929674f2a2da0d83e7666fd996 route=direct fetch=reused
ITEM HI-2 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.063 sha256=ebbd89f351ae130506b65cc872514159cbf38e241e7d3abcbb6b006f40c609a4 route=direct fetch=reused
ITEM HI-3 sarvamai/indic-diarbench CC-BY-4.0 audio_s=300.514 sha256=e4b1e1b9893f1af7320146ee876b942ac199a28dd51b72b9cc411c1b8afc8b50 route=direct fetch=reused
ITEM HI-4 sarvamai/indic-diarbench CC-BY-4.0 audio_s=278.000 sha256=98dd557b9f63835940dfb3a48c79d4c6b28db7011b426a8cab65d18f95fab428 route=direct fetch=reused
ITEM EN-1 edinburghcstr/ami CC-BY-4.0 audio_s=300.000 sha256=a15017d0d3c871866971ee178052a0ce3a7e44d6fbf89fc23dcab326511b65f5 route=direct fetch=reused
ITEM EN-2 edinburghcstr/ami CC-BY-4.0 audio_s=300.000 sha256=07c2891ae6ad7c507b2a4f15b2dcd0a2343491df9e4e6a58f9db0d0b2c5e1382 route=direct fetch=reused
ITEM HE-5 dianavdavidson/MUCS-Hinglish CC-BY-SA-4.0 audio_s=298.225 sha256=35dd72af1f25a47b701bb43aa86c0e2fe2a2331d7992c0db2ad6b8f0eb80f949 route=direct fetch=reused
ITEM LONG sarvamai/indic-diarbench CC-BY-4.0 audio_s=3600.520 sha256=8570242b206d4a3fb4e9ba0b45e6512368435bb9156823016e932cb28eaff7ae route=direct fetch=reused
ITEM COV-af google/fleurs CC-BY-4.0 audio_s=27.880 sha256=2ccfbb6568b6aca991e611b2bbab05d3d52b9c78c861cc2e483918ebe4854134 route=direct fetch=reused
ITEM COV-am google/fleurs CC-BY-4.0 audio_s=28.240 sha256=3fb376b483acc12e2dec62ebccd08b442eb7cfa8af09da0ec135686e94157dea route=direct fetch=reused
ITEM COV-ar google/fleurs CC-BY-4.0 audio_s=23.320 sha256=4be8910a6f16e04996c2fbbc4fd66671f2338c026013ca7835e8411aec07247e route=direct fetch=reused
ITEM COV-as google/fleurs CC-BY-4.0 audio_s=22.000 sha256=32f47921ee539e1002b115d2c7b168a0b807c5645ce91715968063d25cd03b1b route=direct fetch=reused
ITEM COV-az google/fleurs CC-BY-4.0 audio_s=29.440 sha256=c75633ebc643c1a43410dfac068756bde25e698af8947614e8b23852f77e3c92 route=direct fetch=reused
ITEM COV-be google/fleurs CC-BY-4.0 audio_s=36.040 sha256=9acbd1847f5675b7b03e95ede916d62f73c22870406c4ed66feea86079e0f1fd route=direct fetch=reused
ITEM COV-bg google/fleurs CC-BY-4.0 audio_s=23.800 sha256=1e82ce734a6d0fc3046948d71310b2c37819d17962bfc0fe3b0acc5d09981f3f route=direct fetch=reused
ITEM COV-bn google/fleurs CC-BY-4.0 audio_s=27.640 sha256=9f4919cc4849bd15a598459e8ae103dcc1d0429dc58ea1752453619236d688b2 route=direct fetch=reused
ITEM COV-bs google/fleurs CC-BY-4.0 audio_s=33.520 sha256=94e5924ba7fbe0a3c1136b796260e770546c631d376ebad2c062fa411237f11d route=direct fetch=reused
ITEM COV-ca google/fleurs CC-BY-4.0 audio_s=30.760 sha256=7006cf20a21b2892b6fb8c8bc50ff918ae03394a4f85aa707f3cafe61d55031f route=direct fetch=reused
ITEM COV-ckb google/fleurs CC-BY-4.0 audio_s=23.080 sha256=ec33d0867663c79ff18646d2fb0d74e4ae9a24b86b163e956a72be071b1cbb9c route=direct fetch=reused
ITEM COV-zh google/fleurs CC-BY-4.0 audio_s=19.660 sha256=d7cc3d96866c471905b2f8742589c37ef9e799905cafaf35e4ec83d1a621ba49 route=direct fetch=reused
ITEM COV-cs google/fleurs CC-BY-4.0 audio_s=31.060 sha256=2f961b24e81d98c7eee6ce021c54792528c433155feeec2baab36683d9650d1c route=direct fetch=reused
ITEM COV-cy google/fleurs CC-BY-4.0 audio_s=23.440 sha256=5a87581605bc0fea2cb7826ad95d76ac0e4b9cde3fbede876bca06c3fc441798 route=direct fetch=reused
ITEM COV-da google/fleurs CC-BY-4.0 audio_s=24.340 sha256=b7ef2d7cf70b0ec4ef215363c4cbddb8eaacb867afa804d4a85cce45af5bb80a route=direct fetch=reused
ITEM COV-de google/fleurs CC-BY-4.0 audio_s=30.100 sha256=0a9bb8d1743255ad9610b7b8ad3da308a49b944737e4ae062032793746abf989 route=direct fetch=reused
ITEM COV-el google/fleurs CC-BY-4.0 audio_s=24.820 sha256=57d22d04648952781d10d3c95fd35dc9cfa65363c4a931495ee920f2b31e7775 route=direct fetch=reused
ITEM COV-en google/fleurs CC-BY-4.0 audio_s=20.320 sha256=cafecabae0ad9cb2af41565a8857f4ff6e26e7ab9990f35c1a3abdff102725bc route=direct fetch=reused
ITEM COV-es google/fleurs CC-BY-4.0 audio_s=35.200 sha256=925011e82b8bc603c67d0841556b210507e215290ced78138b242ec8d2ea03da route=direct fetch=reused
ITEM COV-et google/fleurs CC-BY-4.0 audio_s=27.040 sha256=e1692c6fee35ec72ccbad756437d372590772e59225add4630ad54401a5b1e9a route=direct fetch=reused
ITEM COV-fa google/fleurs CC-BY-4.0 audio_s=29.200 sha256=4b9c8162fde1adb90754b910802fd795dd3270bec39248971a8d463959cd062d route=direct fetch=reused
ITEM COV-fi google/fleurs CC-BY-4.0 audio_s=34.840 sha256=703d36fdb78c3704dfab94fe93de01c7db82f9d6be5df9b2900693f0b2415eb8 route=direct fetch=reused
ITEM COV-tl google/fleurs CC-BY-4.0 audio_s=37.720 sha256=b4381012bfb802661c545045696f0e06dbe0b20b0f05cd2e89e872c29b0f852b route=direct fetch=reused
ITEM COV-fr google/fleurs CC-BY-4.0 audio_s=34.600 sha256=4c27c12c2a871762db992868a37e98922e749dc4810b6504d3f912332935f0f2 route=direct fetch=reused
ITEM COV-gl google/fleurs CC-BY-4.0 audio_s=24.520 sha256=b4fdf360fc33a43c318855150fd95593d0641bbf1bf000b9ecee930217bea9b5 route=direct fetch=reused
ITEM COV-gu google/fleurs CC-BY-4.0 audio_s=20.560 sha256=bf0ac0eaf6984b8f99179bc09a686df6a3d03dbc666784624c36bc0078f7da72 route=direct fetch=reused
ITEM COV-ha google/fleurs CC-BY-4.0 audio_s=34.660 sha256=0ed17e8498efc1abc7fc1fc86f8a2ecd2dc6f19e3dd3283983a667466f92dd5f route=direct fetch=reused
ITEM COV-he google/fleurs CC-BY-4.0 audio_s=22.900 sha256=07131fed57fa7544652e594ba7159d43e26854454728211cbd0ead1d298e3dfc route=direct fetch=reused
ITEM COV-hi google/fleurs CC-BY-4.0 audio_s=23.920 sha256=1b720458200f163a1609b6740f1065c433089a5e364f19b65a0ff871edc98d14 route=direct fetch=reused
ITEM COV-hr google/fleurs CC-BY-4.0 audio_s=20.980 sha256=3799b1dfa0e060eeffdefe1c9eace5bd1b62c6389f7f7c94b3774fa0fa017cdf route=direct fetch=reused
ITEM COV-hu google/fleurs CC-BY-4.0 audio_s=25.180 sha256=5f9cc322556c6d52c16f128f2f658454c32cc9c7900fb8ef4ae4d1ee66af3d32 route=direct fetch=reused
ITEM COV-hy google/fleurs CC-BY-4.0 audio_s=17.560 sha256=3aab85d5e3ebbf0da81ce7ee176ae04d859ec70c44bde78be1c47ace19826480 route=direct fetch=reused
ITEM COV-id google/fleurs CC-BY-4.0 audio_s=17.260 sha256=a0e993cf9136f1bdde459099dfca614b50d0b6cf7fde227c1e2f4a31aa2c7543 route=direct fetch=reused
ITEM COV-is google/fleurs CC-BY-4.0 audio_s=24.880 sha256=95704e892d3fd97c7e594d5f31365289999b889330c4d16b8134651ead0e4942 route=direct fetch=reused
ITEM COV-it google/fleurs CC-BY-4.0 audio_s=28.600 sha256=feea21760c826f3d5338390d56df5fc66f4cab68c2b65b27563e9bdaec801359 route=direct fetch=reused
ITEM COV-ja google/fleurs CC-BY-4.0 audio_s=25.660 sha256=6e68789c1a1dac4d39efa3b4d19f3c5a4856d98305128d159078ae2ae1db3219 route=direct fetch=reused
ITEM COV-ka google/fleurs CC-BY-4.0 audio_s=28.360 sha256=fabc33ac8d6b1606f0effb3394f30051696a5e9cea93c1c21f65297ab8652267 route=direct fetch=reused
ITEM COV-kk google/fleurs CC-BY-4.0 audio_s=40.240 sha256=0c6cba1b38ac7e8eb8058c7c2c20114bf6f38b51c18eef09984dc7ebc326d49f route=direct fetch=reused
ITEM COV-kn google/fleurs CC-BY-4.0 audio_s=21.640 sha256=bdf548a9f1c2569c915a6b136ec38d4d4451b6b62da116e43b51181aa37127e1 route=direct fetch=reused
ITEM COV-ko google/fleurs CC-BY-4.0 audio_s=24.280 sha256=09a8397e58a8e946946c0bc11f731bc0741f60a3b6095b5e5d4f14c26a3510fb route=direct fetch=reused
ITEM COV-ky google/fleurs CC-BY-4.0 audio_s=21.160 sha256=fb78e52b8e4d8805c184039c310a82cb47fc75e53d8d37977f9d0ebd4a3c19cb route=direct fetch=reused
ITEM COV-lg google/fleurs CC-BY-4.0 audio_s=40.000 sha256=a7572343dff5fbb2f079769f9112ec423a4df281c9dcea14841ad9927bd0444b route=direct fetch=reused
ITEM COV-lt google/fleurs CC-BY-4.0 audio_s=15.400 sha256=e5fcd99960fc5e1ea43024274e61e6671137004a35efc40f221a7d3184b0efc2 route=direct fetch=reused
ITEM COV-luo google/fleurs CC-BY-4.0 audio_s=21.760 sha256=c6715054475671fbce63117985a6f5c28ffa66c50a438012993bdb125ab34d8d route=direct fetch=reused
ITEM COV-lv google/fleurs CC-BY-4.0 audio_s=25.120 sha256=77aa088e219c84668583c8ad7f9c03f588d2bc81e1979d271e88d3aefe3d0ff1 route=direct fetch=reused
ITEM COV-mk google/fleurs CC-BY-4.0 audio_s=19.060 sha256=03a791760ffb3b962d24b915cf06abd44ae1fe3d6c5174bd53a8ae2710117c61 route=direct fetch=reused
ITEM COV-ml google/fleurs CC-BY-4.0 audio_s=35.980 sha256=8c19486e460882ed5e6ee1bf7b005d0f59df1058ff14fde81a84ba991cce9658 route=direct fetch=reused
ITEM COV-mn google/fleurs CC-BY-4.0 audio_s=22.660 sha256=eaff1c242aa739dd25821b73858e6aa8f41a17acfe493b9c3436ff9dc5ecb6dd route=direct fetch=reused
ITEM COV-mr google/fleurs CC-BY-4.0 audio_s=16.360 sha256=ad7b2370f901e352a6f0d2dec3eb03880ef37ff92c46725d824aed64a63b2cc3 route=direct fetch=reused
ITEM COV-ms google/fleurs CC-BY-4.0 audio_s=17.500 sha256=8cfebe228213b5bd3fc4a3dd6daa372b6c34a4a6d38f31988fa1833a688646c4 route=direct fetch=reused
ITEM COV-no google/fleurs CC-BY-4.0 audio_s=27.400 sha256=621d61757a55361637e57f5149a36c43b153b456d50f7bbb4101146bf84a283d route=direct fetch=reused
ITEM COV-ne google/fleurs CC-BY-4.0 audio_s=26.920 sha256=11256558273e3b653fecf1a57a8d8b6ac06d128f485276042add7fd6b7f5fb21 route=direct fetch=reused
ITEM COV-nl google/fleurs CC-BY-4.0 audio_s=11.860 sha256=9d2e6c92edfe7989ccd22243bac3e12bd5c5bda6e4f685538b6086f0f5d1f28d route=direct fetch=reused
ITEM COV-or google/fleurs CC-BY-4.0 audio_s=25.060 sha256=700fb2b5a1c9a514e26deb42f01961b0e85efd6e1b02fd65907e47981d75a245 route=direct fetch=reused
ITEM COV-pa google/fleurs CC-BY-4.0 audio_s=18.460 sha256=d010f4a50af5e94b3c7c80ee2a8918fc73452fdbb19eb1f669cde914313aa241 route=direct fetch=reused
ITEM COV-pl google/fleurs CC-BY-4.0 audio_s=20.800 sha256=1a7079bb54fc3cb3af92ba029520d27df87384cffef7c9d827e95134290b49c7 route=direct fetch=reused
ITEM COV-ps google/fleurs CC-BY-4.0 audio_s=22.000 sha256=fd1ebae55679228ee65ac497ebaa09cb7bd9edaf09147a0a2340d781b284241e route=direct fetch=reused
ITEM COV-pt google/fleurs CC-BY-4.0 audio_s=32.380 sha256=0fc023146a53b18f7e2315f6cbb9861a2355ee6a0f168514497d048aaa78a7e3 route=direct fetch=reused
ITEM COV-ro google/fleurs CC-BY-4.0 audio_s=20.860 sha256=247debd587fb8e6696cb28c1e1701b8bba4046563d849e5494ce9a832cd187c3 route=direct fetch=reused
ITEM COV-ru google/fleurs CC-BY-4.0 audio_s=29.440 sha256=ac4dc700bc69fc6ee891fc51229a30e32024025efc4a595102d359eb3f88371f route=direct fetch=reused
ITEM COV-sd google/fleurs CC-BY-4.0 audio_s=22.000 sha256=26e7398611e297bca30cf8bcf0255616c924d0c9165e8654adc15bb2f193ba25 route=direct fetch=reused
ITEM COV-sk google/fleurs CC-BY-4.0 audio_s=27.580 sha256=e77258e872c0dccaa49efb5ec568d2d07be2667a6c2191b2f0a11f75777ecb1c route=direct fetch=reused
ITEM COV-sl google/fleurs CC-BY-4.0 audio_s=17.260 sha256=9d07798a73a122b592c4141b46fb005ae4142c4a0a516f53c3efa15e64142358 route=direct fetch=reused
ITEM COV-sr google/fleurs CC-BY-4.0 audio_s=25.700 sha256=b14b1a13bab44b7823c6bbb9513fbabc56e854c22e68dbd4e68db8c7d11b5344 route=direct fetch=reused
ITEM COV-sv google/fleurs CC-BY-4.0 audio_s=19.540 sha256=25ced90508a7b1acb2032e194e5e7214dba04b06c6124ccf2b16de183fcfa66e route=direct fetch=reused
ITEM COV-sw google/fleurs CC-BY-4.0 audio_s=31.960 sha256=119a40949c78049df0da9857d9ef20b924d31c54d24e0311f95306fd28733c7e route=direct fetch=reused
ITEM COV-ta google/fleurs CC-BY-4.0 audio_s=15.760 sha256=1c3704aee287958dfd97b27c524d015bfc003b708ef621eeabeb576d618ad9b2 route=direct fetch=reused
ITEM COV-te google/fleurs CC-BY-4.0 audio_s=16.000 sha256=b7a22d41f989808b11d3983269f865201629b0abbc275dad26ac2cb74e92e8b8 route=direct fetch=reused
ITEM COV-th google/fleurs CC-BY-4.0 audio_s=17.020 sha256=403411d0b0e152086074e3448680ebdfb66aade7ee5999c82c53a59fbf18a319 route=direct fetch=reused
ITEM COV-tr google/fleurs CC-BY-4.0 audio_s=27.520 sha256=8340aa0501a557506f82d6f5376a205033e4e3ddc46d3d601ff3d8793a22f165 route=direct fetch=reused
ITEM COV-uk google/fleurs CC-BY-4.0 audio_s=15.460 sha256=35b1a1169a49878ef1b77f1067e9d127d251971258e1c34352babe1bd26d6881 route=direct fetch=reused
ITEM COV-ur google/fleurs CC-BY-4.0 audio_s=19.480 sha256=53ff02798dc224753006bd3a52e525b85369295019832bbfe262c5afe1028a1a route=direct fetch=reused
ITEM COV-uz google/fleurs CC-BY-4.0 audio_s=21.280 sha256=ac84bc76756f811f75166babdd4f939dbfa418d8c316097ca8ae9fdf22dc2021 route=direct fetch=reused
ITEM COV-vi google/fleurs CC-BY-4.0 audio_s=19.600 sha256=d70387c8c370d5c28855bf7bfc823bb46e82f00493700bbf0616ce91640bd89a route=direct fetch=reused
ITEM COV-xh google/fleurs CC-BY-4.0 audio_s=36.580 sha256=488c4a5b18e99a73d14661afe2f36f3387265cbe4c375fe777b50c70c5215ae9 route=direct fetch=reused
ITEM COV-yo google/fleurs CC-BY-4.0 audio_s=36.700 sha256=8722ff9e2bca4d73b2ea2913160d3322f5671e23618b33c6f766637b7422b63e route=direct fetch=reused
ITEM COV-zh-HK google/fleurs CC-BY-4.0 audio_s=21.460 sha256=b4f6f92aabb31399725340c3276ca25e5dc5cfc2ebc197600566cd9b75b4725a route=direct fetch=reused
ITEM COV-zu google/fleurs CC-BY-4.0 audio_s=22.180 sha256=1a56cb11089c33210309f97063f237d0dc6e88fd4b2ef93156e8bdd675743de3 route=direct fetch=reused
ITEM COV-brx sarvamai/indic-diarbench CC-BY-4.0 audio_s=47.874 sha256=9a1170cf113f6db52604785d44dbe6a353854cc2e7dd08f7115254523d713307 route=direct fetch=reused
ITEM COV-ks sarvamai/indic-diarbench CC-BY-4.0 audio_s=179.328 sha256=81d7406a6309afdd49db6123c869c792bc4182e7d79fc40001d011f844bd710b route=direct fetch=reused
ITEM COV-kok sarvamai/indic-diarbench CC-BY-4.0 audio_s=55.810 sha256=288802a374eb60295c879798e365305d02eda91a37bb24ebdcd7508698ac9e23 route=direct fetch=reused
ITEM COV-sat sarvamai/indic-diarbench CC-BY-4.0 audio_s=112.866 sha256=636b852744e667ba2d206ab9f0a1c9e488a656a92284143c2672985db9653c58 route=direct fetch=reused
REFS-LOCK verified 89
FETCH-SUMMARY items=90 clips=7 coverage=82 untested=19 downloaded_mb=0 ami_fallback=0
```
exit=0

### references frozen before any candidate request (D-08)
- utc: 2026-12-01T22:46:23Z
- git: 3b6ebbd-dirty

$ bash -c cd "$1" && shasum -a 256 -c refs.lock _ ~/HoloGolden

```text
coverage/COV-af.txt: OK
coverage/COV-am.txt: OK
coverage/COV-ar.txt: OK
coverage/COV-as.txt: OK
coverage/COV-az.txt: OK
coverage/COV-be.txt: OK
coverage/COV-bg.txt: OK
coverage/COV-bn.txt: OK
coverage/COV-brx.txt: OK
coverage/COV-bs.txt: OK
coverage/COV-ca.txt: OK
coverage/COV-ckb.txt: OK
coverage/COV-cs.txt: OK
coverage/COV-cy.txt: OK
coverage/COV-da.txt: OK
coverage/COV-de.txt: OK
coverage/COV-el.txt: OK
coverage/COV-en.txt: OK
coverage/COV-es.txt: OK
coverage/COV-et.txt: OK
coverage/COV-fa.txt: OK
coverage/COV-fi.txt: OK
coverage/COV-fr.txt: OK
coverage/COV-gl.txt: OK
coverage/COV-gu.txt: OK
coverage/COV-ha.txt: OK
coverage/COV-he.txt: OK
coverage/COV-hi.txt: OK
coverage/COV-hr.txt: OK
coverage/COV-hu.txt: OK
coverage/COV-hy.txt: OK
coverage/COV-id.txt: OK
coverage/COV-is.txt: OK
coverage/COV-it.txt: OK
coverage/COV-ja.txt: OK
coverage/COV-ka.txt: OK
coverage/COV-kk.txt: OK
coverage/COV-kn.txt: OK
coverage/COV-ko.txt: OK
coverage/COV-kok.txt: OK
coverage/COV-ks.txt: OK
coverage/COV-ky.txt: OK
coverage/COV-lg.txt: OK
coverage/COV-lt.txt: OK
coverage/COV-luo.txt: OK
coverage/COV-lv.txt: OK
coverage/COV-mk.txt: OK
coverage/COV-ml.txt: OK
coverage/COV-mn.txt: OK
coverage/COV-mr.txt: OK
coverage/COV-ms.txt: OK
coverage/COV-ne.txt: OK
coverage/COV-nl.txt: OK
coverage/COV-no.txt: OK
coverage/COV-or.txt: OK
coverage/COV-pa.txt: OK
coverage/COV-pl.txt: OK
coverage/COV-ps.txt: OK
coverage/COV-pt.txt: OK
coverage/COV-ro.txt: OK
coverage/COV-ru.txt: OK
coverage/COV-sat.txt: OK
coverage/COV-sd.txt: OK
coverage/COV-sk.txt: OK
coverage/COV-sl.txt: OK
coverage/COV-sr.txt: OK
coverage/COV-sv.txt: OK
coverage/COV-sw.txt: OK
coverage/COV-ta.txt: OK
coverage/COV-te.txt: OK
coverage/COV-th.txt: OK
coverage/COV-tl.txt: OK
coverage/COV-tr.txt: OK
coverage/COV-uk.txt: OK
coverage/COV-ur.txt: OK
coverage/COV-uz.txt: OK
coverage/COV-vi.txt: OK
coverage/COV-xh.txt: OK
coverage/COV-yo.txt: OK
coverage/COV-zh-HK.txt: OK
coverage/COV-zh.txt: OK
coverage/COV-zu.txt: OK
refs/EN-1.txt: OK
refs/EN-2.txt: OK
refs/HE-5.txt: OK
refs/HI-1.txt: OK
refs/HI-2.txt: OK
refs/HI-3.txt: OK
refs/HI-4.txt: OK
```
exit=0

### golden dir and long file ready
- utc: 2026-12-01T22:46:23Z
- git: 3b6ebbd-dirty

$ scripts/operator-preflight.sh --only golden,long

```text
READY golden 7 clips (en 2, hi|hinglish 5), each 240-360 s; DECISION-STRENGTH FULL
READY long LONG: 3600.519813 s (>= 3540 s)
```
exit=0

### Task 2 key precondition (operator Keychain entries; values never read)
- utc: 2026-12-01T22:46:23Z
- git: 3b6ebbd-dirty

$ scripts/operator-preflight.sh --only deepgram-key,anthropic-key

```text
MISSING deepgram-key run: security add-generic-password -s holo-deepgram -a "$USER" -w   (type the key at its prompt)
MISSING anthropic-key run: security add-generic-password -s holo-anthropic -a "$USER" -w   (type the key at its prompt)
```
exit=1

### Deepgram candidate matrix C1-C4 on the 7 decision clips (D-09, D-10, D-11, D-33; C5 skipped: no keyterms.txt)
- utc: 2026-12-02T06:30:53Z
- git: 32fc3d3

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py transcribe --golden ~/MarkoraGolden --configs C1,C2,C3,C4

```text
REFS-LOCK verified 89
OK HI-1 C1 audio_s=300.2 wall_s=10.1 list_usd=0.0260
OK HI-2 C1 audio_s=300.1 wall_s=11.8 list_usd=0.0260
OK HI-3 C1 audio_s=300.5 wall_s=8.5 list_usd=0.0260
OK HI-4 C1 audio_s=278.0 wall_s=7.5 list_usd=0.0241
OK EN-1 C1 audio_s=300.0 wall_s=7.6 list_usd=0.0260
OK EN-2 C1 audio_s=300.0 wall_s=7.2 list_usd=0.0260
OK HE-5 C1 audio_s=298.2 wall_s=5.8 list_usd=0.0258
OK HI-1 C2 audio_s=300.2 wall_s=6.2 list_usd=0.0260
OK HI-2 C2 audio_s=300.1 wall_s=11.0 list_usd=0.0260
OK HI-3 C2 audio_s=300.5 wall_s=8.9 list_usd=0.0260
OK HI-4 C2 audio_s=278.0 wall_s=11.4 list_usd=0.0241
OK EN-1 C2 audio_s=300.0 wall_s=7.5 list_usd=0.0260
OK EN-2 C2 audio_s=300.0 wall_s=6.7 list_usd=0.0260
OK HE-5 C2 audio_s=298.2 wall_s=14.6 list_usd=0.0258
OK HI-1 C3 audio_s=300.2 wall_s=5.9 list_usd=0.0260
OK HI-2 C3 audio_s=300.1 wall_s=8.7 list_usd=0.0260
OK HI-3 C3 audio_s=300.5 wall_s=15.5 list_usd=0.0260
OK HI-4 C3 audio_s=278.0 wall_s=7.8 list_usd=0.0241
OK EN-1 C3 audio_s=300.0 wall_s=8.7 list_usd=0.0260
OK EN-2 C3 audio_s=300.0 wall_s=11.5 list_usd=0.0260
OK HE-5 C3 audio_s=298.2 wall_s=4.5 list_usd=0.0258
OK HI-1 C4 audio_s=300.2 wall_s=6.3 list_usd=0.0260
OK HI-2 C4 audio_s=300.1 wall_s=8.0 list_usd=0.0260
OK HI-3 C4 audio_s=300.5 wall_s=6.4 list_usd=0.0260
OK HI-4 C4 audio_s=278.0 wall_s=5.6 list_usd=0.0241
OK EN-1 C4 audio_s=300.0 wall_s=10.1 list_usd=0.0260
OK EN-2 C4 audio_s=300.0 wall_s=22.1 list_usd=0.0260
OK HE-5 C4 audio_s=298.2 wall_s=6.1 list_usd=0.0258
```
exit=0

### Coverage pass L and M over the FLEURS and DiarBench coverage items (D-34, informational only)
- utc: 2026-12-02T06:39:37Z
- git: 32fc3d3-dirty

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py transcribe --golden ~/MarkoraGolden --configs L,M

```text
REFS-LOCK verified 89
OK COV-af L audio_s=27.9 wall_s=3.4 list_usd=0.0024
OK COV-am L audio_s=28.2 wall_s=14.1 list_usd=0.0024
OK COV-ar L audio_s=23.3 wall_s=2.9 list_usd=0.0020
OK COV-as L audio_s=22.0 wall_s=3.2 list_usd=0.0019
OK COV-az L audio_s=29.4 wall_s=5.6 list_usd=0.0026
OK COV-be L audio_s=36.0 wall_s=7.2 list_usd=0.0031
OK COV-bg L audio_s=23.8 wall_s=3.7 list_usd=0.0021
OK COV-bn L audio_s=27.6 wall_s=4.4 list_usd=0.0024
OK COV-bs L audio_s=33.5 wall_s=4.9 list_usd=0.0029
OK COV-ca L audio_s=30.8 wall_s=4.5 list_usd=0.0027
OK COV-ckb L audio_s=23.1 wall_s=2.9 list_usd=0.0020
OK COV-zh L audio_s=19.7 wall_s=2.4 list_usd=0.0017
OK COV-cs L audio_s=31.1 wall_s=3.9 list_usd=0.0027
OK COV-cy L audio_s=23.4 wall_s=2.5 list_usd=0.0020
OK COV-da L audio_s=24.3 wall_s=2.3 list_usd=0.0021
OK COV-de L audio_s=30.1 wall_s=3.3 list_usd=0.0026
OK COV-el L audio_s=24.8 wall_s=3.4 list_usd=0.0022
OK COV-en L audio_s=20.3 wall_s=3.0 list_usd=0.0018
OK COV-es L audio_s=35.2 wall_s=3.7 list_usd=0.0031
OK COV-et L audio_s=27.0 wall_s=2.9 list_usd=0.0023
OK COV-fa L audio_s=29.2 wall_s=2.9 list_usd=0.0025
OK COV-fi L audio_s=34.8 wall_s=3.1 list_usd=0.0030
OK COV-tl L audio_s=37.7 wall_s=3.8 list_usd=0.0033
OK COV-fr L audio_s=34.6 wall_s=3.1 list_usd=0.0030
OK COV-gl L audio_s=24.5 wall_s=3.2 list_usd=0.0021
OK COV-gu L audio_s=20.6 wall_s=2.9 list_usd=0.0018
OK COV-ha L audio_s=34.7 wall_s=2.9 list_usd=0.0030
OK COV-he L audio_s=22.9 wall_s=2.8 list_usd=0.0020
OK COV-hi L audio_s=23.9 wall_s=3.3 list_usd=0.0021
OK COV-hr L audio_s=21.0 wall_s=7.4 list_usd=0.0018
OK COV-hu L audio_s=25.2 wall_s=4.9 list_usd=0.0022
OK COV-hy L audio_s=17.6 wall_s=3.0 list_usd=0.0015
OK COV-id L audio_s=17.3 wall_s=2.3 list_usd=0.0015
OK COV-is L audio_s=24.9 wall_s=2.6 list_usd=0.0022
OK COV-it L audio_s=28.6 wall_s=4.7 list_usd=0.0025
OK COV-ja L audio_s=25.7 wall_s=2.6 list_usd=0.0022
OK COV-ka L audio_s=28.4 wall_s=3.4 list_usd=0.0025
OK COV-kk L audio_s=40.2 wall_s=3.5 list_usd=0.0035
OK COV-kn L audio_s=21.6 wall_s=2.9 list_usd=0.0019
OK COV-ko L audio_s=24.3 wall_s=2.9 list_usd=0.0021
OK COV-ky L audio_s=21.2 wall_s=2.8 list_usd=0.0018
OK COV-lg L audio_s=40.0 wall_s=4.1 list_usd=0.0035
OK COV-lt L audio_s=15.4 wall_s=2.6 list_usd=0.0013
OK COV-luo L audio_s=21.8 wall_s=2.8 list_usd=0.0019
OK COV-lv L audio_s=25.1 wall_s=2.8 list_usd=0.0022
OK COV-mk L audio_s=19.1 wall_s=4.5 list_usd=0.0017
OK COV-ml L audio_s=36.0 wall_s=3.6 list_usd=0.0031
OK COV-mn L audio_s=22.7 wall_s=3.3 list_usd=0.0020
OK COV-mr L audio_s=16.4 wall_s=2.9 list_usd=0.0014
OK COV-ms L audio_s=17.5 wall_s=2.6 list_usd=0.0015
OK COV-no L audio_s=27.4 wall_s=3.2 list_usd=0.0024
OK COV-ne L audio_s=26.9 wall_s=4.5 list_usd=0.0023
OK COV-nl L audio_s=11.9 wall_s=2.5 list_usd=0.0010
OK COV-or L audio_s=25.1 wall_s=3.7 list_usd=0.0022
OK COV-pa L audio_s=18.5 wall_s=5.1 list_usd=0.0016
OK COV-pl L audio_s=20.8 wall_s=15.3 list_usd=0.0018
OK COV-ps L audio_s=22.0 wall_s=2.3 list_usd=0.0019
OK COV-pt L audio_s=32.4 wall_s=2.8 list_usd=0.0028
OK COV-ro L audio_s=20.9 wall_s=2.6 list_usd=0.0018
OK COV-ru L audio_s=29.4 wall_s=2.6 list_usd=0.0026
OK COV-sd L audio_s=22.0 wall_s=3.7 list_usd=0.0019
OK COV-sk L audio_s=27.6 wall_s=2.8 list_usd=0.0024
OK COV-sl L audio_s=17.3 wall_s=2.5 list_usd=0.0015
OK COV-sr L audio_s=25.7 wall_s=2.9 list_usd=0.0022
OK COV-sv L audio_s=19.5 wall_s=2.8 list_usd=0.0017
OK COV-sw L audio_s=32.0 wall_s=3.0 list_usd=0.0028
OK COV-ta L audio_s=15.8 wall_s=2.6 list_usd=0.0014
OK COV-te L audio_s=16.0 wall_s=2.6 list_usd=0.0014
OK COV-th L audio_s=17.0 wall_s=3.2 list_usd=0.0015
OK COV-tr L audio_s=27.5 wall_s=2.4 list_usd=0.0024
OK COV-uk L audio_s=15.5 wall_s=4.1 list_usd=0.0013
OK COV-ur L audio_s=19.5 wall_s=8.0 list_usd=0.0017
OK COV-uz L audio_s=21.3 wall_s=7.7 list_usd=0.0018
OK COV-vi L audio_s=19.6 wall_s=2.3 list_usd=0.0017
REFUSED COV-xh L HTTP 400 (recorded as a coverage result)
OK COV-yo L audio_s=36.7 wall_s=3.8 list_usd=0.0032
OK COV-zh-HK L audio_s=21.5 wall_s=3.1 list_usd=0.0019
OK COV-zu L audio_s=22.2 wall_s=2.9 list_usd=0.0019
OK COV-brx L audio_s=47.9 wall_s=3.7 list_usd=0.0041
OK COV-ks L audio_s=179.3 wall_s=5.4 list_usd=0.0155
OK COV-kok L audio_s=55.8 wall_s=4.2 list_usd=0.0048
OK COV-sat L audio_s=112.9 wall_s=5.5 list_usd=0.0098
OK COV-af M audio_s=27.9 wall_s=3.2 list_usd=0.0024
OK COV-ar M audio_s=23.3 wall_s=3.2 list_usd=0.0020
OK COV-be M audio_s=36.0 wall_s=4.9 list_usd=0.0031
OK COV-bg M audio_s=23.8 wall_s=3.2 list_usd=0.0021
OK COV-bn M audio_s=27.6 wall_s=3.1 list_usd=0.0024
OK COV-bs M audio_s=33.5 wall_s=3.2 list_usd=0.0029
OK COV-ca M audio_s=30.8 wall_s=3.0 list_usd=0.0027
OK COV-zh M audio_s=19.7 wall_s=5.4 list_usd=0.0017
OK COV-cs M audio_s=31.1 wall_s=3.0 list_usd=0.0027
OK COV-da M audio_s=24.3 wall_s=4.0 list_usd=0.0021
OK COV-de M audio_s=30.1 wall_s=2.9 list_usd=0.0026
OK COV-el M audio_s=24.8 wall_s=3.1 list_usd=0.0022
OK COV-en M audio_s=20.3 wall_s=2.7 list_usd=0.0018
OK COV-es M audio_s=35.2 wall_s=3.3 list_usd=0.0031
OK COV-et M audio_s=27.0 wall_s=3.1 list_usd=0.0023
OK COV-fa M audio_s=29.2 wall_s=3.1 list_usd=0.0025
OK COV-fi M audio_s=34.8 wall_s=2.9 list_usd=0.0030
OK COV-tl M audio_s=37.7 wall_s=3.3 list_usd=0.0033
OK COV-fr M audio_s=34.6 wall_s=3.3 list_usd=0.0030
OK COV-gl M audio_s=24.5 wall_s=3.2 list_usd=0.0021
OK COV-gu M audio_s=20.6 wall_s=3.1 list_usd=0.0018
OK COV-he M audio_s=22.9 wall_s=3.5 list_usd=0.0020
OK COV-hi M audio_s=23.9 wall_s=7.3 list_usd=0.0021
OK COV-hr M audio_s=21.0 wall_s=2.9 list_usd=0.0018
OK COV-hu M audio_s=25.2 wall_s=2.8 list_usd=0.0022
OK COV-id M audio_s=17.3 wall_s=2.2 list_usd=0.0015
OK COV-it M audio_s=28.6 wall_s=3.1 list_usd=0.0025
OK COV-ja M audio_s=25.7 wall_s=3.1 list_usd=0.0022
OK COV-kn M audio_s=21.6 wall_s=2.8 list_usd=0.0019
OK COV-ko M audio_s=24.3 wall_s=2.9 list_usd=0.0021
OK COV-lt M audio_s=15.4 wall_s=4.1 list_usd=0.0013
OK COV-lv M audio_s=25.1 wall_s=4.1 list_usd=0.0022
OK COV-mk M audio_s=19.1 wall_s=2.6 list_usd=0.0017
OK COV-mr M audio_s=16.4 wall_s=3.0 list_usd=0.0014
OK COV-ms M audio_s=17.5 wall_s=2.5 list_usd=0.0015
OK COV-no M audio_s=27.4 wall_s=3.4 list_usd=0.0024
OK COV-nl M audio_s=11.9 wall_s=2.5 list_usd=0.0010
OK COV-pl M audio_s=20.8 wall_s=3.0 list_usd=0.0018
OK COV-pt M audio_s=32.4 wall_s=3.4 list_usd=0.0028
OK COV-ro M audio_s=20.9 wall_s=2.8 list_usd=0.0018
OK COV-ru M audio_s=29.4 wall_s=3.1 list_usd=0.0026
OK COV-sk M audio_s=27.6 wall_s=3.2 list_usd=0.0024
OK COV-sl M audio_s=17.3 wall_s=2.4 list_usd=0.0015
OK COV-sr M audio_s=25.7 wall_s=2.3 list_usd=0.0022
OK COV-sv M audio_s=19.5 wall_s=3.6 list_usd=0.0017
OK COV-ta M audio_s=15.8 wall_s=2.5 list_usd=0.0014
OK COV-te M audio_s=16.0 wall_s=7.9 list_usd=0.0014
OK COV-th M audio_s=17.0 wall_s=3.0 list_usd=0.0015
OK COV-tr M audio_s=27.5 wall_s=17.1 list_usd=0.0024
OK COV-uk M audio_s=15.5 wall_s=3.5 list_usd=0.0013
OK COV-vi M audio_s=19.6 wall_s=7.7 list_usd=0.0017
OK COV-xh M audio_s=36.6 wall_s=3.9 list_usd=0.0032
OK COV-zh-HK M audio_s=21.5 wall_s=2.9 list_usd=0.0019
OK COV-zu M audio_s=22.2 wall_s=3.3 list_usd=0.0019
```
exit=0

### Score after the matrix and coverage pass: ranking for the long-file configs (D-11, D-12)
- utc: 2026-12-02T06:39:43Z
- git: 32fc3d3-dirty

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden

```text
BASIS: public-set

| clip | class | config | WER_strict | WER_skel | CER_skel | SpkAcc | dSpk | Hc | Ec |
|---|---|---|---|---|---|---|---|---|---|
| EN-1 | en | C1 | 27.55 | 27.55 | 21.87 | 90.02 | 0 | n/a | 100.00 |
| EN-1 | en | C2 | 27.45 | 27.45 | 21.83 | 90.14 | 0 | n/a | 100.00 |
| EN-1 | en | C3 | 29.93 | 29.93 | 23.63 | 91.75 | 0 | n/a | 100.00 |
| EN-1 | en | C4 | 27.36 | 27.36 | 21.33 | 89.48 | 0 | n/a | 100.00 |
| EN-2 | en | C1 | 11.43 | 11.09 | 8.49 | 98.53 | 2 | n/a | 100.00 |
| EN-2 | en | C2 | 11.31 | 10.97 | 8.42 | 98.53 | 2 | n/a | 100.00 |
| EN-2 | en | C3 | 15.66 | 15.66 | 10.56 | 99.01 | 2 | n/a | 100.00 |
| EN-2 | en | C4 | 12.11 | 11.89 | 9.40 | 99.02 | 2 | n/a | 100.00 |
| HE-5 | hinglish | C1 | 39.24 | 38.34 | 24.54 | 100.00 | 0 | 99.58 | 100.00 |
| HE-5 | hinglish | C2 | 39.01 | 38.12 | 24.24 | 100.00 | 0 | 99.58 | 100.00 |
| HE-5 | hinglish | C3 | 51.12 | 47.09 | 26.34 | 100.00 | 0 | 99.57 | 87.38 |
| HE-5 | hinglish | C4 | 51.12 | 47.09 | 26.34 | 100.00 | 0 | 99.57 | 87.38 |
| HI-1 | hinglish | C1 | 22.24 | 19.08 | 10.16 | 89.73 | 0 | 99.04 | 96.70 |
| HI-1 | hinglish | C2 | 22.24 | 19.08 | 10.16 | 89.73 | 0 | 99.04 | 96.70 |
| HI-1 | hinglish | C3 | 21.02 | 17.55 | 9.09 | 89.67 | 0 | 99.73 | 96.74 |
| HI-1 | hinglish | C4 | 21.02 | 17.55 | 9.09 | 89.67 | 0 | 99.73 | 96.74 |
| HI-2 | hi | C1 | 50.81 | 45.31 | 21.18 | 95.19 | 0 | 100.00 | 93.33 |
| HI-2 | hi | C2 | 50.81 | 45.31 | 21.12 | 95.06 | 0 | 100.00 | 93.33 |
| HI-2 | hi | C3 | 51.69 | 47.18 | 24.06 | 95.35 | 0 | 100.00 | 94.12 |
| HI-2 | hi | C4 | 51.44 | 46.93 | 24.06 | 95.50 | 0 | 100.00 | 94.12 |
| HI-3 | hinglish | C1 | 29.13 | 28.40 | 20.42 | 57.07 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C2 | 28.85 | 28.13 | 20.15 | 57.63 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C3 | 24.62 | 23.62 | 15.73 | 58.48 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C4 | 24.53 | 23.53 | 15.70 | 58.36 | 1 | 100.00 | 100.00 |
| HI-4 | hinglish | C1 | 34.40 | 31.86 | 22.16 | 83.68 | 0 | 100.00 | 99.29 |
| HI-4 | hinglish | C2 | 34.40 | 31.86 | 22.16 | 83.68 | 0 | 100.00 | 99.29 |
| HI-4 | hinglish | C3 | 32.64 | 29.88 | 21.25 | 85.55 | 0 | 100.00 | 98.70 |
| HI-4 | hinglish | C4 | 32.97 | 30.21 | 21.43 | 85.66 | 0 | 100.00 | 98.69 |
| POOLED decision | - | C1 | 33.81 | 31.22 | 19.14 | 82.69 | 1 | 99.70 | 98.92 |
| POOLED decision | - | C2 | 33.72 | 31.12 | 19.02 | 82.79 | 1 | 99.70 | 98.93 |
| POOLED decision | - | C3 | 33.39 | 30.46 | 18.20 | 82.95 | 1 | 99.89 | 95.70 |
| POOLED decision | - | C4 | 33.39 | 30.46 | 18.23 | 82.96 | 1 | 99.89 | 95.69 |
| POOLED en | - | C1 | 20.22 | 20.06 | 15.69 | 94.14 | 2 | n/a | 100.00 |
| POOLED en | - | C2 | 20.11 | 19.96 | 15.64 | 94.20 | 2 | n/a | 100.00 |
| POOLED en | - | C3 | 23.44 | 23.44 | 17.59 | 95.32 | 2 | n/a | 100.00 |
| POOLED en | - | C4 | 20.43 | 20.32 | 15.82 | 94.05 | 2 | n/a | 100.00 |

DEFAULT-MODE: C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin
SCRIPT-POLICY: P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%)
ENGLISH-GUARD: PASS (C2 20.11% vs C4 20.43% + 2.00 pp, WER_strict pooled on en clips)
SPEAKER-GUARD: PASS (C2 86.30% vs best 86.67% - 3.00 pp)
DECISION-STRENGTH: FULL (7 clips)
PROCESSING-TIME: MEASUREMENT UNAVAILABLE — no long-file cache (run transcribe --long)
TOKENS-PER-HOUR: MEASUREMENT UNAVAILABLE — token caches for 2 long-file configs (run transcribe --long, then tokens)
COST-PER-AUDIO-HOUR C1: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C2: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C3: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C4: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR L: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR M: 0.3120 (list price, from the ledger)
LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE): 1.0361
COVERAGE (informational, never part of the decision, D-34)
COVERAGE af L WER 9.62 n=52
COVERAGE af M WER 9.62 n=52
COVERAGE am L WER 18.92 n=37
COVERAGE ar L WER 45.24 n=42
COVERAGE ar M WER 50.00 n=42
COVERAGE as L WER 21.28 n=47
COVERAGE az L WER 11.36 n=44
COVERAGE be L WER 16.33 n=49
COVERAGE be M WER 91.84 n=49
COVERAGE bg L WER 3.92 n=51
COVERAGE bg M WER 5.88 n=51
COVERAGE bn L WER 12.82 n=39
COVERAGE bn M WER 17.95 n=39
COVERAGE brx L WER 48.10 n=79
COVERAGE bs L WER 18.97 n=58
COVERAGE bs M WER 22.41 n=58
COVERAGE ca L WER 12.96 n=54
COVERAGE ca M WER 35.19 n=54
COVERAGE ckb L WER 65.85 n=41
COVERAGE cs L WER 9.09 n=44
COVERAGE cs M WER 6.82 n=44
COVERAGE cy L WER 26.67 n=45
COVERAGE da L WER 2.22 n=45
COVERAGE da M WER 11.11 n=45
COVERAGE de L WER 7.69 n=39
COVERAGE de M WER 10.26 n=39
COVERAGE el L WER 7.55 n=53
COVERAGE el M WER 9.43 n=53
COVERAGE en L WER 15.00 n=40
COVERAGE en M WER 15.00 n=40
COVERAGE es L WER 2.50 n=80
COVERAGE es M WER 2.50 n=80
COVERAGE et L WER 11.63 n=43
COVERAGE et M WER 11.63 n=43
COVERAGE fa L WER 11.63 n=43
COVERAGE fa M WER 13.95 n=43
COVERAGE fi L WER 2.86 n=35
COVERAGE fi M WER 5.71 n=35
COVERAGE fr L WER 1.32 n=76
COVERAGE fr M WER 2.63 n=76
COVERAGE gl L WER 20.34 n=59
COVERAGE gl M WER 15.25 n=59
COVERAGE gu L WER 20.00 n=45
COVERAGE gu M WER 17.78 n=45
COVERAGE ha L WER 29.79 n=47
COVERAGE he L WER 53.33 n=30
COVERAGE he M WER 53.33 n=30
COVERAGE hi L WER 7.81 n=64
COVERAGE hi M WER 12.50 n=64
COVERAGE hr L WER 5.13 n=39
COVERAGE hr M WER 5.13 n=39
COVERAGE hu L WER 14.29 n=42
COVERAGE hu M WER 14.29 n=42
COVERAGE hy L WER 16.67 n=30
COVERAGE id L WER 4.35 n=23
COVERAGE id M WER 0.00 n=23
COVERAGE is L WER 10.81 n=37
COVERAGE it L WER 0.00 n=52
COVERAGE it M WER 0.00 n=52
COVERAGE ja L CER 0.00 n=91
COVERAGE ja M CER 0.00 n=91
COVERAGE ka L WER 10.64 n=47
COVERAGE kk L WER 2.50 n=40
COVERAGE kn L WER 11.54 n=26
COVERAGE kn M WER 11.54 n=26
COVERAGE ko L WER 58.62 n=29
COVERAGE ko M WER 65.52 n=29
COVERAGE kok L WER 72.97 n=111
COVERAGE ks L WER 53.45 n=595
COVERAGE ky L WER 40.00 n=35
COVERAGE lg L WER 48.72 n=39
COVERAGE lt L WER 9.09 n=22
COVERAGE lt M WER 4.55 n=22
COVERAGE luo L WER 31.91 n=47
COVERAGE lv L WER 17.95 n=39
COVERAGE lv M WER 23.08 n=39
COVERAGE mk L WER 13.16 n=38
COVERAGE mk M WER 5.26 n=38
COVERAGE ml L WER 27.27 n=33
COVERAGE mn L WER 11.90 n=42
COVERAGE mr L WER 21.43 n=28
COVERAGE mr M WER 25.00 n=28
COVERAGE ms L WER 7.89 n=38
COVERAGE ms M WER 7.89 n=38
COVERAGE ne L WER 47.22 n=36
COVERAGE nl L WER 10.34 n=29
COVERAGE nl M WER 3.45 n=29
COVERAGE no L WER 5.36 n=56
COVERAGE no M WER 7.14 n=56
COVERAGE or L WER 43.59 n=39
COVERAGE pa L WER 34.15 n=41
COVERAGE pl L WER 5.41 n=37
COVERAGE pl M WER 5.41 n=37
COVERAGE ps L WER 40.48 n=42
COVERAGE pt L WER 10.17 n=59
COVERAGE pt M WER 11.86 n=59
COVERAGE ro L WER 12.50 n=40
COVERAGE ro M WER 5.00 n=40
COVERAGE ru L WER 0.00 n=35
COVERAGE ru M WER 0.00 n=35
COVERAGE sat L WER 29.34 n=392
COVERAGE sd L WER 59.52 n=42
COVERAGE sk L WER 2.17 n=46
COVERAGE sk M WER 0.00 n=46
COVERAGE sl L WER 13.51 n=37
COVERAGE sl M WER 18.92 n=37
COVERAGE sr L WER 58.97 n=39
COVERAGE sr M WER 66.67 n=39
COVERAGE sv L WER 15.15 n=33
COVERAGE sv M WER 18.18 n=33
COVERAGE sw L WER 5.26 n=38
COVERAGE ta L WER 27.27 n=22
COVERAGE ta M WER 54.55 n=22
COVERAGE te L WER 16.67 n=30
COVERAGE te M WER 16.67 n=30
COVERAGE th L CER 15.35 n=202
COVERAGE th M CER 13.86 n=202
COVERAGE tl L WER 6.00 n=50
COVERAGE tl M WER 8.00 n=50
COVERAGE tr L WER 5.88 n=34
COVERAGE tr M WER 5.88 n=34
COVERAGE uk L WER 0.00 n=24
COVERAGE uk M WER 0.00 n=24
COVERAGE ur L WER 26.56 n=64
COVERAGE uz L WER 25.00 n=24
COVERAGE vi L WER 5.13 n=39
COVERAGE vi M WER 7.69 n=39
COVERAGE xh L ERROR 400
COVERAGE xh M WER 50.00 n=36
COVERAGE yo L WER 56.14 n=57
COVERAGE zh L CER 0.00 n=44
COVERAGE zh M CER 13.64 n=44
COVERAGE zh-HK L CER 3.95 n=76
COVERAGE zh-HK M CER 1.32 n=76
COVERAGE zu L WER 33.33 n=18
COVERAGE zu M WER 72.22 n=18
COVERAGE-UNTESTED (19): ab ady ak sq eu dv mhr kbd kab kln rw kmr si nr dav tn ug ve fy — no free gold source
COMPLETE: no
```
exit=0

### Long file (3,600 s) on the top two configs: default C2 and C3 (D-13 processing time)
- utc: 2026-12-02T06:45:34Z
- git: 32fc3d3-dirty

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py transcribe --golden ~/MarkoraGolden --long --configs C2,C3

```text
REFS-LOCK verified 89
OK LONG C2 audio_s=3600.5 wall_s=287.4 list_usd=0.3120
OK LONG C3 audio_s=3600.5 wall_s=49.7 list_usd=0.3120
```
exit=0

### count_tokens on the long-file transcripts of C2 and C3 (D-13; free endpoint)
- utc: 2026-12-02T06:45:46Z
- git: 32fc3d3-dirty

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py tokens --golden ~/MarkoraGolden --configs C2,C3

```text
TOKENS claude-opus-5-5 S1 C2: 35324
TOKENS claude-opus-5-5 S1 C3: 35072
TOKENS claude-opus-5-5 S1 baseline: 24
TOKENS claude-opus-5-5 S2 C2: 50501
TOKENS claude-opus-5-5 S2 C3: 50393
TOKENS claude-opus-5-5 S2 baseline: 802
TOKENS claude-sonnet-5-5 S1 C2: 35324
TOKENS claude-sonnet-5-5 S1 C3: 35072
TOKENS claude-sonnet-5-5 S1 baseline: 24
TOKENS claude-sonnet-5-5 S2 C2: 50584
TOKENS claude-sonnet-5-5 S2 C3: 50476
TOKENS claude-sonnet-5-5 S2 baseline: 885
TOKENS claude-haiku-5-5 S1 C2: 35324
TOKENS claude-haiku-5-5 S1 C3: 35072
TOKENS claude-haiku-5-5 S1 baseline: 24
TOKENS claude-haiku-5-5 S2 C2: 50501
TOKENS claude-haiku-5-5 S2 C3: 50393
TOKENS claude-haiku-5-5 S2 baseline: 802
```
exit=0

### SC-2 command, verbatim (C-06): final offline score
- utc: 2026-12-02T06:45:51Z
- git: 32fc3d3-dirty

$ uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden

```text
[... 6 lines elided ...]
| EN-1 | en | C3 | 29.93 | 29.93 | 23.63 | 91.75 | 0 | n/a | 100.00 |
| EN-1 | en | C4 | 27.36 | 27.36 | 21.33 | 89.48 | 0 | n/a | 100.00 |
| EN-2 | en | C1 | 11.43 | 11.09 | 8.49 | 98.53 | 2 | n/a | 100.00 |
| EN-2 | en | C2 | 11.31 | 10.97 | 8.42 | 98.53 | 2 | n/a | 100.00 |
| EN-2 | en | C3 | 15.66 | 15.66 | 10.56 | 99.01 | 2 | n/a | 100.00 |
| EN-2 | en | C4 | 12.11 | 11.89 | 9.40 | 99.02 | 2 | n/a | 100.00 |
| HE-5 | hinglish | C1 | 39.24 | 38.34 | 24.54 | 100.00 | 0 | 99.58 | 100.00 |
| HE-5 | hinglish | C2 | 39.01 | 38.12 | 24.24 | 100.00 | 0 | 99.58 | 100.00 |
| HE-5 | hinglish | C3 | 51.12 | 47.09 | 26.34 | 100.00 | 0 | 99.57 | 87.38 |
| HE-5 | hinglish | C4 | 51.12 | 47.09 | 26.34 | 100.00 | 0 | 99.57 | 87.38 |
| HI-1 | hinglish | C1 | 22.24 | 19.08 | 10.16 | 89.73 | 0 | 99.04 | 96.70 |
| HI-1 | hinglish | C2 | 22.24 | 19.08 | 10.16 | 89.73 | 0 | 99.04 | 96.70 |
| HI-1 | hinglish | C3 | 21.02 | 17.55 | 9.09 | 89.67 | 0 | 99.73 | 96.74 |
| HI-1 | hinglish | C4 | 21.02 | 17.55 | 9.09 | 89.67 | 0 | 99.73 | 96.74 |
| HI-2 | hi | C1 | 50.81 | 45.31 | 21.18 | 95.19 | 0 | 100.00 | 93.33 |
| HI-2 | hi | C2 | 50.81 | 45.31 | 21.12 | 95.06 | 0 | 100.00 | 93.33 |
| HI-2 | hi | C3 | 51.69 | 47.18 | 24.06 | 95.35 | 0 | 100.00 | 94.12 |
| HI-2 | hi | C4 | 51.44 | 46.93 | 24.06 | 95.50 | 0 | 100.00 | 94.12 |
| HI-3 | hinglish | C1 | 29.13 | 28.40 | 20.42 | 57.07 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C2 | 28.85 | 28.13 | 20.15 | 57.63 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C3 | 24.62 | 23.62 | 15.73 | 58.48 | 1 | 100.00 | 100.00 |
| HI-3 | hinglish | C4 | 24.53 | 23.53 | 15.70 | 58.36 | 1 | 100.00 | 100.00 |
| HI-4 | hinglish | C1 | 34.40 | 31.86 | 22.16 | 83.68 | 0 | 100.00 | 99.29 |
| HI-4 | hinglish | C2 | 34.40 | 31.86 | 22.16 | 83.68 | 0 | 100.00 | 99.29 |
| HI-4 | hinglish | C3 | 32.64 | 29.88 | 21.25 | 85.55 | 0 | 100.00 | 98.70 |
| HI-4 | hinglish | C4 | 32.97 | 30.21 | 21.43 | 85.66 | 0 | 100.00 | 98.69 |
| POOLED decision | - | C1 | 33.81 | 31.22 | 19.14 | 82.69 | 1 | 99.70 | 98.92 |
| POOLED decision | - | C2 | 33.72 | 31.12 | 19.02 | 82.79 | 1 | 99.70 | 98.93 |
| POOLED decision | - | C3 | 33.39 | 30.46 | 18.20 | 82.95 | 1 | 99.89 | 95.70 |
| POOLED decision | - | C4 | 33.39 | 30.46 | 18.23 | 82.96 | 1 | 99.89 | 95.69 |
| POOLED en | - | C1 | 20.22 | 20.06 | 15.69 | 94.14 | 2 | n/a | 100.00 |
| POOLED en | - | C2 | 20.11 | 19.96 | 15.64 | 94.20 | 2 | n/a | 100.00 |
| POOLED en | - | C3 | 23.44 | 23.44 | 17.59 | 95.32 | 2 | n/a | 100.00 |
| POOLED en | - | C4 | 20.43 | 20.32 | 15.82 | 94.05 | 2 | n/a | 100.00 |

DEFAULT-MODE: C2 (diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true) — no challenger beat the default by the rule-3 margin
SCRIPT-POLICY: P1 codemix (Hindi in Devanagari, English in Latin, as emitted) (Hc 99.70%, Ec 98.93%)
ENGLISH-GUARD: PASS (C2 20.11% vs C4 20.43% + 2.00 pp, WER_strict pooled on en clips)
SPEAKER-GUARD: PASS (C2 86.30% vs best 86.67% - 3.00 pp)
DECISION-STRENGTH: FULL (7 clips)
PROCESSING-TIME C2: 287.4 s wall for 3600.5 s audio
PROCESSING-TIME C3: 49.7 s wall for 3600.5 s audio
TOKENS-PER-HOUR claude-opus-5-5 S1 C2: 35295
TOKENS-PER-HOUR claude-opus-5-5 S2 C2: 49692
TOKENS-PER-HOUR claude-sonnet-5-5 S1 C2: 35295
TOKENS-PER-HOUR claude-sonnet-5-5 S2 C2: 49692
TOKENS-PER-HOUR claude-haiku-5-5 S1 C2: 35295
TOKENS-PER-HOUR claude-haiku-5-5 S2 C2: 49692
TOKENS-PER-HOUR claude-opus-5-5 S1 C3: 35043
TOKENS-PER-HOUR claude-opus-5-5 S2 C3: 49584
TOKENS-PER-HOUR claude-sonnet-5-5 S1 C3: 35043
TOKENS-PER-HOUR claude-sonnet-5-5 S2 C3: 49584
TOKENS-PER-HOUR claude-haiku-5-5 S1 C3: 35043
TOKENS-PER-HOUR claude-haiku-5-5 S2 C3: 49584
COST-PER-AUDIO-HOUR C1: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C2: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C3: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR C4: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR L: 0.3120 (list price, from the ledger)
COST-PER-AUDIO-HOUR M: 0.3120 (list price, from the ledger)
LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE): 1.6602
COVERAGE (informational, never part of the decision, D-34)
COVERAGE af L WER 9.62 n=52
COVERAGE af M WER 9.62 n=52
COVERAGE am L WER 18.92 n=37
COVERAGE ar L WER 45.24 n=42
COVERAGE ar M WER 50.00 n=42
COVERAGE as L WER 21.28 n=47
COVERAGE az L WER 11.36 n=44
COVERAGE be L WER 16.33 n=49
COVERAGE be M WER 91.84 n=49
COVERAGE bg L WER 3.92 n=51
COVERAGE bg M WER 5.88 n=51
COVERAGE bn L WER 12.82 n=39
COVERAGE bn M WER 17.95 n=39
COVERAGE brx L WER 48.10 n=79
COVERAGE bs L WER 18.97 n=58
COVERAGE bs M WER 22.41 n=58
COVERAGE ca L WER 12.96 n=54
COVERAGE ca M WER 35.19 n=54
COVERAGE ckb L WER 65.85 n=41
COVERAGE cs L WER 9.09 n=44
COVERAGE cs M WER 6.82 n=44
COVERAGE cy L WER 26.67 n=45
COVERAGE da L WER 2.22 n=45
COVERAGE da M WER 11.11 n=45
COVERAGE de L WER 7.69 n=39
COVERAGE de M WER 10.26 n=39
COVERAGE el L WER 7.55 n=53
COVERAGE el M WER 9.43 n=53
COVERAGE en L WER 15.00 n=40
COVERAGE en M WER 15.00 n=40
COVERAGE es L WER 2.50 n=80
COVERAGE es M WER 2.50 n=80
COVERAGE et L WER 11.63 n=43
COVERAGE et M WER 11.63 n=43
COVERAGE fa L WER 11.63 n=43
COVERAGE fa M WER 13.95 n=43
COVERAGE fi L WER 2.86 n=35
COVERAGE fi M WER 5.71 n=35
COVERAGE fr L WER 1.32 n=76
COVERAGE fr M WER 2.63 n=76
COVERAGE gl L WER 20.34 n=59
COVERAGE gl M WER 15.25 n=59
COVERAGE gu L WER 20.00 n=45
COVERAGE gu M WER 17.78 n=45
COVERAGE ha L WER 29.79 n=47
COVERAGE he L WER 53.33 n=30
COVERAGE he M WER 53.33 n=30
COVERAGE hi L WER 7.81 n=64
COVERAGE hi M WER 12.50 n=64
COVERAGE hr L WER 5.13 n=39
COVERAGE hr M WER 5.13 n=39
COVERAGE hu L WER 14.29 n=42
COVERAGE hu M WER 14.29 n=42
COVERAGE hy L WER 16.67 n=30
COVERAGE id L WER 4.35 n=23
COVERAGE id M WER 0.00 n=23
COVERAGE is L WER 10.81 n=37
COVERAGE it L WER 0.00 n=52
COVERAGE it M WER 0.00 n=52
COVERAGE ja L CER 0.00 n=91
COVERAGE ja M CER 0.00 n=91
COVERAGE ka L WER 10.64 n=47
COVERAGE kk L WER 2.50 n=40
COVERAGE kn L WER 11.54 n=26
COVERAGE kn M WER 11.54 n=26
COVERAGE ko L WER 58.62 n=29
COVERAGE ko M WER 65.52 n=29
COVERAGE kok L WER 72.97 n=111
COVERAGE ks L WER 53.45 n=595
COVERAGE ky L WER 40.00 n=35
COVERAGE lg L WER 48.72 n=39
COVERAGE lt L WER 9.09 n=22
COVERAGE lt M WER 4.55 n=22
COVERAGE luo L WER 31.91 n=47
COVERAGE lv L WER 17.95 n=39
COVERAGE lv M WER 23.08 n=39
COVERAGE mk L WER 13.16 n=38
COVERAGE mk M WER 5.26 n=38
COVERAGE ml L WER 27.27 n=33
COVERAGE mn L WER 11.90 n=42
COVERAGE mr L WER 21.43 n=28
COVERAGE mr M WER 25.00 n=28
COVERAGE ms L WER 7.89 n=38
COVERAGE ms M WER 7.89 n=38
COVERAGE ne L WER 47.22 n=36
COVERAGE nl L WER 10.34 n=29
COVERAGE nl M WER 3.45 n=29
COVERAGE no L WER 5.36 n=56
COVERAGE no M WER 7.14 n=56
COVERAGE or L WER 43.59 n=39
COVERAGE pa L WER 34.15 n=41
COVERAGE pl L WER 5.41 n=37
COVERAGE pl M WER 5.41 n=37
COVERAGE ps L WER 40.48 n=42
COVERAGE pt L WER 10.17 n=59
COVERAGE pt M WER 11.86 n=59
COVERAGE ro L WER 12.50 n=40
COVERAGE ro M WER 5.00 n=40
COVERAGE ru L WER 0.00 n=35
COVERAGE ru M WER 0.00 n=35
COVERAGE sat L WER 29.34 n=392
COVERAGE sd L WER 59.52 n=42
COVERAGE sk L WER 2.17 n=46
COVERAGE sk M WER 0.00 n=46
COVERAGE sl L WER 13.51 n=37
COVERAGE sl M WER 18.92 n=37
COVERAGE sr L WER 58.97 n=39
COVERAGE sr M WER 66.67 n=39
COVERAGE sv L WER 15.15 n=33
COVERAGE sv M WER 18.18 n=33
COVERAGE sw L WER 5.26 n=38
COVERAGE ta L WER 27.27 n=22
COVERAGE ta M WER 54.55 n=22
COVERAGE te L WER 16.67 n=30
COVERAGE te M WER 16.67 n=30
COVERAGE th L CER 15.35 n=202
COVERAGE th M CER 13.86 n=202
COVERAGE tl L WER 6.00 n=50
COVERAGE tl M WER 8.00 n=50
COVERAGE tr L WER 5.88 n=34
COVERAGE tr M WER 5.88 n=34
COVERAGE uk L WER 0.00 n=24
COVERAGE uk M WER 0.00 n=24
COVERAGE ur L WER 26.56 n=64
COVERAGE uz L WER 25.00 n=24
COVERAGE vi L WER 5.13 n=39
COVERAGE vi M WER 7.69 n=39
COVERAGE xh L ERROR 400
COVERAGE xh M WER 50.00 n=36
COVERAGE yo L WER 56.14 n=57
COVERAGE zh L CER 0.00 n=44
COVERAGE zh M CER 13.64 n=44
COVERAGE zh-HK L CER 3.95 n=76
COVERAGE zh-HK M CER 1.32 n=76
COVERAGE zu L WER 33.33 n=18
COVERAGE zu M WER 72.22 n=18
COVERAGE-UNTESTED (19): ab ady ak sq eu dv mhr kbd kab kln rw kmr si nr dav tn ug ve fy — no free gold source
COMPLETE: yes
```
exit=0

## Known gaps

- English words written in Devanagari are under-credited by the script-neutral metric: their skeleton never matches the English spelling's skeleton exactly, so WER_skel penalises a config that writes English in Devanagari (most likely C3, `language=hi`); CER_skel gives partial credit (D-09).
- The set is public read speech and meetings, not Plaud audio, and it holds less English than the operator speaks. The WER above is likely optimistic for Plaud recordings; the default is re-scored on at least 2 real Plaud recordings at the start of Phase 3 (D-07).
- FLEURS and AMI may be in Deepgram's training data, which would flatter both the English clips and the coverage rows.
- AMI utterances that cross the window edges are left out of the references, so speech near the start and end of each AMI window can count as insertions.
- Overlapping speech in the DiarBench rows depresses speaker accuracy for every config alike.
- The PROCESSING-TIME lines measure wall time from this Mac, upload included, so they reflect the operator's uplink as much as Deepgram's processing.
- The coverage table is informational only and never enters the decision; the untested languages are the ones score lists on its COVERAGE-UNTESTED line (no free gold source).
