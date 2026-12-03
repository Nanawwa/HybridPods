package com.nanawwa.hybridpods.peq

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nanawwa.hybridpods.device.protocol.PeqBand
import com.nanawwa.hybridpods.device.protocol.PeqReport
import com.nanawwa.hybridpods.ui.components.AppearanceButton
import com.nanawwa.hybridpods.ui.components.AppearanceCard
import com.nanawwa.hybridpods.ui.components.AppearanceDialog
import com.nanawwa.hybridpods.ui.components.AppearancePage
import com.nanawwa.hybridpods.ui.components.AppearanceTabs
import com.nanawwa.hybridpods.ui.components.AppearanceTextField
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * The parametric EQ workspace for a MOONDROP earbud: three tabs over one device.
 *
 * - 编辑 — the live device curve. Reading uses the session's PEQ query, writing sends the whole
 *   band set. Only the bands the firmware reports are shown; nothing is invented.
 * - 社区 — MOONDROP's public tuning community for this model, searchable. Applying one loads it
 *   into the editor rather than writing it straight away, so it can be adjusted first.
 * - 收藏 — presets the user kept, stored with their full band values so they work offline and
 *   survive a preset being deleted from the community.
 */
@Composable
fun PeqEditorPage(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    communityModel: PeqCommunityCatalog.Entry?,
    deviceBands: PeqReport.Bands?,
    onRequestRead: () -> Unit,
    onWrite: (bands: List<PeqBand>, preGainDb: Float) -> Unit,
    favoriteStore: PeqFavoriteStore,
) {
    var tab by remember { mutableStateOf(PeqTab.Edit) }
    val favorites = remember {
        mutableStateListOf<PeqPreset>().also { it.addAll(favoriteStore.load()) }
    }
    val editable = remember { mutableStateListOf<PeqBandValue>() }
    var preGain by remember { mutableStateOf(0.0) }
    var dirty by remember { mutableStateOf(false) }

    LaunchedEffect(deviceBands) {
        val report = deviceBands ?: return@LaunchedEffect
        if (dirty) return@LaunchedEffect
        editable.clear()
        editable.addAll(report.bands.map { it.toValue() })
        preGain = report.preGainDb.toDouble()
    }
    LaunchedEffect(Unit) { onRequestRead() }

    fun adoptPreset(preset: PeqPreset) {
        val target = editable.size.coerceAtLeast(preset.bands.size)
        editable.clear()
        editable.addAll(fitToBandCount(preset.bands, target))
        preGain = preset.preGainDb
        dirty = true
        tab = PeqTab.Edit
    }

    AppearancePage(title = "参数均衡 (PEQ)", onBack = onBack) {
        item {
            AppearanceTabs(
                tabs = PeqTab.entries.map { it.label },
                selectedIndex = tab.ordinal,
                onSelect = { tab = PeqTab.entries[it] },
            )
        }
        when (tab) {
            PeqTab.Edit -> editTab(
                editable = editable,
                preGain = preGain,
                hasReport = deviceBands != null,
                dirty = dirty,
                onPreGainChange = { preGain = it; dirty = true },
                onBandChange = { index, value ->
                    if (index in editable.indices) editable[index] = value
                    dirty = true
                },
                onRead = { dirty = false; onRequestRead() },
                onApply = {
                    onWrite(editable.toProtocolBands(), preGain.toFloat())
                    dirty = false
                },
                onSave = {
                    favorites.clear()
                    favorites.addAll(
                        favoriteStore.save(
                            PeqPreset(
                                title = "自定义 ${editable.size} 段",
                                bands = editable.toList(),
                                preGainDb = preGain,
                            )
                        )
                    )
                    dirty = false
                },
            )

            PeqTab.Community -> item {
                CommunityTab(
                    model = communityModel,
                    onApply = ::adoptPreset,
                    onSave = { preset ->
                        favorites.clear()
                        favorites.addAll(favoriteStore.save(preset))
                    },
                )
            }

            PeqTab.Favorites -> item {
                FavoritesTab(
                    favorites = favorites,
                    onApply = ::adoptPreset,
                    onDelete = { preset ->
                        favorites.clear()
                        favorites.addAll(favoriteStore.delete(preset.title))
                    },
                    onRename = { preset, name ->
                        favorites.clear()
                        favorites.addAll(favoriteStore.rename(preset.title, name))
                    },
                )
            }
        }
    }
}

