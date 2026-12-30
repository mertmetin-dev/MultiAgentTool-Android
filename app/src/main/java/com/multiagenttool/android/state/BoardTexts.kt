package com.multiagenttool.android.state

import com.multiagenttool.android.network.NetworkFailure
import com.multiagenttool.android.protocol.DelegatedTaskView
import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.PairingPayload
import com.multiagenttool.android.protocol.ProviderQuota
import com.multiagenttool.android.protocol.QuotaWindow
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteStep
import com.multiagenttool.android.protocol.SessionView
import com.multiagenttool.android.protocol.TaskView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

data class CardStatusUi(
    val label: String,
    val look: StatusLook,
    val isRunning: Boolean
)

enum class StatusLook {
    RUNNING,
    WAITING,
    FINISHED,
    FAILED,
    STOPPED,
    QUEUED
}

/**
 * Turkish user-facing copy matching the desktop app's texts.ts.
 */
object BoardTexts {

    private val trLocale = Locale.forLanguageTag("tr-TR")
    private val timeFormatter = DateTimeFormatter.ofPattern("dd.MM. HH:mm")
        .withZone(ZoneId.systemDefault())

    fun describeStatus(session: SessionView): String = when (session.state) {
        "running" -> "Çalışıyor"
        "finished" -> "Cevap hazır"
        "failed" -> "Hata"
        "stopped" -> "Durduruldu"
        else -> session.state
    }

    fun getStatus(card: RemoteCard, orchestrations: List<Orchestration>): CardStatusUi? {
        val waiting = CardStatusUi("Cevap bekliyor", StatusLook.WAITING, false)
        val own = orchestrations.firstOrNull { it.cardId == card.id }
        val task = findTask(orchestrations, card.id)

        if (card.session?.state == "running" || own?.isBusy == true) {
            return CardStatusUi("Çalışıyor", StatusLook.RUNNING, true)
        }

        if (own != null) {
            if (own.tasks.any { it.state == "running" }) {
                return CardStatusUi("Alt ajanlar çalışıyor", StatusLook.RUNNING, false)
            }
            if (own.delegations.any { it.state == "running" }) {
                return CardStatusUi("Başka projeyi bekliyor", StatusLook.RUNNING, false)
            }
            if (card.session?.state == "failed") {
                return CardStatusUi(describeStatus(card.session), StatusLook.FAILED, false)
            }
            return waiting
        }

        val isDelegated = task != null && isOnlyDelegated(orchestrations, task)
        if (isDelegated && task.state == "done") {
            return CardStatusUi("Devredilen iş bitti", StatusLook.FINISHED, false)
        }

        if (task?.state == "new" || task?.state == "waiting") {
            val label = when {
                isDelegated -> "Devredildi"
                task.state == "new" -> "Orchestrator'de"
                else -> "Sırada"
            }
            return CardStatusUi(label, StatusLook.QUEUED, false)
        }

        if (card.waitingDecisions > 0 || card.decisions.isNotEmpty()) {
            return waiting
        }

        val session = card.session ?: return null
        val look = when (session.state) {
            "running" -> StatusLook.RUNNING
            "finished" -> StatusLook.FINISHED
            "failed" -> StatusLook.FAILED
            "stopped" -> StatusLook.STOPPED
            else -> StatusLook.QUEUED
        }
        return CardStatusUi(describeStatus(session), look, false)
    }

    /** Display order inside a board list: running, waiting for answer, queued, failed/stopped, ready, then no status. */
    fun statusSortRank(status: CardStatusUi?): Int = when (status?.look) {
        StatusLook.RUNNING -> 0
        StatusLook.WAITING -> 1
        StatusLook.QUEUED -> 2
        StatusLook.FAILED, StatusLook.STOPPED -> 3
        StatusLook.FINISHED -> 4
        null -> 5
    }

    /** Returns a new list sorted by status rank while preserving the existing order within each group. */
    fun sortCardsByStatus(
        cards: List<RemoteCard>,
        orchestrations: List<Orchestration>
    ): List<RemoteCard> = cards.sortedBy { statusSortRank(getStatus(it, orchestrations)) }

