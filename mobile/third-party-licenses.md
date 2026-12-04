# Android license catalog

**Settings → Licenses** reads the bundled terms without a network connection.
It lists components in the Android release runtime, plus Wintodo and the icon
and data assets that ship with the APK. Build tools, test libraries and
candidate libraries are outside this catalog.

When updating dependencies, check the resolved artifacts with
`./gradlew :androidApp:dependencies --configuration releaseRuntimeClasspath`,
inspect notices inside their archives and update [the catalog](androidApp/src/main/kotlin/com/univera/wintodo/LicensesScreen.kt).
The following notices accompany the main project licenses:

| Component | Notice source |
|---|---|
| Wintodo source | [MPL-2.0](../LICENSE), copied to [the mobile bundle](licenses/MPL-2.0.txt). The [brand policy](../TRADEMARKS.md) applies separately. |
| Material Symbols Rounded | [Pinned upstream Apache license](https://github.com/google/material-design-icons/blob/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/LICENSE); the same complete Apache terms are used for libraries under that license. |
| Kotlin standard library | Kotlin 2.4.21's [ThreeTenBP notice](https://github.com/JetBrains/kotlin/blob/v2.4.21/license/third_party/threetenbp_license.txt) and [Boost-derived math functions](https://github.com/JetBrains/kotlin/blob/v2.4.21/libraries/stdlib/jvm/src/kotlin/util/MathJVM.kt), with the [Boost Software License](https://www.boost.org/LICENSE_1_0.txt). |
| OkHttp | The [IDNA table](https://github.com/square/okhttp/blob/parent-5.5.1/okhttp-idna-mapping-table/src/main/resources/okhttp3/internal/idna/IdnaMappingTable.txt) includes Unicode 15.1 data; the bundled [Unicode terms](https://github.com/unicode-org/unicodetools/blob/0a889ad7ec6e88086a326546e778a1dced300af1/LICENSE) are from that release year. |
| Public Suffix List | OkHttp's [distribution notice](https://github.com/square/okhttp/blob/parent-5.5.1/okhttp/src/jvmTest/resources/okhttp3/internal/publicsuffix/NOTICE) and the complete MPL-2.0 text. |
| SQLite | The native engine has a [public-domain dedication](https://sqlite.org/copyright.html). Its AndroidX wrapper uses the Apache license. |
