package com.univera.wintodo

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val APACHE = "MaterialSymbols-LICENSE.txt"
private const val MPL = "MPL-2.0.txt"

/** Stable route IDs. Only these checked-in assets can be opened by a restored navigation entry. */
@Serializable
internal enum class LicenseId(@param:StringRes val title: Int, @param:StringRes val terms: Int,
    val source: String, vararg val documents: String) {
    Wintodo(R.string.license_wintodo, R.string.terms_mpl, "https://github.com/Dvaderfun/wintodo", MPL),
    AndroidX(R.string.license_androidx, R.string.terms_apache, "https://developer.android.com/jetpack/androidx", APACHE),
    Kotlin(R.string.license_kotlin, R.string.terms_kotlin, "https://github.com/JetBrains/kotlin",
        "kotlin-threeten-BSD.txt", "kotlin-boost.txt", APACHE),
    Kotlinx(R.string.license_kotlinx, R.string.terms_apache, "https://github.com/Kotlin", APACHE),
    OkHttp(R.string.license_okhttp, R.string.terms_okhttp, "https://github.com/square/okhttp",
        "okhttp-unicode.txt", APACHE),
    Okio(R.string.license_okio, R.string.terms_apache, "https://github.com/square/okio", APACHE),
    SQLite(R.string.license_sqlite, R.string.terms_public_domain, "https://sqlite.org/copyright.html", "SQLite-public-domain.txt"),
    Guava(R.string.license_guava, R.string.terms_apache, "https://github.com/google/guava", APACHE),
    Annotations(R.string.license_annotations, R.string.terms_apache, "https://github.com/JetBrains/java-annotations", APACHE),
    JSpecify(R.string.license_jspecify, R.string.terms_apache, "https://github.com/jspecify/jspecify", APACHE),
    Symbols(R.string.license_symbols, R.string.terms_apache, "https://github.com/google/material-design-icons", APACHE),
    PublicSuffix(R.string.license_psl, R.string.terms_mpl, "https://publicsuffix.org/list/", "okhttp-public-suffix-NOTICE.txt", MPL),
}

@Composable
internal fun LicensesScreen(back: () -> Unit, open: (LicenseId) -> Unit) {
    val groups = listOf(
        R.string.license_app to listOf(LicenseId.Wintodo),
        R.string.license_assets to listOf(LicenseId.Symbols, LicenseId.PublicSuffix),
        R.string.license_libraries to listOf(LicenseId.AndroidX, LicenseId.Annotations, LicenseId.Guava,
            LicenseId.JSpecify, LicenseId.Kotlin, LicenseId.Kotlinx, LicenseId.OkHttp, LicenseId.Okio, LicenseId.SQLite),
    )
    Page(stringResource(R.string.settings_licenses), back) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            items(groups, key = { it.first }) { (title, licenses) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(title), Modifier.padding(start = 12.dp).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        licenses.forEachIndexed { index, license ->
                            SegmentedListItem(onClick = { open(license) },
                                shapes = ListItemDefaults.segmentedShapes(index, licenses.size),
                                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                supportingContent = { Text(stringResource(license.terms)) },
                                trailingContent = { Glyph(R.drawable.ic_forward, Modifier.size(20.dp)) }) {
                                Text(stringResource(license.title))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LicenseDetailScreen(item: LicenseId, back: () -> Unit) {
    val assets = LocalContext.current.assets
    val paragraphs by produceState<List<String>>(emptyList(), assets, item) {
        value = withContext(Dispatchers.IO) {
            item.documents.flatMap { file ->
                assets.open(file).bufferedReader().use { it.readText() }.trim().split(Regex("""\r?\n[ \t]*\r?\n"""))
            }
        }
    }
    val link = MaterialTheme.colorScheme.primary
    val sourceLabel = stringResource(R.string.license_source)
    Page(stringResource(item.title), back) { modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(item.terms), style = MaterialTheme.typography.titleMediumEmphasized)
                        if (item == LicenseId.Wintodo) Text(stringResource(R.string.license_wintodo_brand),
                            style = MaterialTheme.typography.bodyMedium)
                        Text(buildAnnotatedString {
                            withLink(LinkAnnotation.Url(item.source, TextLinkStyles(style =
                                SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) { append(sourceLabel) }
                        }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(paragraphs.size) { index ->
                SelectionContainer { Text(paragraphs[index], style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
