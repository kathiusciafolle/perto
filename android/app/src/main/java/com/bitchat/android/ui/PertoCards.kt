package com.bitchat.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.bitchat.android.model.BitchatMessage

/**
 * Perto: mensagens que aparecem como cartão (check-in, aviso, encontro, figurinha, sorteio,
 * jogo da velha…) em vez de balão de texto. A lista de mensagens pergunta a cada mensagem se
 * ela é um cartão e, se for, deixa o cartão se desenhar.
 */
/** Cartões do Perto para a conversa na tela. */
@Composable
fun rememberPertoCards(viewModel: ChatViewModel): PertoCardRenderer? = null

interface PertoCardRenderer {
    /** Mensagens que não aparecem sozinhas (por exemplo, as jogadas de um jogo). */
    fun hiddenIds(messages: List<BitchatMessage>): Set<String>

    fun handles(message: BitchatMessage): Boolean

    @Composable
    fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit)
}