    /** Maps a target position in the status-sorted list back to the index in the stored list order (without the moved card). */
    fun mapDropIndex(
        storedCards: List<RemoteCard>,
        displayedCards: List<RemoteCard>,
        movedCard: RemoteCard?,
        dropIndex: Int,
        orchestrations: List<Orchestration>
    ): Int {
        val movedId = movedCard?.id
        val storedOthers = if (movedId == null) storedCards else storedCards.filter { it.id != movedId }
        val displayedOthers = if (movedId == null) displayedCards else displayedCards.filter { it.id != movedId }
        val clampedDrop = dropIndex.coerceIn(0, displayedOthers.size)

        if (movedCard != null) {
            val rank = statusSortRank(getStatus(movedCard, orchestrations))
            val firstSame = displayedOthers.indexOfFirst { statusSortRank(getStatus(it, orchestrations)) == rank }
            if (firstSame != -1) {
                var lastSame = firstSame
                while (
                    lastSame + 1 < displayedOthers.size &&
                    statusSortRank(getStatus(displayedOthers[lastSame + 1], orchestrations)) == rank
                ) {
                    lastSame++
                }

                if (clampedDrop <= firstSame) {
                    return storedOthers.indexOfFirst { it.id == displayedOthers[firstSame].id }
                }

                if (clampedDrop > lastSame) {
                    return storedOthers.indexOfFirst { it.id == displayedOthers[lastSame].id } + 1
                }

                return storedOthers.indexOfFirst { it.id == displayedOthers[clampedDrop].id }
            }
        }

        val next = displayedOthers.getOrNull(clampedDrop)
        return if (next != null) storedOthers.indexOfFirst { it.id == next.id } else storedOthers.size
    }

    fun findTask(orchestrations: List<Orchestration>, cardId: Long): TaskView? =
        orchestrations.asSequence().flatMap { it.tasks.asSequence() }.firstOrNull { it.cardId == cardId }

    fun isOnlyDelegated(orchestrations: List<Orchestration>, task: TaskView): Boolean =
        task.agentId == null && findDelegationsFrom(orchestrations, task.cardId).isNotEmpty()

    fun findDelegationsFrom(orchestrations: List<Orchestration>, cardId: Long): List<DelegatedTaskView> =
        orchestrations.flatMap { it.delegations }.filter { it.fromCardId == cardId }

    fun describeDelegationState(state: String): String = when (state) {
        "running" -> "Çalışıyor"
        "waiting" -> "Cevap bekliyor"
        "done" -> "Bitti"
        "failed" -> "Hata"
        "stopped" -> "Durduruldu"
        else -> state
    }

    fun describeDelegatedFrom(projectName: String, cardTitle: String): String =
        "Şuradan geldi: $projectName · $cardTitle"

    fun describeDelegatedTo(projectName: String, cardTitle: String, state: String): String =
        "Şuraya verildi: $projectName · $cardTitle (${describeDelegationState(state)})"

    fun describeWaitingDecisions(count: Int): String = "$count cevap bekliyor"

    fun describeStep(step: RemoteStep): String {
        val firstLine = step.body.trimStart().substringBefore('\n')
        return when (step.kind) {
            "thinking" -> "Düşünüyor"
            "agent" -> "Alt agent: ${step.title}"
            "connection" -> "MCP sunucusuna bağlanılamadı: ${step.title}"
            "tool" -> describeToolStep(step.title, step.body, firstLine)
            else -> firstLine
        }
    }

