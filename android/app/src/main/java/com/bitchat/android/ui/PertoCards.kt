package com.bitchat.android.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.bitchat.android.model.BitchatMessage

/**
 * Perto: mensagens que aparecem como cartão (check-in, aviso, encontro, figurinha, sorteio,
 * jogo da velha…) em vez de balão de texto. A lista de mensagens pergunta a cada mensagem se
 * ela é um cartão e, se for, deixa o cartão se desenhar.
 */
interface PertoCardRenderer {
    /** Mensagens que não aparecem sozinhas (por exemplo, as jogadas de um jogo). */
    fun hiddenIds(messages: List<BitchatMessage>): Set<String>

    fun handles(message: BitchatMessage): Boolean

    @Composable
    fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit)
}

/** Cartões do Perto para a conversa na tela. */
@Composable
fun rememberPertoCards(viewModel: ChatViewModel): PertoCardRenderer {
    val context = LocalContext.current.applicationContext
    return remember(viewModel) { PertoAllCards(viewModel, context) }
}

private class PertoAllCards(viewModel: ChatViewModel, context: Context) : PertoCardRenderer {
    private val mural = PertoMuralCards(viewModel, context)
    private val fun_ = PertoFunCards(viewModel, context)

    override fun hiddenIds(messages: List<BitchatMessage>): Set<String> = fun_.hiddenIds(messages)

    override fun handles(message: BitchatMessage): Boolean =
        mural.handles(message) || fun_.handles(message) || PertoBigEmoji.isBigEmoji(message.content)

    @Composable
    override fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        when {
            mural.handles(message) -> mural.Render(message, isMine, topSpacing, onLongPress)
            fun_.handles(message) -> fun_.Render(message, isMine, topSpacing, onLongPress)
            else -> PertoBigEmoji.Render(message, isMine, topSpacing, onLongPress)
        }
    }
}
