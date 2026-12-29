package io.liftlog.mobile
import io.liftlog.core.ReportHandoff
class ChatGptHandoff:ReportHandoff {
    override fun label()="ChatGPT"
    override fun destination()="https://chatgpt.com/"
}
class GeminiHandoff:ReportHandoff {
    override fun label()="Gemini"
    override fun destination()="https://gemini.google.com/"
}
