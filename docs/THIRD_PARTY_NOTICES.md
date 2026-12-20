# Third-party notices

The libs directory contains official Maven Central artifacts by libxposed:

- io.github.libxposed:api:102.0.0 (compile-only, excluded from APK DEX).
- io.github.libxposed:service:102.0.0 (included in APK).
- io.github.libxposed:interface:102.0.0 (included in APK).

All are distributed under Apache License 2.0 according to the published Maven POMs. Copies are unmodified apart from extraction of classes.jar from the AAR. Publication source: https://repo.maven.apache.org/maven2/io/github/libxposed/

LiquidGlassRenderer uses an independent native Android AGSL implementation informed by Kyant0/AndroidLiquidGlass (Kyant, Apache-2.0), kmp commit eb4a0ea2e17542ea28c2e71088f7dd9acf77aad5: effects/Lens.kt and internal/Shaders.kt (rounded-rectangle SDF, circle-map edge refraction and dispersion). No upstream Compose library is embedded into the host. Source: https://github.com/Kyant0/AndroidLiquidGlass

FanqieAdPositionRules and FanqieAdHooks adapt passive ad-slot filtering and ad-gate hook logic from afwfv/FanqieHook (Copyright (c) 2026 afwfv, MIT License), commit 9f964049ede7e8f10c93f23e2802b9db4502e470: app/src/main/java/dev/operit/fanqiehook/hooks/AdHooks.kt (checkAdAvailable position filter with user-initiated reward allowlist, NsAdImpl / ReaderAdManager / SeriesPauseAdImpl / SeriesBannerAdConfig / ExperimentUtil / BrandTopViewDisplayStrategy / OpeningScreenADActivity / IActivityScreenAdManager gates, and ART deoptimization). AttributionManager.hasHitAttribution bypass, AntiDetectHooks, RewardHooks, VipHooks, and Hongguo-only view hooks are intentionally excluded. Full MIT license text is in licenses/LICENSE-MIT-FANQIEHOOK.txt. Source: https://github.com/afwfv/FanqieHook

See licenses/LICENSE-APACHE-2.0.txt and licenses/LICENSE-MIT-FANQIEHOOK.txt. Decompiled Fanqie and LSPosed framework sources are not redistributed.
