package com.bitchat.android.ui

import com.bitchat.android.model.BitchatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

/** Os formatos de texto dos recursos novos do Perto (respostas, edições, Mural e diversão). */
class PertoFeaturesTest {

    private var clock = 1_700_000_000_000L
    private fun msg(sender: String, content: String) =
        BitchatMessage(sender = sender, content = content, timestamp = Date(clock.also { clock += 1_000 }))

    @Test
    fun `reply keeps the body and points at the quoted message`() {
        val original = msg("ana", "vamos às 18h?")
        val text = PertoCodec.reply(original, original.content, "pode ser")
        val r = PertoCodec.parseReply(text)
        assertNotNull(r)
        assertEquals("ana", r!!.sender)
        assertEquals("pode ser", r.body)
        assertEquals(PertoMessageCodec.keyOf(original.content), r.key)
        assertEquals("pode ser", PertoCodec.displayText(text))
    }

    @Test
    fun `edit replaces the text only for the same author`() {
        val original = msg("ana", "chego 19h")
        val edit = msg("ana", PertoCodec.edit(original.content, "chego 20h"))
        val fake = msg("bia", PertoCodec.edit(original.content, "não vou"))
        val view = PertoView.build(listOf(original, edit, fake), emptySet(), 0L)
        assertEquals(1, view.visible.size)
        assertEquals("chego 20h", view.visible.single().content)
        assertTrue(original.id in view.edited)
    }

    @Test
    fun `forwarded text shows who wrote it first`() {
        val text = PertoCodec.forward("caio", "o ônibus atrasou")
        val f = PertoCodec.parseForward(text)
        assertEquals("caio", f?.from)
        assertEquals("o ônibus atrasou", f?.body)
    }

    @Test
    fun `old messages disappear from the view after the cutoff`() {
        val old = msg("ana", "antiga")
        clock += 3_600_000
        val recent = msg("ana", "nova")
        val view = PertoView.build(listOf(old, recent), emptySet(), recent.timestamp.time - 1_000)
        assertEquals(listOf("nova"), view.visible.map { it.content })
    }

    @Test
    fun `board codes round trip`() {
        assertEquals("Estou aqui!", PertoMuralCodec.parseCheckIn(PertoMuralCodec.checkIn("Estou aqui!")))
        assertEquals("AVISO: saída às 18h", PertoMuralCodec.parseNotice(PertoMuralCodec.notice("AVISO", "saída às 18h")))

        val box = PertoMuralCodec.parseBox(PertoMuralCodec.box("Caixa de perguntas", "a1b2c3", "palestra"))
        assertEquals("palestra", box?.topic)
        assertEquals("a1b2c3", box?.id)
        val q = PertoMuralCodec.parseQuestion(PertoMuralCodec.question("a1b2c3", "palestra", "tem intervalo?"))
        assertEquals("tem intervalo?", q?.text)
        assertEquals("tem intervalo?", PertoMuralCodec.parsePublished(PertoMuralCodec.published("a1b2c3", "tem intervalo?"))?.text)

        val at = 1_800_000_000_000L
        val ev = PertoMuralCodec.parseEvent(PertoMuralCodec.event(true, "portão 2", at))
        assertEquals(true, ev?.meeting)
        assertEquals("portão 2", ev?.title)
        assertEquals(at, ev?.atMillis)
    }

    @Test
    fun `hashtags are found and lowercased`() {
        assertEquals(listOf("#carona", "#festa"), PertoMuralCodec.tags("Alguém tem #Carona pra #festa? email@x.com"))
    }

    @Test
    fun `tic tac toe knows the turn and the winner`() {
        val g = PertoFunCodec.parseGame(PertoFunCodec.game("Jogo da velha", "abc123", "XO-XO----"))
        assertEquals("XO-XO----", g?.board)
        assertEquals('X', PertoFunCodec.turn("XO-XO----"))
        assertEquals('X', PertoFunCodec.winner("XO-XO-X--"))
        assertEquals('E', PertoFunCodec.winner("XOXXOOOXX"))
        assertNull(PertoFunCodec.winner("---------"))
    }

    @Test
    fun `draws and stickers round trip`() {
        assertEquals("4", PertoFunCodec.parseDraw(PertoFunCodec.draw("Dado", "4"))?.result)
        val s = PertoFunCodec.parseSticker(PertoFunCodec.sticker(3, "Oi!"))
        assertEquals(3, s?.index)
        assertEquals("Oi!", s?.caption)
    }

    @Test
    fun `only short emoji-only messages become big emoji`() {
        assertTrue(PertoBigEmoji.isBigEmoji("😂"))
        assertTrue(PertoBigEmoji.isBigEmoji("❤️🔥"))
        assertFalse(PertoBigEmoji.isBigEmoji("ok 😂"))
        assertFalse(PertoBigEmoji.isBigEmoji("😂😂😂😂"))
        assertFalse(PertoBigEmoji.isBigEmoji("123"))
    }

    @Test
    fun `find-me requests are recognised`() {
        assertTrue(PertoNearbyCodec.isFindMe(PertoNearbyCodec.findMe("Ana está te procurando!")))
        assertTrue(PertoNearbyCodec.isFoundMe(PertoNearbyCodec.foundMe("Estou aqui!")))
        assertFalse(PertoNearbyCodec.isFindMe("oi"))
    }
}
