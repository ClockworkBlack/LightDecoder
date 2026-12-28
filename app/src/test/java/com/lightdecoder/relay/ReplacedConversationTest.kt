package com.lightdecoder.relay

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lightdecoder.archive.LocalState
import com.lightdecoder.archive.OutboxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Google Messages starts a new conversation for a person when their chat changes between RCS and
 * SMS ("TOMBSTONE_ONE_ON_ONE_SMS_CREATED"), and the old conversation then answers "not found".
 * Until 0.5.73.7 every text to them failed there, while their replies went into the new one. Now
 * the new one is found by their number, the old one's messages move into it, and the send goes again.
 */
@RunWith(AndroidJUnit4::class)
class ReplacedConversationTest {

    private lateinit var env: RelayTestEnv

    @Before
    fun setUp() {
        env = RelayTestEnv()
    }

    @After
    fun tearDown() {
        env.tearDown()
    }

    private val me = ParticipantDto(id = "me", isMe = true, number = "+15550000000")
    private val sam = ParticipantDto(id = "p-sam", name = "Sam", number = "+15551230000")

    private fun seed(id: String, ts: Long, rcs: Boolean, vararg people: ParticipantDto = arrayOf(me, sam)) {
        env.repo.upsertConversation(
            ConversationDto(id = id, name = "Sam", type = if (rcs) "RCS" else "SMS", lastMessageTs = ts, participants = people.toList(), isGroup = people.size > 2),
        )
    }

    private fun incoming(id: String, conversation: String, ts: Long) = MessageDto(
        id = id, conversationId = conversation, senderId = "p-sam", senderName = "Sam", direction = "in",
        timestampMs = ts, isOld = true, text = "hello $id",
    )

    @Test
    fun theArchiveMovesEverythingOfTheOldConversationIntoTheNewOne() {
        seed("old", 1_000, rcs = true)
        seed("new", 2_000, rcs = false)
        env.repo.upsertMessage(incoming("m1", "old", 900))
        env.repo.upsertMessage(incoming("m2", "old", 950))
        env.repo.upsertMessage(incoming("m3", "new", 1_500))
        assertEquals(2, env.repo.moveConversation("old", "new"))
        assertNull("the old one is gone", env.repo.conversation("old"))
        assertEquals(listOf("m1", "m2", "m3"), env.repo.messages("new", limit = 10).map { it.id })
        assertTrue("its search entries went with them", env.repo.search("hello").map { it.conversationId }.toSet() == setOf("new"))
        // Nothing to move a second time, nor into a conversation not stored.
        assertEquals(0, env.repo.moveConversation("old", "new"))
        seed("other", 3_000, rcs = true)
        assertEquals(0, env.repo.moveConversation("other", "missing"))
        assertEquals("other", env.repo.conversation("other")?.id)
    }

