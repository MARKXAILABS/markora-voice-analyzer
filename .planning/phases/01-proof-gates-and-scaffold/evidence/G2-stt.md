VERDICT: PENDING — golden set built and refs frozen; candidate matrix blocked on operator keys markora-deepgram, markora-anthropic (MISSING)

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

