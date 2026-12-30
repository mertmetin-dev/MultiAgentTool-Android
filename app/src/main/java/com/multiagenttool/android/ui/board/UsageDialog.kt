package com.multiagenttool.android.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.multiagenttool.android.protocol.ProviderQuota
import com.multiagenttool.android.protocol.QuotaWindow
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.state.BoardTexts
import com.multiagenttool.android.ui.theme.BoardPalette
import kotlin.math.roundToInt

private const val HIGH_QUOTA_PERCENT = 80

private data class QuotaChipItem(
    val key: String,
    val label: String,
    val color: Color,
    val summary: String,
    val isHigh: Boolean
)

@Composable
fun UsageStrip(
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>,
    onOpenDetails: () -> Unit
) {
    val chips = remember(agents, quotas) { buildQuotaChips(agents, quotas) }
    if (chips.isEmpty()) return

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(chips, key = { it.key }) { chip ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (chip.isHigh) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenDetails)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(chip.color)
                    )
                    Text(
                        text = chip.summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chip.isHigh) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun UsageDialog(
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>,
    isRefreshing: Boolean,
    canRefresh: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val providers = remember(agents, quotas) { collectProviders(agents, quotas) }
    val nowMillis = System.currentTimeMillis()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kullanım") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (providers.isEmpty()) {
                    Text(
                        text = "Kullanım bilgisi yok.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                for ((index, entry) in providers.withIndex()) {
                    val (provider, color) = entry
                    if (index > 0) HorizontalDivider()
                    val quota = quotas[provider]
                    val allWindows = quota?.windows.orEmpty()
                    val defaultWindows = BoardTexts.sortQuotaWindows(allWindows.filter { it.group == null })
                    val groups = allWindows.mapNotNull { it.group }.distinct()

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = provider,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (isRefreshing) {
                            Text(
                                text = "Okunuyor...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (quota == null || quota.isFailed) {
                            Text(
                                text = if (allWindows.isNotEmpty()) {
                                    "Son okuma başarısız, aşağıdaki değerler eski."
                                } else {
                                    "Kullanım bilgisi okunamadı."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        for (window in defaultWindows) {
                            QuotaWindowRow(window = window, nowMillis = nowMillis)
                        }

                        for (group in groups) {
                            Text(
                                text = BoardTexts.quotaGroupName(group),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            for (window in BoardTexts.sortQuotaWindows(allWindows.filter { it.group == group })) {
                                QuotaWindowRow(window = window, nowMillis = nowMillis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh, enabled = canRefresh && !isRefreshing) {
                Text(if (isRefreshing) "Okunuyor..." else "Yenile")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Kapat")
            }
        }
    )
}

@Composable
private fun QuotaWindowRow(window: QuotaWindow, nowMillis: Long) {
    val used = (window.utilization * 100).roundToInt().coerceIn(0, 100)
    val left = (100 - used).coerceAtLeast(0)
    val isHigh = used >= HIGH_QUOTA_PERCENT

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = BoardTexts.quotaWindowName(window.name),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "%$used kullanıldı · %$left kaldı",
                style = MaterialTheme.typography.labelSmall,
                color = if (isHigh) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { used / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = if (isHigh) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Sıfırlanma: ${window.resets?.let { BoardTexts.describeReset(it, nowMillis) } ?: "bilinmiyor"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!window.readAt.isNullOrBlank()) {
            Text(
                text = "Okunma: ${BoardTexts.formatTime(window.readAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun collectProviders(
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>
): List<Pair<String, Color>> {
    val map = LinkedHashMap<String, Color>()
    for (agent in agents) {
        map.putIfAbsent(agent.provider, BoardPalette.parseHexColor(agent.color))
    }
    for (provider in quotas.keys) {
        map.putIfAbsent(provider, Color(0xFF6366F1))
    }
    return map.entries.map { it.key to it.value }
}

private fun buildQuotaChips(
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>
): List<QuotaChipItem> {
    val result = mutableListOf<QuotaChipItem>()
    for ((provider, color) in collectProviders(agents, quotas)) {
        val quota = quotas[provider]
        val allWindows = quota?.windows.orEmpty()
        val defaultWindows = BoardTexts.sortQuotaWindows(allWindows.filter { it.group == null })
        val groups = allWindows.mapNotNull { it.group }.distinct()

        if (defaultWindows.isNotEmpty() || groups.isEmpty()) {
            val top = defaultWindows.firstOrNull()
            val summary = when {
                top != null -> {
                    val pct = (top.utilization * 100).roundToInt()
                    val warn = if (quota?.isFailed == true) " !" else ""
                    "$provider · ${BoardTexts.quotaShortName(top.name)} %$pct$warn"
                }
                quota?.isFailed == true -> "$provider: okunamadı"
                else -> provider
            }
            val isHigh = defaultWindows.any { (it.utilization * 100).roundToInt() >= HIGH_QUOTA_PERCENT }
            result += QuotaChipItem(provider, provider, color, summary, isHigh)
        }

        for (group in groups) {
            val windows = BoardTexts.sortQuotaWindows(allWindows.filter { it.group == group })
            val top = windows.firstOrNull() ?: continue
            val label = BoardTexts.quotaGroupName(group)
            val pct = (top.utilization * 100).roundToInt()
            val isHigh = windows.any { (it.utilization * 100).roundToInt() >= HIGH_QUOTA_PERCENT }
            result += QuotaChipItem(
                key = "$provider:$group",
                label = label,
                color = color,
                summary = "$label · ${BoardTexts.quotaShortName(top.name)} %$pct",
                isHigh = isHigh
            )
        }
    }
    return result
}