    @Test
    fun aTextToAReplacedConversationGoesInTheOneThePhoneHasNow() {
        val (manager, fake) = env.pairedManager()
        seed("old", 1_000, rcs = true)
        env.repo.upsertMessage(incoming("m1", "old", 900))
        fake.conversationFor = { numbers ->
            ConversationDto(id = "new", name = "Sam", type = "SMS", lastMessageTs = 5_000, participants = listOf(me, sam.copy(number = numbers.single())))
        }
        // The old conversation answers as Go does when the phone has no such conversation.
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val tmp = manager.sendText("old", "are you there?")
        env.eventually(manager, what = "sent again in the new conversation") { fake.sent.size == 2 }
        assertEquals(listOf("old", "new"), fake.sent.map { it.conversationId })
        assertEquals("the same message, not a new one", listOf(tmp, tmp), fake.sent.map { it.tmpId })
        assertEquals("looked up by the person's number", listOf(listOf("+15551230000")), fake.conversationsAskedFor.toList())
        env.eventually(manager, what = "accepted") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }
        assertEquals("new", env.repo.outbox(tmp)?.conversationId)
        // The thread, its history too, is the new conversation now; screens naming the old one open it.
        assertNull(env.repo.conversation("old"))
        assertTrue(env.repo.messages("new", limit = 10).any { it.id == "m1" })
        assertEquals("new", RelayPrefs.movedTo(env.context, "old"))
    }

    @Test
    fun aPictureGoesAgainTooButAGroupIsNeverLookedUpByItsNumbers() {
        val (manager, fake) = env.pairedManager()
        seed("old", 1_000, rcs = true)
        fake.conversationFor = { ConversationDto(id = "new", name = "Sam", participants = listOf(me, sam)) }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val picture = File(env.context.cacheDir, "replaced.png").apply { writeBytes(ByteArray(256) { it.toByte() }) }
        val tmp = manager.sendMedia("old", Uri.fromFile(picture), caption = null, replyToId = null)
        env.eventually(manager, what = "the picture sent again") { fake.sent.size == 2 }
        assertEquals(listOf("old", "new"), fake.sent.map { it.conversationId })
        env.eventually(manager, what = "accepted") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }

        // A group answering "not found": failed as before (asking with its numbers could start another group).
        val ann = ParticipantDto(id = "p-ann", name = "Ann", number = "+15559870000")
        seed("group", 2_000, rcs = true, me, sam, ann)
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        val asked = fake.conversationsAskedFor.size
        val toGroup = manager.sendText("group", "hello all")
        env.eventually(manager, what = "failed") { env.repo.outbox(toGroup)?.status == OutboxStatus.FAILED }
        assertEquals(asked, fake.conversationsAskedFor.size)
        assertEquals(LocalState.FAILED, env.repo.message(com.lightdecoder.archive.MessageRow.tmpMessageId(toGroup))?.localState)
        assertEquals("group", env.repo.conversation("group")?.id)
    }

    @Test
    fun sendsThatFailedBeforeAreMovedOnTheNextConnectionAndWaitForRetry() {
        val (manager, fake) = env.pairedManager()
        seed("old", 1_000, rcs = true)
        // As in 0.5.73.6: the lookup cannot be made, so the send fails "not found".
        fake.conversationFor = { throw RelayException(RelayException.PHONE_NOT_RESPONDING, "timed out") }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val tmp = manager.sendText("old", "sent on Nov 30")
        env.eventually(manager, what = "failed") { env.repo.outbox(tmp)?.status == OutboxStatus.FAILED }
        assertEquals("old", env.repo.outbox(tmp)?.conversationId)

        // The phone answers again: the next connection finds the new conversation and moves the failed send there.
        fake.conversationFor = { ConversationDto(id = "new", name = "Sam", participants = listOf(me, sam)) }
        fake.goOnline()
        env.eventually(manager, timeoutMs = 15_000, what = "moved") { env.repo.outbox(tmp)?.conversationId == "new" }
        assertEquals("nothing old goes out by itself", OutboxStatus.FAILED, env.repo.outbox(tmp)?.status)
        assertEquals(1, fake.sent.size)
        assertNull(env.repo.conversation("old"))
    }

    @Test
    fun theReplacementThePhoneAlreadyListedIsUsedWithoutAskingIt() {
        val (manager, fake) = env.pairedManager()
        seed("old", 1_000, rcs = true)
        // The phone's new SMS conversation with Sam, listed already, his number written for people.
        env.repo.upsertConversation(
            ConversationDto(id = "sms-new", name = "Sam", type = "SMS", lastMessageTs = 3_000, participants = listOf(me, sam.copy(number = "", formattedNumber = "(555) 123-0000"))),
        )
        env.repo.upsertMessage(incoming("reply", "sms-new", 2_500))
        fake.conversationFor = { throw RelayException(RelayException.NOT_FOUND, "the phone returned no conversation (status UNKNOWN)") }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val tmp = manager.sendText("old", "still there?")
        env.eventually(manager, what = "sent in the listed one") { fake.sent.size == 2 }
        assertEquals(listOf("old", "sms-new"), fake.sent.map { it.conversationId })
        assertTrue("the phone was not asked", fake.conversationsAskedFor.isEmpty())
        env.eventually(manager, what = "accepted") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }
        assertTrue(env.repo.messages("sms-new", limit = 10).any { it.id == "reply" })
        assertEquals("sms-new", RelayPrefs.movedTo(env.context, "old"))
    }

    @Test
    fun aConversationThePhoneWillNotGiveIsSentInWithWhatIsStoredHere() {
        // As in the owner's report on 0.5.73.8: the phone answers every request for the conversation,
        // and the lookup by number, with no conversation, and lists none other for the person.
        val (manager, fake) = env.pairedManager()
        env.repo.upsertConversation(
            ConversationDto(id = "old", name = "Sam", type = "RCS", lastMessageTs = 1_000, defaultOutgoingId = "6", participants = listOf(me, sam)),
        )
        fake.conversationFor = { throw RelayException(RelayException.NOT_FOUND, "the phone returned no conversation (status SUCCESS)") }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val tmp = manager.sendText("old", "hello?")
        env.eventually(manager, what = "sent with the stored conversation") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }
        assertEquals("the same conversation, tried twice", listOf("old", "old"), fake.sent.map { it.conversationId })
        assertEquals(listOf(Triple("old", "RCS", "6")), fake.conversationSeeds.toList())
        assertEquals("old", env.repo.conversation("old")?.id)

        // A second "not found" for the same message is final: no endless tries.
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        val again = manager.sendText("old", "and now?")
        env.eventually(manager, what = "failed") { env.repo.outbox(again)?.status == OutboxStatus.FAILED }
        assertEquals(4, fake.sent.size)
    }

    @Test
    fun aContactThePhoneGivesNoConversationForOpensTheOneStoredHere() {
        val (manager, fake) = env.pairedManager()
        seed("sms", 1_000, rcs = false)
        seed("rcs", 2_000, rcs = true)
        val ann = ParticipantDto(id = "p-ann", name = "Ann", number = "+15559990000")
        seed("group", 3_000, true, me, sam, ann)
        fake.goOnline()
        env.eventually(manager, what = "online") { manager.state.value.isOnline }
        // The phone's own answer comes first.
        fake.conversationFor = { ConversationDto(id = "sms", name = "Sam", type = "SMS", lastMessageTs = 1_000, participants = listOf(me, sam)) }
        assertEquals("sms", runBlocking { manager.startConversation(listOf("+15551230000"), null) })
        // None from the phone: the newest one with them here, however the contact's number is written.
        fake.conversationFor = { throw RelayException(RelayException.NOT_FOUND, "the phone returned no conversation (status SUCCESS)") }
        assertEquals("rcs", runBlocking { manager.startConversation(listOf("+15551230000"), null) })
        assertEquals("rcs", runBlocking { manager.startConversation(listOf("(555) 123-0000"), null) })
        // Someone with no conversation of their own here (a group is not it), and a new group: it says so.
        for (numbers in listOf(listOf("+15559990000"), listOf("+15551230000", "+15559990000"))) {
            val e = assertThrows(RelayException::class.java) { runBlocking { manager.startConversation(numbers, null) } }
            assertEquals(RelayException.NOT_FOUND, e.code)
        }
    }

    @Test
    fun thePhonesCopyOfAMessageSentWithTheStoredConversationTakesTheLocalCopysPlace() {
        val (manager, fake) = env.pairedManager()
        env.repo.upsertConversation(
            ConversationDto(id = "old", name = "Sam", type = "RCS", lastMessageTs = 1_000, defaultOutgoingId = "6", participants = listOf(me, sam)),
        )
        fake.conversationFor = { throw RelayException(RelayException.NOT_FOUND, "the phone returned no conversation (status SUCCESS)") }
        fake.sendAnswers += { _ -> throw RelayException(RelayException.NOT_FOUND, "conversation not found") }
        fake.goOnline()
        val tmp = manager.sendText("old", "hello?")
        env.eventually(manager, what = "sent") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }
        for ((n, conversation) in listOf("old", "other").withIndex()) {
            val key = if (n == 0) tmp else manager.sendText("old", "again").also { k ->
                env.eventually(manager, what = "sent again") { env.repo.outbox(k)?.status == OutboxStatus.SENT }
            }
            fake.emitMessage(
                MessageDto(
                    id = "phone-$n", conversationId = conversation, tmpId = key, senderId = "6", fromMe = true, direction = "out",
                    timestampMs = 9_000L + n, status = "OUTGOING_DELIVERED", transport = "RCS", text = "hello?",
                ),
            )
            env.eventually(manager, what = "the local copy replaced ($conversation)") {
                env.repo.message(com.lightdecoder.archive.MessageRow.tmpMessageId(key)) == null && env.repo.message("phone-$n") != null
            }
        }
    }

    @Test
    fun messagesThatComeWithoutTheirConversationAreKeptWhereTheyBelong() {
        val (manager, fake) = env.pairedManager()
        env.repo.upsertConversation(
            ConversationDto(id = "old", name = "Sam", type = "RCS", lastMessageTs = 1_000, defaultOutgoingId = "6", participants = listOf(me, sam)),
        )
        fake.goOnline()
        val tmp = manager.sendText("old", "hi")
        env.eventually(manager, what = "sent") { env.repo.outbox(tmp)?.status == OutboxStatus.SENT }
        // The phone's copy of it, with no conversation id: in the conversation its local copy is in.
        fake.emitMessage(MessageDto(id = "phone-1", conversationId = "", tmpId = tmp, senderId = "6", fromMe = true, direction = "out", timestampMs = 9_000, status = "OUTGOING_DELIVERED", text = "hi"))
        env.eventually(manager, what = "kept with the conversation") {
            env.repo.message("phone-1")?.conversationId == "old" && env.repo.message(com.lightdecoder.archive.MessageRow.tmpMessageId(tmp)) == null
        }
        // Sam's reply, with no conversation id: in his one-to-one conversation.
        fake.emitMessage(MessageDto(id = "reply-1", conversationId = "", senderId = "p-sam", senderName = "Sam", direction = "in", timestampMs = 9_500, text = "yes"))
        env.eventually(manager, what = "his reply kept") { env.repo.message("reply-1")?.conversationId == "old" }
        // A copy of a send with no id of its own: the local copy is marked sent, nothing waits for it.
        val second = manager.sendText("old", "again")
        env.eventually(manager, what = "sent again") { env.repo.outbox(second)?.status == OutboxStatus.SENT }
        fake.emitMessage(MessageDto(id = "", conversationId = "old", tmpId = second, senderId = "6", fromMe = true, direction = "out", timestampMs = 9_900, status = "OUTGOING_DELIVERED", text = "again"))
        env.eventually(manager, what = "marked sent") {
            env.repo.message(com.lightdecoder.archive.MessageRow.tmpMessageId(second))?.localState == LocalState.SYNCED && env.repo.outbox(second) == null
        }
    }
}