internal enum class PeqTab(val label: String) {
    Edit("编辑"),
    Community("社区"),
    Favorites("收藏"),
}

private fun LazyListScope.editTab(
    editable: List<PeqBandValue>,
    preGain: Double,
    hasReport: Boolean,
    dirty: Boolean,
    onPreGainChange: (Double) -> Unit,
    onBandChange: (Int, PeqBandValue) -> Unit,
    onRead: () -> Unit,
    onApply: () -> Unit,
    onSave: () -> Unit,
) {
    if (!hasReport) {
        item {
            AppearanceCard {
                Text(
                    text = "正在读取设备曲线…\n如果长时间没有反应，这台设备可能不支持参数均衡。",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        return
    }
    if (editable.isEmpty()) {
        item {
            AppearanceCard {
                Text(
                    text = "此设备没有报告可编辑的均衡段。",
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        return
    }

    item {
        SmallTitle(text = "总增益")
        AppearanceCard {
            SliderPreference(
                value = preGain.toFloat(),
                onValueChange = { onPreGainChange(it.toDouble()) },
                title = "Pre-gain",
                summary = formatDb(preGain) + " dB",
                valueRange = -12f..12f,
                steps = 239,
            )
        }
    }

    items(editable.size) { index ->
        val band = editable[index]
        SmallTitle(text = "第 ${index + 1} 段 · ${band.frequencyHz} Hz")
        AppearanceCard {
            SliderPreference(
                value = band.gainDb.toFloat(),
                onValueChange = { onBandChange(index, band.copy(gainDb = it.toDouble())) },
                title = "增益",
                summary = formatDb(band.gainDb) + " dB",
                valueRange = -12f..12f,
                steps = 239,
            )
            SliderPreference(
                value = band.q.toFloat(),
                onValueChange = { onBandChange(index, band.copy(q = it.toDouble())) },
                title = "Q 值",
                summary = String.format(java.util.Locale.US, "%.2f", band.q),
                valueRange = 0.3f..10f,
                steps = 969,
            )
        }
    }

    item {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppearanceButton(text = "应用", onClick = onApply, modifier = Modifier.weight(1f))
            AppearanceButton(text = "重新读取", onClick = onRead, modifier = Modifier.weight(1f))
        }
    }
    item {
        AppearanceButton(text = "收藏当前调音", onClick = onSave, modifier = Modifier.fillMaxWidth())
    }
    if (dirty) {
        item {
            Text(
                text = "有未应用的改动",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun CommunityTab(
    model: PeqCommunityCatalog.Entry?,
    onApply: (PeqPreset) -> Unit,
    onSave: (PeqPreset) -> Unit,
) {
    if (model == null) {
        AppearanceCard {
            Text(
                text = "这台耳机没有官方社区条目，暂时没有可导入的调音。\n" +
                    "EDGE 2 / EDGE / CHU2 DSP 等机型有社区列表。",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
        return
    }

    var query by remember(model) { mutableStateOf("") }
    var loading by remember(model) { mutableStateOf(false) }
    var error by remember(model) { mutableStateOf<String?>(null) }
    var presets by remember(model) { mutableStateOf<List<PeqCommunityClient.Summary>>(emptyList()) }
    var total by remember(model) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(model, query) {
        loading = true
        error = null
        PeqCommunityClient.list(model.productUuid, 1, 60, query)
            .onSuccess {
                presets = it.presets
                total = it.total
            }
            .onFailure {
                error = it.message ?: "社区接口不可用"
                presets = emptyList()
            }
        loading = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(text = model.displayName + " · 共 " + total + " 条")
        AppearanceTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (loading) {
            Text(
                text = "载入中…",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                textAlign = TextAlign.Center,
            )
        }
        if (error != null) {
            AppearanceCard {
                Text(
                    text = "读取失败：" + error,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
        }
        presets.forEach { summary ->
            AppearanceCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = summary.title,
                            style = MiuixTheme.textStyles.body1,
                            modifier = Modifier.weight(1f),
                        )
                        if (summary.badge.isNotEmpty()) {
                            Text(
                                text = summary.badge,
                                color = MiuixTheme.colorScheme.primary,
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                    }
                    Text(
                        text = summary.author + " · 下载 " + summary.downloads,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppearanceButton(
                            text = "载入编辑",
                            onClick = {
                                scope.launch {
                                    PeqCommunityClient.fetchPreset(summary)
                                        .onSuccess(onApply)
                                        .onFailure { error = it.message }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        AppearanceButton(
                            text = "收藏",
                            onClick = {
                                scope.launch {
                                    PeqCommunityClient.fetchPreset(summary)
                                        .onSuccess(onSave)
                                        .onFailure { error = it.message }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesTab(
    favorites: List<PeqPreset>,
    onApply: (PeqPreset) -> Unit,
    onDelete: (PeqPreset) -> Unit,
    onRename: (PeqPreset, String) -> Unit,
) {
    if (favorites.isEmpty()) {
        AppearanceCard {
            Text(
                text = "还没有收藏的调音。\n在「编辑」里收藏当前曲线，或在「社区」里收藏别人的调音。",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        favorites.forEach { preset ->
            var showRename by remember(preset.title) { mutableStateOf(false) }
            var showDelete by remember(preset.title) { mutableStateOf(false) }
            var draft by remember(preset.title) { mutableStateOf(preset.title) }

            AppearanceCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = preset.title, style = MiuixTheme.textStyles.body1)
                    Text(
                        text = preset.summaryLine,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppearanceButton(text = "应用", onClick = { onApply(preset) }, modifier = Modifier.weight(1f))
                        AppearanceButton(
                            text = "改名",
                            onClick = { draft = preset.title; showRename = true },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { showDelete = true }) {
                            Icon(MiuixIcons.Delete, contentDescription = "删除")
                        }
                    }
                }
            }

            AppearanceDialog(title = "重命名", show = showRename, onDismissRequest = { showRename = false }) {
                AppearanceTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppearanceButton(text = "取消", onClick = { showRename = false }, modifier = Modifier.weight(1f))
                    AppearanceButton(
                        text = "保存",
                        onClick = { onRename(preset, draft); showRename = false },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            AppearanceDialog(title = "删除「" + preset.title + "」？", show = showDelete, onDismissRequest = { showDelete = false }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppearanceButton(text = "取消", onClick = { showDelete = false }, modifier = Modifier.weight(1f))
                    AppearanceButton(text = "删除", onClick = { onDelete(preset); showDelete = false }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** The protocol's fixed-point band to the user-facing one (raw fields are what the FW reported). */
private fun PeqBand.toValue(): PeqBandValue = PeqBandValue(
    frequencyHz = frequencyHz,
    q = q.toDouble(),
    gainDb = gainDb.toDouble(),
    filter = filter,
)

/** The user-facing values to the protocol's fixed-point form, with the one rounding step. */
private fun List<PeqBandValue>.toProtocolBands(): List<PeqBand> = map { band ->
    PeqBand(
        frequencyHz = band.frequencyHz,
        qRaw = (band.q * 4096.0).roundToInt(),
        gainRaw = (band.gainDb * 60.0).roundToInt(),
        filter = band.filter,
    )
}

/** Reshapes a preset for a device with a different band count: pad flat or truncate. */
internal fun fitToBandCount(source: List<PeqBandValue>, targetCount: Int): List<PeqBandValue> {
    if (targetCount <= 0) return source
    if (source.size == targetCount) return source
    return if (source.size > targetCount) {
        source.take(targetCount)
    } else {
        source + List(targetCount - source.size) {
            PeqBandValue(frequencyHz = 1000, q = 1.0, gainDb = 0.0)
        }
    }
}

private fun formatDb(value: Double): String =
    String.format(java.util.Locale.US, "%+.1f", value)
