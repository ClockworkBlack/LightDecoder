package com.lightdecoder.relay

import android.content.Context
import android.net.Uri
import com.lightdecoder.chat.AttachmentPrep
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.lightdecoder.archive.ArchiveRepository
import com.lightdecoder.archive.LocalState
import com.lightdecoder.archive.MediaCache
import com.lightdecoder.archive.MessageRow
import com.lightdecoder.archive.OutboxRow
import com.lightdecoder.archive.OutboxStatus
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream

/**
 * Messages waiting to be sent, kept in the archive's outbox_queue so they
 * survive the app being killed.
 *
 * Every send is keyed by a tmpId chosen here before anything goes to the
 * phone. The phone echoes it on the real message, which replaces the local
 * copy "tmp:<tmpId>" (see [ArchiveRepository.upsertMessage]); that is what
 * makes a retry after an interruption safe to reason about.
 *
 * Intake ([enqueueText], [enqueueMedia], [retry], [discard]) runs on one
 * thread so sends keep the order they were made in; [drain] runs on one
 * coroutine and starts sends in queue order. A text is started as soon as
 * Google has accepted the one before it, and the phone's answers (which take
 * seconds each) are waited for alongside, at most [MAX_TEXTS_IN_FLIGHT] at a
 * time: a burst of messages no longer goes out one phone round trip apart.
 * An attachment goes out alone, after what is already on its way, and what
 * follows waits for it (its caption is the next entry).
 *
 * An entry a previous run left SENDING (the app died mid-send) is looked up
 * on the phone before anything else goes out and is never sent again
 * blindly ([reconcile]). Other sends whose outcome is unknown are looked up
 * after the queue has gone out, so they never hold up new messages: a send
 * Google accepted whose
 * echo never came stops showing "sending" after [unconfirmedGiveUpMs], and a
 * send that failed with phone_not_responding, or that an unpair held while
 * it went out, is looked up too, so an echo the phone has settles it.
 *
 * Attachments are copied into app storage at intake and handed to the bridge
 * by path ([RelayBridge.sendMediaFile]): their bytes never pass through the
 * app's heap.
 */