    private fun describeToolStep(title: String, body: String, firstLine: String): String = when {
        title.endsWith("add_card") -> {
            val cardTitle = Regex("^title: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1) ?: firstLine
            "Panoya kart ekliyor · $cardTitle"
        }
        title.endsWith("propose_decision") ->
            "Karar öneriyor · ${firstLine.removePrefix("decision: ")}"
        title.endsWith("propose_connection") -> {
            val name = Regex("^name: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1) ?: firstLine
            "MCP bağlantısı öneriyor · $name"
        }
        title.endsWith("request_permission") -> {
            val target = Regex("^target: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1) ?: firstLine
            "İzin istiyor · $target"
        }
        title.endsWith("assign_task") -> {
            val task = Regex("^task: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1).orEmpty()
            val agent = Regex("^agent: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1).orEmpty()
            "Görev veriyor · #$task · $agent"
        }
        title.endsWith("delegate_task") -> {
            val project = Regex("^project: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1).orEmpty()
            val cardTitle = Regex("^title: (.*)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1) ?: firstLine
            "Başka projeye görev veriyor · $project · $cardTitle"
        }
        else -> if (firstLine.isNotEmpty()) "$title · $firstLine" else title
    }

    /** How often each tool was used, in the order of first use. */
    fun describeStepGroup(steps: List<RemoteStep>): String {
        val counts = LinkedHashMap<String, Int>()
        for (step in steps) {
            // Tools of MCP servers carry the name of the server, which is too long for one line.
            val name = if (step.kind == "thinking") "Düşünme" else step.title.split(Regex("__|/")).last()
            counts[name] = (counts[name] ?: 0) + 1
        }
        return counts.entries.joinToString(" · ") { (name, count) -> if (count > 1) "$name ×$count" else name }
    }

    // What the app tells an orchestrator, see orchestrator.ts. "ended" also has the reason in brackets.
    private val news = listOf(
        Regex("""^New task: #(\d+)\.$""") to "Yeni görev",
        Regex("""^Task #(\d+) has ended \(done\)""") to "Bitti",
        Regex("""^Task #(\d+) has ended \(failed""") to "Hata",
        Regex("""^Task #(\d+) has ended \(stopped""") to "Durduruldu",
        Regex("""^Task #(\d+) has ended \(waits for a permission""") to "İzin bekliyor",
        Regex("""^Task #(\d+) (?:was not started|could not start)""") to "Başlatılamadı",
        Regex("""^The user took task #(\d+) back\.$""") to "Geri alındı",
        Regex("""^The user did not allow what the agent of task #(\d+) asked for\.$""") to "İzin verilmedi",
        Regex("""^Delegated task #(\d+) in ".*" has finished""") to "Delege görev bitti",
        Regex("""^Delegated task #(\d+) in ".*" failed""") to "Delege görev hata",
        Regex("""^Delegated task #(\d+) in ".*" is waiting for the user""") to "Delege görev cevap bekliyor",
        Regex("""^Delegated task #(\d+) in ".*" was """) to "Delege görev durduruldu",
        Regex("""^Delegated task #(\d+) was cancelled""") to "Delege görev iptal edildi"
    )

    /** One line for a message to an orchestrator. What the user wrote is shown with its first line. */
    fun describeNews(text: String, getTitle: (cardId: Long) -> String?): String {
        val parts = mutableListOf<String>()
        var hasOther = false
        // Answers of agents can contain anything, also lines that look like news.
        val paragraphs = text.replace(Regex("<answer>[\\s\\S]*?</answer>"), "").split(Regex("\n{2,}"))
        for (paragraph in paragraphs) {
            val line = paragraph.trim().substringBefore('\n')
            val found = news.firstNotNullOfOrNull { (pattern, label) -> pattern.find(line)?.let { label to it } }
            if (found != null) {
                val (label, match) = found
                val id = match.groupValues[1]
                parts += "$label: ${id.toLongOrNull()?.let(getTitle) ?: "#$id"}"
            } else if (line.isNotEmpty() && !hasOther) {
                hasOther = true
                parts += line
            }
        }
        return parts.joinToString(" · ")
    }

    fun formatTokens(session: SessionView): String {
        val total = session.inputTokens + session.outputTokens
        return if (total < 1000) {
            "$total token"
        } else {
            String.format(trLocale, "%.1fk token", total / 1000.0)
        }
    }

    fun formatDetails(session: SessionView, nowMillis: Long = System.currentTimeMillis()): String {
        val startMillis = parseIsoMillis(session.startedAt) ?: return formatTokens(session)
        val endMillis = session.endedAt?.let(::parseIsoMillis) ?: nowMillis
        val seconds = ((endMillis - startMillis) / 1000L).coerceAtLeast(0L)
        val duration = if (seconds < 60L) {
            "$seconds sn"
        } else {
            "${seconds / 60L} dk ${seconds % 60L} sn"
        }
        return if (session.inputTokens + session.outputTokens == 0L) {
            duration
        } else {
            "$duration · ${formatTokens(session)}"
        }
    }

    fun formatTime(isoTime: String): String {
        val instant = try {
            Instant.parse(isoTime)
        } catch (_: Exception) {
            return isoTime
        }
        return timeFormatter.format(instant)
    }

    fun describeStepState(state: String): String = when (state) {
        "running" -> "Çalışıyor"
        "done" -> "Tamamlandı"
        "failed" -> "Hata"
        "denied" -> "İzin yok"
        else -> state
    }

    fun quotaWindowName(window: String): String = when (window) {
        "five_hour" -> "5 saatlik"
        "seven_day" -> "Haftalık"
        else -> window
    }

    fun quotaShortName(window: String): String = when (window) {
        "five_hour" -> "5 sa"
        "seven_day" -> "7 gün"
        else -> window
    }

    fun quotaGroupName(group: String): String = when (group) {
        "claude" -> "Claude 5.5 (Gemini)"
        else -> group
    }

    fun sortQuotaWindows(windows: List<QuotaWindow>): List<QuotaWindow> {
        fun rank(name: String): Int = when (name) {
            "five_hour" -> 0
            "seven_day" -> 1
            else -> 2
        }
        return windows.sortedBy { rank(it.name) }
    }

    fun describeReset(resets: String, nowMillis: Long = System.currentTimeMillis()): String {
        val millis = if (Regex("^\\d{4}-\\d\\d-\\d\\dT").containsMatchIn(resets)) parseIsoMillis(resets) else null
        if (millis == null) return resets

        val minutes = ceil((millis - nowMillis) / 60_000.0).toLong()
        if (minutes <= 0L) {
            return "${formatTime(resets)} (geçti, değer eski olabilir)"
        }

        val days = minutes / 1440L
        val hours = (minutes % 1440L) / 60L
        val left = when {
            days > 0L -> "$days gün $hours sa"
            hours > 0L -> "$hours sa ${minutes % 60L} dk"
            else -> "$minutes dk"
        }
        return "${formatTime(resets)} ($left sonra)"
    }

    fun getAgentQuotaLeft(agent: RemoteAgent, quotas: Map<String, ProviderQuota>): Int? {
        val quota = quotas[agent.provider] ?: return null
        if (quota.isFailed) return null
        val windows = quota.windows.filter { it.group == agent.quotaGroup }
        if (windows.isEmpty()) return null
        val maxUsed = windows.maxOf { it.utilization }
        return (100 - maxUsed * 100).roundToInt().coerceAtLeast(0)
    }

    fun pickDefaultHandoffAgent(
        agents: List<RemoteAgent>,
        quotas: Map<String, ProviderQuota>,
        currentAgentId: String?
    ): String {
        val current = agents.firstOrNull { it.id == currentAgentId }
        fun bucket(agent: RemoteAgent) = "${agent.provider}:${agent.quotaGroup.orEmpty()}"
        val currentBucket = current?.let(::bucket)

        fun score(agent: RemoteAgent): Int {
            val differentBucket = if (currentBucket != null && bucket(agent) != currentBucket) 1 else 0
            val differentAgent = if (agent.id != currentAgentId) 1 else 0
            val left = getAgentQuotaLeft(agent, quotas) ?: 50
            return differentBucket * 1000 + differentAgent * 100 + left
        }

        return agents.sortedByDescending(::score).firstOrNull()?.id.orEmpty()
    }

    fun describeSkillSource(scope: String, source: String): String = when (scope) {
        "global" -> "Genel"
        "notes" -> if (source.isNotBlank()) "Notlar · $source" else "Notlar"
        "project" -> if (source.isNotBlank()) "Proje · $source" else "Proje"
        else -> scope
    }

    fun describePairingParseError(reason: PairingPayload.Reason): String = when (reason) {
        PairingPayload.Reason.INVALID_URI -> "Bu QR kod MultiAgentTool eşleştirme kodu değil."
        PairingPayload.Reason.UNSUPPORTED_VERSION -> "Bu QR kod sürümü desteklenmiyor. Uygulamayı güncelle."
        PairingPayload.Reason.INVALID_HOST -> "QR kodda geçerli bir yerel ağ adresi yok."
        PairingPayload.Reason.INVALID_PORT -> "QR koddaki bağlantı noktası geçersiz."
        PairingPayload.Reason.INVALID_FINGERPRINT -> "QR koddaki sertifika parmak izi geçersiz."
        PairingPayload.Reason.INVALID_CODE -> "QR koddaki eşleştirme kodu geçersiz."
    }

    fun describeRemoteRefusal(code: String?, message: String): String = when (code) {
        "pairingRefused" -> "Eşleştirme reddedildi. Kodun süresi dolmuş, kullanılmış ya da başka bir telefon eşleşmiş olabilir."
        "tooManyAttempts" -> "Çok fazla başarısız deneme oldu. Bir dakika bekleyip tekrar dene."
        "invalidRequest" -> {
            val detail = message.takeIf { it.isNotBlank() && it != code } ?: code
            "İstek sunucu tarafından kabul edilmedi ($detail)."
        }
        "invalidCard" -> "Başlık ya da mesaj boş olamaz."
        "folderNotFound" -> "Çalışma klasörü kullanılamıyor. Harici disk bağlı mı?"
        "unknownList" -> "Bu liste artık yok."
        "unknownAgent" -> "Bu ajan artık ayarlarda yok."
        "contextTooLarge" -> "Projenin notları çok büyük (en fazla 400 bin karakter)."
        "noProject" -> "Projenin klasörü bulunamadı, karar kaydedilmedi."
        "invalidConnections" -> "MCP ayarları okunamadı. Bilgisayardaki mcp.json dosyasını kontrol et."
        "cardRunning" -> "Ajan bu kartta çalışıyor. Önce durdur ya da bitmesini bekle."
        "cardNotRunning" -> "Bu kartta çalışan bir ajan yok."
        "cardWithOrchestrator" -> "Bu kart orchestrator'de. Önce kartı açıp geri al."
        "cardArchived" -> "Kart arşivde. Önce arşivden çıkar."
        "noProjectFolder" -> "Orchestrator için listenin adında bir proje klasörü olmalı."
        "projectFolderMissing" -> "Kod klasörüne ulaşılamıyor. Harici disk bağlı mı?"
        "tooManyRunning" -> "Aynı anda çalışabilecek ajan sayısına ulaşıldı. Birinin bitmesini bekle."
        "folderBusy" -> "Bu klasörde başka bir ajan çalışıyor."
        "noConversation" -> "Devam edilecek bir oturum yok. Kartı bir ajana ver."
        "commandNotFound" -> "Ajanın komutu bu bilgisayarda bulunamadı."
        "approvalClosed" -> "Bu istek artık cevap beklemiyor. Yanıtın uygulanmadı."
        else -> if (code == null && message.endsWith("is not available remotely")) {
            "Bilgisayardaki uygulama bu işlemi desteklemiyor. Uygulamayı güncelleyip yeniden başlat."
        } else {
            val detail = listOfNotNull(
                code?.takeIf { it.isNotBlank() },
                message.takeIf { it.isNotBlank() && it != code }
            ).joinToString(": ").ifBlank { "bilinmeyen hata" }
            "Sunucu hatası: $detail"
        }
    }

    fun describeNetworkError(reason: NetworkFailure): String = when (reason) {
        NetworkFailure.TLS_MISMATCH -> "Sunucu sertifikası QR koddaki parmak iziyle eşleşmedi. Bağlantı güvenlik nedeniyle reddedildi."
        NetworkFailure.UNREACHABLE -> "Bilgisayara ulaşılamıyor. Aynı Wi-Fi ağında olduğundan ve masaüstünde telefon bağlantısının açık olduğundan emin ol."
        NetworkFailure.PROTOCOL_ERROR -> "Sunucudan beklenmeyen bir yanıt geldi."
    }

    fun describeCommandNetworkError(reason: NetworkFailure): String = when (reason) {
        NetworkFailure.UNREACHABLE -> "Bağlantı koptuğu için komut gönderilemedi. Yeniden bağlanınca otomatik denenmez."
        else -> describeNetworkError(reason)
    }

    fun describeInvalidAddress(): String =
        "Geçerli bir yerel ağ adresi yaz, örneğin 192.168.1.20 ya da 192.168.1.20:47821."

    fun describeCommandDisconnected(): String =
        "Sunucuya bağlı değilsin. Komut gönderilmedi; bağlantı gelince otomatik gönderilmez."

    private fun parseIsoMillis(isoTime: String): Long? = try {
        Instant.parse(isoTime).toEpochMilli()
    } catch (_: Exception) {
        null
    }
}
