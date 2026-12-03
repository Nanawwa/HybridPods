package com.nanawwa.hybridpods.ui.pages

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nanawwa.hybridpods.R
import com.nanawwa.hybridpods.ui.components.AppearanceCard
import top.yukonga.miuix.kmp.basic.BasicComponent

private data class Credit(val name: String, val url: String)

/**
 * Every project HybridPods descends from. Two lineages meet here — HyperDrop for the
 * MOONDROP side, OppoPods for the OPPO side — and both are GPL-3.0, so each one's own
 * ancestors are listed as well.
 */
private val CREDITS = listOf(
    // The two direct predecessors.
    Credit("HyperDrop", "https://github.com/C1-000/HyperDrop"),
    Credit("OppoPods-Enhanced", "https://github.com/1812z/OppoPods"),
    // HyperDrop's lineage.
    Credit("PuddingPods", "https://github.com/lingbai-rong/PuddingPods"),
    Credit("HyperOriG", "https://github.com/KiriChen-Wind/HyperOriG"),
    Credit("Edge2Pods", "https://github.com/Konakonai/Edge2Pods"),
    // OppoPods' lineage.
    Credit("OppoPods", "https://github.com/Leaf-lsgtky/OppoPods"),
    Credit("OPPOLeaConnect", "https://github.com/Leaf-lsgtky/OPPOLeaConnect"),
    // The common root of both, and the UI toolkit.
    Credit("HyperPods", "https://github.com/Art-Chen/HyperPods"),
    Credit("Miuix", "https://github.com/YuKongA/miuix"),
)

private const val PROJECT_URL = "https://github.com/Nanawwa/HybridPods"
private const val LICENSE_URL = "https://github.com/Nanawwa/HybridPods/blob/main/LICENSE"

private fun Context.openUrl(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        if (this@openUrl !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { startActivity(intent) }
}

@Composable
fun AboutPage(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val versionName = context.packageManager
        .getPackageInfo(context.packageName, 0).versionName ?: "unknown"

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 12.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppearanceCard {
                BasicComponent(
                    title = stringResource(R.string.about_version),
                    summary = versionName,
                )
                BasicComponent(
                    title = "HybridPods",
                    summary = PROJECT_URL,
                    onClick = { context.openUrl(PROJECT_URL) }
                )
                BasicComponent(
                    title = stringResource(R.string.about_license),
                    summary = "GPL-3.0",
                    onClick = { context.openUrl(LICENSE_URL) }
                )
            }
        }
        item {
            AppearanceCard {
                BasicComponent(
                    title = stringResource(R.string.about_credits),
                    summary = stringResource(R.string.about_credits_summary),
                )
                CREDITS.forEach { credit ->
                    BasicComponent(
                        title = credit.name,
                        summary = credit.url,
                        onClick = { context.openUrl(credit.url) }
                    )
                }
            }
        }
    }
}
