package com.bitchat.android.ui

import com.bitchat.android.model.BitchatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class PertoExtrasTest {

    private var clock = 1_700_000_000_000L
    private fun msg(sender: String, content: String) =
        BitchatMessage(sender = sender, content = content, timestamp = Date(clock.also { clock += 1_000 }))

    @Test
    fun `reaction text round trips and points at the original message`() {
        val text = PertoMessageCodec.reaction("❤️", "bom dia")
        val parsed = PertoMessageCodec.parseReaction(text)
        assertNotNull(parsed)
        assertEquals("❤️", parsed!!.emoji)
        assertEquals(PertoMessageCodec.keyOf("bom dia"), parsed.key)
    }

    @Test
    fun `reactions are hidden and grouped under their message, one per person`() {
        val original = msg("ana", "bom dia")
        val r1 = msg("bia", PertoMessageCodec.reaction("❤️", "bom dia"))
        val r2 = msg("caio", PertoMessageCodec.reaction("❤️", "bom dia"))
        val r3 = msg("bia", PertoMessageCodec.reaction("😂", "bom dia"))
        val extras = PertoExtras.build(listOf(original, r1, r2, r3))

        assertEquals(setOf(r1.id, r2.id, r3.id), extras.hiddenIds)
        val reactions = extras.reactions[original.id]!!
        assertEquals(setOf("caio"), reactions["❤️"])
        assertEquals(setOf("bia"), reactions["😂"])
    }

    @Test
    fun `poll round trips and the last vote of each person counts`() {
        val text = PertoMessageCodec.poll("a1b2c3", "Almoço onde?", listOf("Pizza", "Sushi", "Feira"))
        val poll = PertoMessageCodec.parsePoll(text)!!
        assertEquals("Almoço onde?", poll.question)
        assertEquals(listOf("Pizza", "Sushi", "Feira"), poll.options)

        val pollMsg = msg("ana", text)
        val v1 = msg("bia", PertoMessageCodec.vote(poll, 0))
        val v2 = msg("caio", PertoMessageCodec.vote(poll, 1))
        val v3 = msg("bia", PertoMessageCodec.vote(poll, 2))
        val extras = PertoExtras.build(listOf(pollMsg, v1, v2, v3))

        assertEquals(poll, extras.polls[pollMsg.id])
        assertEquals(mapOf("bia" to 2, "caio" to 1), extras.votes["a1b2c3"])
        assertTrue(pollMsg.id !in extras.hiddenIds)
        assertEquals(setOf(v1.id, v2.id, v3.id), extras.hiddenIds)
    }

    @Test
    fun `ordinary messages are left alone`() {
        assertNull(PertoMessageCodec.parseReaction("oi [r:zz]"))
        assertNull(PertoMessageCodec.parsePoll("📊 só uma pergunta"))
        assertNull(PertoMessageCodec.preview("tudo bem?"))
        assertTrue(PertoExtras.build(listOf(msg("ana", "tudo bem?"))).hiddenIds.isEmpty())
    }

    @Test
    fun `profile emoji is split from the name`() {
        assertEquals("🌻" to "Ana", splitProfileEmoji("🌻 Ana"))
        assertEquals(null to "Ana", splitProfileEmoji("Ana"))
        assertEquals("❤️" to "Bia Souza", splitProfileEmoji("❤️ Bia Souza"))
    }
}
