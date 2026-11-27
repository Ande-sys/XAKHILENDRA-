package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiAssistantRepository
import com.example.model.AiChatMessage
import com.example.model.AiContextSnapshot
import com.example.model.AiUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AiViewModel"

data class AiAssistantUiState(
    val messages: List<AiChatMessage> = listOf(
        AiChatMessage(
            id = "welcome",
            isUser = false,
            text = "Namaste! I'm your XAKHILENDRA Pro trading mentor. Ask me to explain the current chart, review your last practice trade, decode RSI/MACD/VWAP, or check your risk management in English or Hinglish.\n\nPaper trading · Not investment advice."
        )
    ),
    val status: AiUiState = AiUiState.Idle
)

class AiViewModel : ViewModel() {

    private val repo = AiAssistantRepository()

    private val _uiState = MutableStateFlow(AiAssistantUiState())
    val uiState: StateFlow<AiAssistantUiState> = _uiState.asStateFlow()

    val quickPrompts = listOf(
        "Explain this chart",
        "Review my last trade",
        "What is RSI?",
        "Is my risk too high?",
        "Hinglish mein samjhao"
    )

    fun ask(prompt: String, contextSnapshot: AiContextSnapshot) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _uiState.value.status is AiUiState.Streaming) return

        val userMsg = AiChatMessage(id = UUID.randomUUID().toString(), isUser = true, text = clean)
        val assistantId = UUID.randomUUID().toString()
        val placeholder = AiChatMessage(id = assistantId, isUser = false, text = "", isStreaming = true)

        _uiState.update { st ->
            st.copy(
                messages = st.messages + userMsg + placeholder,
                status = AiUiState.Streaming
            )
        }

        viewModelScope.launch {
            try {
                repo.streamReply(clean, contextSnapshot).collect { partial ->
                    _uiState.update { st ->
                        st.copy(
                            messages = st.messages.map { m ->
                                if (m.id == assistantId) m.copy(text = partial, isStreaming = true) else m
                            }
                        )
                    }
                }
                _uiState.update { st ->
                    st.copy(
                        messages = st.messages.map { m ->
                            if (m.id == assistantId) {
                                m.copy(
                                    text = m.text.ifBlank { "No response received. Please try again.\n\nPaper trading · Not investment advice." },
                                    isStreaming = false
                                )
                            } else m
                        },
                        status = AiUiState.Idle
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini AI request timed out", e)
                failAssistantMessage(assistantId, "The AI mentor took too long to respond (60s timeout). Please retry with a shorter question.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini AI error", e)
                failAssistantMessage(
                    assistantId,
                    "Could not reach Gemini AI right now (${e.localizedMessage ?: "network/App Check error"}). Please try again."
                )
            }
        }
    }

    private fun failAssistantMessage(assistantId: String, errorMsg: String) {
        _uiState.update { st ->
            st.copy(
                messages = st.messages.filterNot { it.id == assistantId && it.text.isBlank() }
                    .map { m -> if (m.id == assistantId) m.copy(isStreaming = false) else m },
                status = AiUiState.Error(errorMsg)
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(status = AiUiState.Idle) }
    }
}