internal class Outbox(
    private val context: Context,
    private val repo: ArchiveRepository,
    private val bridge: () -> RelayBridge,
    private val retryDelaysMs: List<Long>,
    private val canSend: () -> Boolean,
    private val gate: ArchiveGate = ArchiveGate(),
    /** How long after a send without an echo the phone is asked about it. */
    private val unconfirmedCheckMs: Long = 15_000,
    /** How long a send may go without an echo before it is shown as unconfirmed (failed). */
    private val unconfirmedGiveUpMs: Long = 3_600_000,
    /** Asks for another [drain] after this many ms (to look at unconfirmed sends again). */
    private val drainLater: (Long) -> Unit = {},
    /** Pause between the pages of one lookup on the phone. */
    private val lookupPagePauseMs: Long = 400,
    /**
     * The phone answered "not found" for a conversation: the one its person's messages are in now,
     * with everything of the old one moved there ([RelayManager.relocate]); null when there is none.
     */
    private val relocate: (String) -> String? = { null },
    /**
     * The phone answered "not found" for a conversation and none other was found for its person:
     * the bridge is given what the archive knows of it, to send in it all the same
     * ([RelayManager.reseed]). True when it was.
     */
    private val reseed: (String) -> Boolean = { false },
    /** The bridge said the link is down: stop trying until the next connection. */
    private val onOffline: () -> Unit,
) {
    /** What became of one send attempt. */
    private sealed class Verdict {
        object Sent : Verdict()

        /** Worth another try after a pause (the phone said "try again", or the upload broke off). */
        data class Retry(val reason: String) : Verdict()

        /** The link is down; the message waits for the next connection. */
        data class Offline(val reason: String) : Verdict()

        /** Will not work by trying again on its own; the user can retry or discard. */
        data class Failed(val reason: String) : Verdict()
    }

    /** Taken while an entry is claimed for sending, and by [retry] and [discard], so they never race. */
    private val claimLock = Any()

    /** Guards the stored list of unconfirmed sends (read, changed, written back). */
    private val unconfirmedLock = Any()

    /** Unconfirmed sends already looked up on the phone by this process (looked up again only to give up). */
    private val lookedUp = java.util.Collections.synchronizedSet(HashSet<String>())

    // --- intake (one thread) -----------------------------------------------------

    fun enqueueText(tmpId: String, conversationId: String, text: String, replyToId: String?, nowMs: Long) {
        repo.insertLocalOutgoing(tmpId, conversationId, text, null, null, null, replyToId, nowMs)
        repo.enqueueOutbox(
            OutboxRow(
                idempotencyKey = tmpId,
                conversationId = conversationId,
                textBody = text,
                replyToId = replyToId.orEmpty(),
                createdAt = nowMs,
            )
        )
    }

    /**
     * Copies the attachment into app storage first, so the send (and any
     * retry, even after a restart) no longer depends on the Uri's grant. An
     * attachment that cannot be read, or is over [MAX_ATTACHMENT_BYTES], is
     * queued as failed so the user sees it and can discard it.
     */
    fun enqueueMedia(tmpId: String, conversationId: String, uri: Uri, caption: String?, replyToId: String?, nowMs: Long) {
        val file = MediaCache.outboxFile(context, tmpId)
        var name = displayName(uri)
        var mime = mimeOf(uri, name)
        val error = copyCapped(uri, file)
        if (error != null) {
            file.delete()
        } else {
            // Its real type and a name to match, by what it holds: a picture shared as
            // "share_123.tmp" with no type reached the other phone as a file it could not open.
            com.lightdecoder.chat.AttachmentType.settle(file, mime, name).let {
                if (it.mime != mime || it.name != name) RelayLog.add(context, "Attachment relabelled by its content: ${it.mime.ifEmpty { "unknown type" }}")
                mime = it.mime
                name = it.name
            }
            // HEIC becomes JPEG (or PNG), a huge photo is scaled down: what every phone can show.
            // An SMS/MMS conversation (anything not known to be RCS) takes only small pictures.
            val rcs = runCatching { repo.conversation(conversationId)?.isRcs }.getOrNull() == true
            val before = file.length()
            val prepared = AttachmentPrep.prepare(file, mime, name, if (rcs) AttachmentPrep.LARGE else AttachmentPrep.MMS)
            prepared?.let {
                mime = it.mime
                name = it.name
            }
            RelayLog.add(
                context,
                "Attachment queued: ${mime.ifEmpty { "unknown type" }}, ${before / 1024} KB" +
                    (if (prepared != null) " -> ${file.length() / 1024} KB" else " (sent as it is)") +
                    ", ${if (rcs) "RCS chat" else "SMS/MMS conversation"}",
            )
        }
        val text = caption?.trim().orEmpty()
        repo.insertLocalOutgoing(tmpId, conversationId, text, file.path, mime, name, replyToId, nowMs)
        repo.enqueueOutbox(
            OutboxRow(
                idempotencyKey = tmpId,
                conversationId = conversationId,
                textBody = text,
                mediaLocalPath = file.path,
                mediaMime = mime,
                mediaName = name,
                replyToId = replyToId.orEmpty(),
                status = if (error == null) OutboxStatus.PENDING else OutboxStatus.FAILED,
                lastError = error.orEmpty(),
                createdAt = nowMs,
            )
        )
        if (error != null) repo.setLocalState(tmpId, LocalState.FAILED, error)
    }

    /** Puts a failed send back in the queue. False if there is nothing failed to retry. */
    fun retry(tmpId: String): Boolean = synchronized(claimLock) {
        val row = repo.outbox(tmpId) ?: return false
        if (row.status != OutboxStatus.FAILED) return false
        repo.setLocalState(tmpId, LocalState.PENDING)
        repo.updateOutbox(tmpId, OutboxStatus.PENDING)
        true
    }

    /**
     * Drops a send that has not gone out, with its local copy and attachment.
     * One being sent right now is left alone (its outcome is about to be known).
     */
    fun discard(tmpId: String): Boolean = synchronized(claimLock) {
        val row = repo.outbox(tmpId)
        if (row?.status == OutboxStatus.SENDING) return false
        if (row != null) repo.deleteOutbox(tmpId)
        repo.applyDeletion(MessageRow.tmpMessageId(tmpId))
        deleteCopy(tmpId)
        true
    }

    /**
     * After unpairing: nothing queued under the old pairing goes out by
     * itself once a pairing exists again. Conversation ids are only
     * meaningful on the phone they came from (another phone can have a
     * different person behind the same id), so each send waits as failed for
     * the user to retry or discard. An entry being sent right now is
     * included: its sender only puts back entries that are still SENDING,
     * and marks one Google accepted meanwhile [UNCONFIRMED] ([markSent]).
     */
    fun holdAll(reason: String) = synchronized(claimLock) {
        for (row in repo.pendingOutbox()) {
            repo.setLocalState(row.idempotencyKey, LocalState.FAILED, reason)
            repo.updateOutbox(row.idempotencyKey, OutboxStatus.FAILED, error = reason)
        }
    }

    /**
     * A failed send whose outcome is unknown (phone_not_responding, or held
     * by an unpair while it went out): look it up on the phone at the next
     * drain after [unconfirmedCheckMs], as an interrupted one is, so its echo
     * clears it if the phone has it.
     */
    private fun planLookup(key: String) {
        synchronized(unconfirmedLock) {
            RelayPrefs.setLookupSends(context, RelayPrefs.lookupSends(context) + (key to System.currentTimeMillis()))
        }
        drainLater(unconfirmedCheckMs + RECHECK_SLACK_MS)
    }

    /** The sends of [planLookup] still waiting as failed; forgets the ones that are settled (sent, retried, discarded). */
    private fun pruneLookups(): Map<String, Long> = synchronized(unconfirmedLock) {
        val all = RelayPrefs.lookupSends(context)
        val waiting = all.filterKeys { key ->
            repo.outbox(key)?.status == OutboxStatus.FAILED && repo.message(MessageRow.tmpMessageId(key)) != null
        }
        if (waiting != all) RelayPrefs.setLookupSends(context, waiting)
        waiting
    }

    private fun forgetLookups(keys: Set<String>) {
        if (keys.isEmpty()) return
        synchronized(unconfirmedLock) {
            val all = RelayPrefs.lookupSends(context)
            if (all.keys.any { it in keys }) RelayPrefs.setLookupSends(context, all - keys)
        }
    }

    // --- sending (one coroutine) --------------------------------------------------

    /** How a text's start went: on its way to the phone, or already settled. */
    private sealed class Start {
        class Posted(val row: OutboxRow, val pending: RelayBridge.PendingSend) : Start()

        /** Nothing to wait for; [keepGoing] is false when the link went down. */
        class Settled(val keepGoing: Boolean) : Start()
    }

    /**
     * Sends queued messages in queue order for as long as the link can send:
     * each text as soon as Google accepted the one before it, the phone's
     * answers collected alongside; an attachment alone.
     */
    suspend fun drain(): Unit = coroutineScope {
        if (!canSend()) return@coroutineScope
        // Found SENDING before this drain sent anything: a previous run was interrupted mid-send.
        val interrupted = repo.pendingOutbox()
            .filter { it.status == OutboxStatus.SENDING }
            .mapTo(HashSet()) { it.idempotencyKey }
        // Those are looked up before anything goes out: sending one again blindly could deliver it twice.
        if (interrupted.isNotEmpty() && !reconcile(interrupted, others = false)) return@coroutineScope
        val tried = HashSet<String>()
        val inFlight = ArrayDeque<Deferred<Boolean>>()
        var online = true
        suspend fun collect(all: Boolean) {
            while (inFlight.isNotEmpty() && (all || inFlight.first().isCompleted)) {
                if (!inFlight.removeFirst().await()) online = false
            }
        }
        while (online && canSend()) {
            collect(all = false)
            if (!online) break
            if (inFlight.size >= MAX_TEXTS_IN_FLIGHT) {
                if (!inFlight.removeFirst().await()) online = false
                continue
            }
            val row = repo.pendingOutbox().firstOrNull { it.idempotencyKey !in tried } ?: break
            val key = row.idempotencyKey
            tried.add(key)
            if (isMedia(row) || key in interrupted) {
                // Alone, after what is already on its way.
                collect(all = true)
                if (!online || !canSend()) break
                if (!sendOne(row, key in interrupted)) online = false
                continue
            }
            when (val started = startText(row)) {
                is Start.Posted -> inFlight.addLast(async(Dispatchers.IO) { finishText(started) })
                is Start.Settled -> if (!started.keepGoing) online = false
            }
        }
        collect(all = true)
        // Sends whose outcome is still unknown, now that nothing new waits behind them.
        if (online && canSend()) reconcile(emptySet(), others = true)
    }

    /**
     * Claims a text and starts it: returns once Google accepted it (the
     * phone's answer comes in [finishText]), or settled when it did not get
     * that far.
     */
    private suspend fun startText(queued: OutboxRow): Start {
        val key = queued.idempotencyKey
        val row = claim(key, interrupted = false) ?: return Start.Settled(keepGoing = true)
        repo.updateOutbox(key, OutboxStatus.SENDING, attemptsDelta = 1)
        val pending = try {
            bridge().startText(row.conversationId, key, row.textBody, row.replyToId.ifEmpty { null })
        } catch (e: RelayException) {
            noteNotFound(e)
            return Start.Settled(settle(row, verdictFor(e.code), System.currentTimeMillis()))
        }
        return Start.Posted(row, pending)
    }

    /** Waits for the phone's answer to a started text and acts on it. False if the link went down. */
    private suspend fun finishText(started: Start.Posted): Boolean {
        val verdict = try {
            verdictOf(started.pending.await())
        } catch (e: RelayException) {
            verdictFor(e.code)
        }
        return settle(started.row, verdict, System.currentTimeMillis())
    }

    /**
     * Asks the phone about sends whose outcome is unknown: [interrupted]
     * entries, and accepted sends without an echo for [unconfirmedCheckMs].
     * Their conversations are paged back from the newest message to when
     * they were sent ([lookUpEchoes]); an echo found there (with its tmpId)
     * replaces the local copy, which retires the entry. Sends still
     * unconfirmed after [unconfirmedGiveUpMs] are marked failed
     * ("unconfirmed") for the user to retry or discard, but only once the
     * phone has answered the lookup: one it did not answer says nothing
     * about them. A late echo still clears them. Returns false if the link
     * went down.
     */
    private suspend fun reconcile(interrupted: Set<String>, others: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val unconfirmed = pruneUnconfirmed()
        // [others] false: only the interrupted entries are looked up (before the queue goes out).
        val giveUp = if (others) unconfirmed.filterValues { now - it >= unconfirmedGiveUpMs }.keys else emptySet()
        // Failed with an unknown outcome: asked until the phone answers once.
        val lookups = if (others) pruneLookups().filterValues { now - it >= unconfirmedCheckMs }.keys else emptySet()
        val ask = (if (others) unconfirmed.filter { (key, sentAt) ->
            key in giveUp || (now - sentAt >= unconfirmedCheckMs && key !in lookedUp)
        }.keys else emptySet()) + interrupted + lookups
        val byConversation = LinkedHashMap<String, MutableMap<String, Long>>()
        for (key in ask) {
            val row = repo.outbox(key) ?: continue
            // When it was sent, as far as known (an interrupted one: no later than now, no earlier than queued).
            byConversation.getOrPut(row.conversationId) { HashMap() }[key] = unconfirmed[key] ?: row.createdAt
        }
        val answered = HashSet<String>()
        for ((conversationId, keys) in byConversation) {
            if (!canSend()) return false
            try {
                lookUpEchoes(conversationId, keys.keys, keys.values.min() - ECHO_CLOCK_SLACK_MS)
                answered += keys.keys
            } catch (e: RelayException) {
                if (verdictFor(e.code) is Verdict.Offline) {
                    onOffline()
                    return false
                }
                // Unanswered: interrupted entries wait for the user below, unconfirmed ones stay as they are.
                RelayLog.add(context, "Could not check sends with the phone: ${e.code}")
            }
        }
        // Asked once each, answered or not (a phone that does not answer is not asked on every drain);
        // only the give-up time asks again, and then until it gets an answer.
        lookedUp.addAll(ask - lookups)
        // A failed send's lookup is done once the phone answered (its echo, if found, replaced it).
        forgetLookups(lookups.filterTo(HashSet()) { it in answered })
        var gaveUp = 0
        for (key in giveUp) {
            if (key !in answered) continue
            val held = synchronized(claimLock) {
                if (repo.outbox(key)?.status != OutboxStatus.SENT || repo.message(MessageRow.tmpMessageId(key)) == null) {
                    false
                } else {
                    repo.setLocalState(key, LocalState.FAILED, UNCONFIRMED)
                    repo.updateOutbox(key, OutboxStatus.FAILED, error = UNCONFIRMED)
                    true
                }
            }
            if (held) gaveUp++
        }
        if (gaveUp > 0) RelayLog.add(context, "$gaveUp sent message(s) never confirmed by the phone")
        pruneUnconfirmed()
        return true
    }

    /**
     * Pages back through a conversation, from its newest message, until the
     * echoes of [keys] are found, or the pages reach [notBefore] (before any
     * of them can have been sent), or the conversation's start, or
     * [LOOKUP_PAGES] pages. Only the echoes are stored: a partial page of
     * what the phone has would look like the archive is up to date, while
     * the conversation's catch-up still has a gap to fill below it. Throws
     * [RelayException] if the phone did not answer.
     */
    private suspend fun lookUpEchoes(conversationId: String, keys: Set<String>, notBefore: Long) {
        val missing = HashSet(keys)
        var cursor: Cursor? = null
        repeat(LOOKUP_PAGES) { index ->
            if (index > 0) delay(lookupPagePauseMs)
            val since = gate.epoch()
            val page = bridge().fetchMessages(conversationId, LOOKUP_PAGE, cursor)
            val echoes = page.messages.filter { it.tmpId.isNotEmpty() && it.tmpId in missing }
            if (echoes.isNotEmpty()) {
                gate.ifCurrent(since) { repo.upsertMessages(echoes) }
                echoes.forEach { missing.remove(it.tmpId) }
            }
            val reachedStart = page.messages.isEmpty() || page.cursor == null
            if (missing.isEmpty() || reachedStart || page.messages.any { it.timestampMs < notBefore }) return
            cursor = page.cursor
        }
    }

    /**
     * The unconfirmed sends still waiting for their echo; forgets the ones
     * that are settled. A send recorded SENT whose entry here was lost (the
     * app died before it reached the disk) is taken in again, as sent now,
     * so it is still looked up and given up on.
     */
    private fun pruneUnconfirmed(): Map<String, Long> {
        val adopted: Int
        val waiting = synchronized(unconfirmedLock) {
            val all = RelayPrefs.unconfirmedSends(context)
            val sent = repo.sentOutboxKeys().toSet()
            val now = System.currentTimeMillis()
            val orphans = sent - all.keys
            adopted = orphans.size
            val waiting = all.filterKeys { it in sent } + orphans.associateWith { now }
            if (waiting != all) {
                RelayPrefs.setUnconfirmedSends(context, waiting)
                lookedUp.retainAll(waiting.keys)
            }
            waiting
        }
        if (adopted > 0) {
            RelayLog.add(context, "$adopted sent message(s) were missing from the list waiting for the phone")
            drainLater(unconfirmedCheckMs + RECHECK_SLACK_MS)
            drainLater(unconfirmedGiveUpMs + RECHECK_SLACK_MS)
        }
        return waiting
    }

    /** Google accepted this send but the phone's echo has not arrived yet. */
    private fun awaitEcho(key: String) {
        val now = System.currentTimeMillis()
        synchronized(unconfirmedLock) {
            if (repo.outbox(key)?.status != OutboxStatus.SENT) return
            RelayPrefs.setUnconfirmedSends(context, RelayPrefs.unconfirmedSends(context) + (key to now))
        }
        drainLater(unconfirmedCheckMs + RECHECK_SLACK_MS)
        drainLater(unconfirmedGiveUpMs + RECHECK_SLACK_MS)
    }

    /** Sends one entry whole (waiting for the phone). Returns false when the link went down and draining should stop. */
    private suspend fun sendOne(queued: OutboxRow, interrupted: Boolean): Boolean {
        val key = queued.idempotencyKey
        val row = claim(key, interrupted) ?: return true
        attachmentProblem(row)?.let { problem ->
            // Otherwise the entry would stay SENDING and stall the queue behind it.
            fail(row, problem)
            return true
        }
        repo.updateOutbox(key, OutboxStatus.SENDING, attemptsDelta = 1)
        val startedAt = System.currentTimeMillis()
        return settle(row, attempt(row), startedAt)
    }

    /**
     * Acts on a send's [first] verdict. A retry sends it again whole, after
     * the pause, as long as it takes (up to [retryDelaysMs]). Returns false
     * when the link went down and draining should stop.
     */
    private suspend fun settle(row: OutboxRow, first: Verdict, firstStartedAt: Long): Boolean {
        val key = row.idempotencyKey
        var verdict = first
        var startedAt = firstStartedAt
        var attempt = 0
        while (true) {
            when (verdict) {
                Verdict.Sent -> {
                    if (isMedia(row)) {
                        RelayLog.add(
                            context,
                            "Google accepted an attachment (${row.mediaMime.ifEmpty { "unknown type" }}, " +
                                "${File(row.mediaLocalPath).length() / 1024} KB) in ${(System.currentTimeMillis() - startedAt) / 1000} s; " +
                                "waiting for the phone to send it",
                        )
                    }
                    if (markSent(row)) awaitEcho(key)
                    return true
                }
                is Verdict.Retry -> {
                    if (attempt >= retryDelaysMs.size) {
                        fail(row, verdict.reason)
                        return true
                    }
                    RelayLog.add(context, "Send of a ${kindOf(row)} failed (${verdict.reason}), retrying")
                    delay(retryDelaysMs[attempt])
                    attempt++
                    // The phone may have sent it after all (an upload or
                    // response that broke off): its echo replaced the local
                    // copy during the pause, and sending again would
                    // deliver it twice.
                    if (alreadyArrived(key)) return true
                    // Held by unpairing during the pause: it waits for the user now.
                    if (repo.outbox(key)?.status != OutboxStatus.SENDING) return true
                    if (!canSend()) {
                        requeue(row, verdict.reason)
                        return false
                    }
                    repo.updateOutbox(key, OutboxStatus.SENDING, attemptsDelta = 1)
                    startedAt = System.currentTimeMillis()
                    verdict = attempt(row)
                }
                is Verdict.Offline -> {
                    requeue(row, verdict.reason)
                    onOffline()
                    return false
                }
                is Verdict.Failed -> {
                    fail(row, verdict.reason)
                    return true
                }
            }
        }
    }

    /**
     * Marks an entry SENDING, or returns null if there is nothing to send.
     *
     * An entry found SENDING was interrupted mid-send (the app died). If its
     * local copy "tmp:<key>" is gone, the phone's echo already replaced it:
     * the message went out, so it is not sent again. The same holds for a
     * PENDING entry whose local copy is gone (the echo of an earlier attempt).
     *
     * An [interrupted] entry whose copy is still there after [reconcile]
     * looked on the phone may still have gone out (Google accepted it just
     * before the app died, and the echo is late or lost). Sending it again
     * could deliver it twice, so it waits as failed ("interrupted") for the
     * user, like a send the phone did not answer; a late echo still clears it.
     */
    private fun claim(key: String, interrupted: Boolean): OutboxRow? = synchronized(claimLock) {
        val row = repo.outbox(key) ?: return null
        if (row.status != OutboxStatus.PENDING && row.status != OutboxStatus.SENDING) return null
        if (repo.message(MessageRow.tmpMessageId(key)) == null) {
            repo.deleteOutbox(key)
            deleteCopy(key)
            if (row.status == OutboxStatus.SENDING) RelayLog.add(context, "Interrupted send had already arrived")
            return null
        }
        if (interrupted && row.status == OutboxStatus.SENDING) {
            repo.setLocalState(key, LocalState.FAILED, INTERRUPTED)
            repo.updateOutbox(key, OutboxStatus.FAILED, error = INTERRUPTED)
            RelayLog.add(context, "Interrupted send of a ${kindOf(row)} waits for the user")
            return null
        }
        repo.updateOutbox(key, OutboxStatus.SENDING)
        repo.setLocalState(key, LocalState.SENDING)
        row
    }

    /**
     * Records that Google accepted the send. That removes the entry at once
     * if the echo already arrived; otherwise the echo removes it, and the
     * local copy stays "sending" until then. Returns whether it now waits for
     * its echo.
     *
     * An entry [holdAll] failed while it was being sent (an unpair) went out
     * all the same: it is marked [UNCONFIRMED], not left showing a reason
     * that says it was never sent, so a retry asks the user first. A late
     * echo still clears it.
     */
    private fun markSent(row: OutboxRow): Boolean {
        val key = row.idempotencyKey
        val held = synchronized(claimLock) {
            when (repo.outbox(key)?.status) {
                OutboxStatus.SENDING -> {
                    repo.updateOutbox(key, OutboxStatus.SENT)
                    return true
                }
                OutboxStatus.FAILED -> if (repo.message(MessageRow.tmpMessageId(key)) == null) {
                    repo.deleteOutbox(key)
                    deleteCopy(key)
                    false
                } else {
                    repo.setLocalState(key, LocalState.FAILED, UNCONFIRMED)
                    repo.updateOutbox(key, OutboxStatus.FAILED, error = UNCONFIRMED)
                    planLookup(key)
                    true
                }
                // Gone: the archive was deleted meanwhile.
                else -> false
            }
        }
        if (held) RelayLog.add(context, "A ${kindOf(row)} held while it was being sent went out; it waits as unconfirmed")
        return false
    }

    /**
     * True if the local copy "tmp:<key>" is gone, i.e. the phone's echo
     * replaced it: the entry and its attachment copy are then forgotten.
     */
    private fun alreadyArrived(key: String): Boolean = synchronized(claimLock) {
        if (repo.message(MessageRow.tmpMessageId(key)) != null) return false
        repo.deleteOutbox(key)
        deleteCopy(key)
        true
    }

    private fun attempt(row: OutboxRow): Verdict {
        val result = try {
            if (isMedia(row)) {
                // The bridge reads the file itself (at most 100 MB, as checked at intake).
                bridge().sendMediaFile(
                    row.conversationId, row.idempotencyKey, row.mediaLocalPath,
                    row.mediaName.ifEmpty { "attachment" }, row.mediaMime,
                    row.textBody.ifBlank { null }, row.replyToId.ifEmpty { null },
                )
            } else {
                bridge().sendText(row.conversationId, row.idempotencyKey, row.textBody, row.replyToId.ifEmpty { null })
            }
        } catch (e: RelayException) {
            noteNotFound(e)
            return verdictFor(e.code)
        } catch (e: OutOfMemoryError) {
            return Verdict.Failed(RelayException.TOO_LARGE)
        }
        return verdictOf(result)
    }

    /** What the bridge said with a "not found" (its fixed words, such as "conversation not found"), for the problem report. */
    private fun noteNotFound(e: RelayException) {
        if (e.code == RelayException.NOT_FOUND && !e.message.isNullOrBlank()) RelayLog.add(context, "The phone said: ${e.message!!.take(80)}")
    }

    private fun verdictOf(result: SendResult): Verdict {
        return when {
            result.ok -> Verdict.Sent
            // The connector's transient statuses: the phone asks to try again.
            result.status in TRANSIENT_STATUSES -> Verdict.Retry(result.status)
            else -> Verdict.Failed(result.status.ifEmpty { result.code.ifEmpty { RelayException.SEND_FAILED } })
        }
    }

    private fun verdictFor(code: String): Verdict = when (code) {
        RelayException.NOT_CONNECTED, RelayException.CONNECTION_CLOSED, RelayException.NOT_PAIRED,
        RelayException.LOGGED_OUT, RelayException.COOKIES_INVALID -> Verdict.Offline(code)
        // Upload broke off, or something unexpected: worth the connector's retries.
        RelayException.SEND_FAILED, RelayException.INTERNAL -> Verdict.Retry(code)
        // phone_not_responding: Google accepted it and the phone may still send
        // it later. Not retried automatically (that could send it twice); if
        // the phone does send it, its echo clears the failure.
        else -> Verdict.Failed(code)
    }

    // The message's state is written before the queue entry's in requeue() and
    // fail(), so whoever sees the entry's new status also sees the message's.

    private fun requeue(row: OutboxRow, reason: String) = synchronized(claimLock) {
        // Only an entry still being sent goes back: [holdAll] may have failed it meanwhile.
        if (repo.outbox(row.idempotencyKey)?.status != OutboxStatus.SENDING) return
        repo.setLocalState(row.idempotencyKey, LocalState.PENDING)
        repo.updateOutbox(row.idempotencyKey, OutboxStatus.PENDING, error = reason)
    }

    /** Marks a send failed for the user to retry or discard. If the phone already has it, just forgets it. */
    private fun fail(row: OutboxRow, reason: String) {
        val key = row.idempotencyKey
        // The phone replaced the conversation (RCS and SMS): sent again in the one it has now, once.
        if (reason == RelayException.NOT_FOUND && (relocated(row) || reseeded(row))) return
        synchronized(claimLock) {
            if (repo.message(MessageRow.tmpMessageId(key)) == null) {
                repo.deleteOutbox(key)
                deleteCopy(key)
                return
            }
            repo.setLocalState(key, LocalState.FAILED, reason)
            repo.updateOutbox(key, OutboxStatus.FAILED, error = reason)
        }
        RelayLog.add(context, "Send of a ${kindOf(row)} failed: $reason")
        // Google accepted it and the phone may have sent it after all: ask the phone later.
        if (reason == RelayException.PHONE_NOT_RESPONDING) planLookup(key)
    }

    /**
     * [row]'s conversation is gone from the phone: if [relocate] finds the one its person is in now
     * (the entry moved there with it), the entry waits to go again, and another drain is asked for.
     * False when there is no other conversation to send it in.
     */
    private fun relocated(row: OutboxRow): Boolean {
        val into = try {
            relocate(row.conversationId)
        } catch (e: Exception) {
            null
        } ?: return false
        val key = row.idempotencyKey
        synchronized(claimLock) {
            val now = repo.outbox(key) ?: return true
            if (now.conversationId != into || now.status != OutboxStatus.SENDING) return false
            repo.setLocalState(key, LocalState.PENDING)
            repo.updateOutbox(key, OutboxStatus.PENDING, error = RelayException.NOT_FOUND)
        }
        RelayLog.add(context, "Send of a ${kindOf(row)} goes again, in the conversation the phone has now")
        drainLater(0)
        return true
    }

    /** Sends given one more try with the archive's copy of their conversation ([reseeded]): never a second. */
    private val reseededKeys = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * [row]'s conversation is one the phone will not give and has no other for its person: the
     * bridge is given the archive's copy of it ([reseed]) and the entry goes once more. False when
     * it was tried that way already, or there is nothing to give.
     */
    private fun reseeded(row: OutboxRow): Boolean {
        val key = row.idempotencyKey
        if (!reseededKeys.add(key)) return false
        val given = try {
            reseed(row.conversationId)
        } catch (e: Exception) {
            false
        }
        if (!given) return false
        synchronized(claimLock) {
            val now = repo.outbox(key) ?: return true
            if (now.status != OutboxStatus.SENDING) return false
            repo.setLocalState(key, LocalState.PENDING)
            repo.updateOutbox(key, OutboxStatus.PENDING, error = RelayException.NOT_FOUND)
        }
        RelayLog.add(context, "Send of a ${kindOf(row)} goes again, with the conversation as stored here")
        drainLater(0)
        return true
    }

    /** Why a media entry's attachment cannot be sent (gone, empty, too large); null if it can, or for text. */
    private fun attachmentProblem(row: OutboxRow): String? {
        if (!isMedia(row)) return null
        val file = File(row.mediaLocalPath)
        return when {
            row.mediaLocalPath.isEmpty() || !file.isFile || file.length() == 0L -> "attachment_missing"
            file.length() > MAX_ATTACHMENT_BYTES -> RelayException.TOO_LARGE
            else -> null
        }
    }

    private fun isMedia(row: OutboxRow) = row.mediaLocalPath.isNotEmpty() || row.mediaName.isNotEmpty()

    private fun kindOf(row: OutboxRow) = if (isMedia(row)) "attachment" else "message"

    private fun deleteCopy(tmpId: String) {
        MediaCache.outboxFile(context, tmpId).delete()
    }

    // --- reading the attachment -----------------------------------------------------

    /** Copies [uri] into [target]; returns an error code, or null on success. */
    private fun copyCapped(uri: Uri, target: File): String? = try {
        val input = context.contentResolver.openInputStream(uri) ?: return "attachment_unreadable"
        input.use { stream ->
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_ATTACHMENT_BYTES) return RelayException.TOO_LARGE
                    out.write(buffer, 0, n)
                }
                if (total == 0L) return "attachment_unreadable"
            }
        }
        null
    } catch (e: SecurityException) {
        "attachment_unreadable"
    } catch (e: java.io.IOException) {
        "attachment_unreadable"
    }

    private fun displayName(uri: Uri): String {
        val fromProvider = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        return (fromProvider ?: uri.lastPathSegment).orEmpty()
            .substringAfterLast('/')
            .filterNot { it.isISOControl() }
            .take(120)
            .ifBlank { "attachment" }
    }

    private fun mimeOf(uri: Uri, name: String): String {
        val fromProvider = try {
            context.contentResolver.getType(uri)
        } catch (e: Exception) {
            null
        }
        if (!fromProvider.isNullOrBlank()) return fromProvider
        val extension = name.substringAfterLast('.', "").lowercase()
        // Some Android versions call .m4a audio/mpeg (MP3): Google would label a voice message wrongly.
        if (extension == "m4a") return "audio/mp4"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension).orEmpty()
    }

    companion object {
        /** Attachments larger than this are refused (the Go side refuses them too). */
        const val MAX_ATTACHMENT_BYTES = 100L * 1024 * 1024

        /** Content-free reasons a send waits for the user. */
        const val INTERRUPTED = "interrupted"
        const val UNCONFIRMED = "unconfirmed"

        /**
         * The reasons (stored as the failed local copy's [MessageRow.errorText])
         * after which the message may have reached the phone, so a retry could
         * send it twice:
         *  - [INTERRUPTED]: the app died mid-send and the phone, asked, did
         *    not show the message (or did not answer);
         *  - [UNCONFIRMED]: Google accepted the send, but the phone's echo
         *    never came;
         *  - [RelayException.PHONE_NOT_RESPONDING]: the link broke off or
         *    timed out after the send went out to Google (the phone may still
         *    send it from Google's queue).
         *
         * None of them is retried by the outbox on its own; a late echo
         * still replaces the local copy. Every other reason on a failed send
         * means it did not go out (the phone or Google refused it, or it
         * never left this device).
         */
        val OUTCOME_UNKNOWN_REASONS: Set<String> = setOf(INTERRUPTED, UNCONFIRMED, RelayException.PHONE_NOT_RESPONDING)

        /**
         * True for a send this app gave up on whose outcome is unknown: it
         * may have been sent ("not confirmed by your phone"), so the user
         * should confirm before retrying. False for a send that definitely
         * did not go out, and for anything that is not a failed local send.
         */
        fun outcomeUnknown(row: MessageRow): Boolean =
            row.localState == LocalState.FAILED && row.tmpId.isNotEmpty() && row.errorText in OUTCOME_UNKNOWN_REASONS

        /** Messages per page, and at most this many pages, when looking for echoes. */
        private const val LOOKUP_PAGE = Backfill.PAGE_SIZE
        private const val LOOKUP_PAGES = 10

        /**
         * An echo carries the phone's time, which can be a little off this
         * device's (and the phone may send just before Google's answer comes
         * back): lookups page this much further back than the send.
         */
        private const val ECHO_CLOCK_SLACK_MS = 10 * 60 * 1000L
        private const val RECHECK_SLACK_MS = 1_000L

        private val TRANSIENT_STATUSES = setOf("FAILURE_2", "FAILURE_3")

        /** Texts Google has accepted whose phone answer is still awaited, at most. */
        internal const val MAX_TEXTS_IN_FLIGHT = 6
    }
}
