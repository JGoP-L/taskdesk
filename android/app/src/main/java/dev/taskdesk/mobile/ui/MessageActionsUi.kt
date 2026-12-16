package dev.taskdesk.mobile.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.taskdesk.mobile.ChatLinks
import dev.taskdesk.mobile.Cites
import dev.taskdesk.mobile.I18n
import dev.taskdesk.mobile.MessageSpeech
import dev.taskdesk.mobile.Reactions
import dev.taskdesk.mobile.tr

/** Reads one message aloud at a time with Android TextToSpeech; toggling the same message stops it. */
class MessageSpeaker(context: Context) {
    var speakingId by mutableStateOf<String?>(null)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var queued: Pair<String, String>? = null
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            main.post { if (speakingId == utteranceId) speakingId = null }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            main.post { if (speakingId == utteranceId) speakingId = null }
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            main.post { if (speakingId == utteranceId) speakingId = null }
                        }
                    })
                    queued?.let { (id, text) ->
                        queued = null
                        speakNow(id, text)
                    }
                } else {
                    speakingId = null
                    queued = null
                }
            }
        }
    }

    fun toggle(id: String, text: String) {
        if (speakingId == id) {
            stop()
            return
        }
        stop()
        val clean = MessageSpeech.speakable(text)
        if (clean.isEmpty()) return
        speakingId = id
        if (ready) speakNow(id, clean) else queued = id to clean
    }

    private fun speakNow(id: String, clean: String) {
        val engine = tts ?: return
        runCatching { engine.language = I18n.locale }
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    fun stop() {
        queued = null
        speakingId = null
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }
}

@Composable
fun rememberMessageSpeaker(): MessageSpeaker {
    val ctx = LocalContext.current
    val speaker = remember(ctx) { MessageSpeaker(ctx) }
    DisposableEffect(speaker) {
        onDispose { speaker.shutdown() }
    }
    return speaker
}

/** Reaction chips under a message: tap to toggle your reaction, plus a quick-pick smiley menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReactionChips(
    chips: List<Reactions.Chip>,
    canReact: Boolean,
    onToggle: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    val p = LocalPalette.current
    var pickerOpen by remember { mutableStateOf(false) }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        chips.forEach { c ->
            val shape = RoundedCornerShape(50)
            Row(
                Modifier
                    .clip(shape)
                    .background(p.bubble)
                    .then(if (c.mine) Modifier.border(1.dp, p.inkFaint, shape) else Modifier)
                    .then(if (canReact) Modifier.clickable { onToggle(c.emoji, !c.mine) } else Modifier)
                    .semantics { contentDescription = tr("React with {emoji}", "emoji" to c.emoji) }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(c.emoji, fontSize = 13.sp)
                Text("${c.count}", style = MaterialTheme.typography.labelSmall, color = if (c.mine) p.ink else p.inkMuted)
            }
        }
        if (canReact) {
            Box {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(p.bubble)
                        .clickable { pickerOpen = true }
                        .semantics { contentDescription = tr("Add a reaction") }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", style = MaterialTheme.typography.labelSmall, color = p.inkFaint) // i18n-ignore
                }
                DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Reactions.QUICK_EMOJI.forEach { emoji ->
                            val on = chips.any { it.emoji == emoji && it.mine }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (on) p.surfaceStrong else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable {
                                        pickerOpen = false
                                        onToggle(emoji, !on)
                                    }
                                    .semantics { contentDescription = tr("React with {emoji}", "emoji" to emoji) }
                                    .padding(horizontal = 7.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(emoji, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Above an assistant message (web/Chat.tsx AgentCites): the part of the task it is about, and the person message it answers. */
@Composable
fun AgentCites(
    cite: Cites.Resolved,
    onJump: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (cite.on == null && cite.quote == null) return
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!cite.on.isNullOrBlank()) {
            Text(
                "↳ " + cite.on,
                style = MaterialTheme.typography.labelSmall,
                color = p.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .background(p.bubble, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        cite.quote?.let { q ->
            QuoteBlock(q, onClick = cite.sourceId?.let { id -> { onJump(id) } })
        }
    }
}

/** Dialog listing every link of the chat ("Open a link…", web/LinkPicker.tsx). */
@Composable
fun LinkPickerDialog(
    links: List<ChatLinks.Item>,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Links")) },
        text = {
            if (links.isEmpty()) {
                Text(tr("This chat has no links yet."), style = MaterialTheme.typography.bodyMedium, color = p.inkMuted)
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                    items(links, key = { it.url }) { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(item.url) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.host, style = MaterialTheme.typography.labelSmall, color = p.inkFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("↗", style = MaterialTheme.typography.bodyMedium, color = p.inkFaint) // i18n-ignore
                        }
                        HorizontalDivider(color = p.line)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}
