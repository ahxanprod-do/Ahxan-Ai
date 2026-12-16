package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val planId: String = "free",
    val creditsBalance: Long = 100L,
    val monthlyCreditsLimit: Long = 100L,
    val apiRequestsUsed: Long = 0L,
    val apiRequestsLimit: Long = 100L,
    val videoGenerationsUsed: Long = 0L,
    val videoGenerationsLimit: Long = 5L,
    val role: String = "user",
    val suspended: Boolean = false,
    val preferredTheme: String = "dark",
    val preferredModelId: String = "gemini-4-hydrogen",
    val ttsVoiceRate: Double = 1.0,
    val ttsVoicePitch: Double = 1.0,
    val subscriptionExpiresAt: Timestamp? = null,
    @ServerTimestamp val lastCreditResetAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val modelId: String = "gemini-4-hydrogen",
    val lastMessagePreview: String = "",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val text: String = "",
    val modelId: String = "gemini-4-hydrogen",
    val creditsUsed: Long = 0L,
    val hasAttachment: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ToolRun(
    @DocumentId val id: String = "",
    val userId: String = "",
    val toolId: String = "",
    val toolName: String = "",
    val promptPreview: String = "",
    val outputPreview: String = "",
    val modelId: String = "gemini-4-hydrogen",
    val creditsUsed: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DeveloperApiKey(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val keyPrefix: String = "",
    val keyHash: String = "",
    val revoked: Boolean = false,
    val requestsCount: Long = 0L,
    @ServerTimestamp val lastUsedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ApiRequestLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val keyId: String = "",
    val endpoint: String = "",
    val modelId: String = "",
    val statusCode: Long = 200L,
    val success: Boolean = true,
    val creditsCharged: Long = 0L,
    val latencyMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SubscriptionOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val planId: String = "",
    val planName: String = "",
    val amountInr: Long = 0L,
    val provider: String = "fampay",
    val payzapiOrderId: String = "",
    val checkoutUrl: String = "",
    val status: String = "pending",
    val creditsToGrant: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val body: String = "",
    val category: String = "welcome",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SubscriptionPlan(
    @DocumentId val id: String = "",
    val name: String = "",
    val priceInr: Long = 0L,
    val creditsPerMonth: Long = 100L,
    val apiRequestsPerMonth: Long = 100L,
    val videoLimitPerMonth: Long = 0L,
    val maxApiKeys: Long = 1L,
    val modelsLabel: String = "Basic AI models",
    val customPricing: Boolean = false,
    val enabled: Boolean = true,
    val sortOrder: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun effectiveVideoLimit(): Long =
        videoLimitPerMonth.takeIf { it > 0L } ?: AhxanCatalog.defaultVideoLimitForPlan(id)
}

@Keep
@IgnoreExtraProperties
data class AiModelConfig(
    @DocumentId val id: String = "",
    val providerName: String = "Firebase AI Logic",
    val modelId: String = "gemini-4-hydrogen",
    val displayName: String = "Gemini 4 Hydrogen",
    val category: String = "General",
    val creditCost: Long = 2L,
    val rateLimitRpm: Long = 30L,
    val enabled: Boolean = true,
    val defaultModel: Boolean = false,
    val fallbackModelId: String = "gemini-3.5-flash-lite",
    val supportsVision: Boolean = true,
    val supportsImageGen: Boolean = false,
    val description: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiToolConfig(
    @DocumentId val id: String = "",
    val toolId: String = "",
    val name: String = "",
    val enabled: Boolean = true,
    val creditCost: Long = 2L,
    val assignedModelId: String = "gemini-4-hydrogen",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppConfig(
    @DocumentId val id: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "AhxanAI Lab is undergoing scheduled upgrades. Please check back shortly.",
    val bannerTitle: String = "AhxanAI Lab v1.0 Live",
    val bannerSubtitle: String = "21 AI Tools, AI Video, Voice Core & Developer API Gateway ready.",
    val bannerEnabled: Boolean = true,
    val announcementText: String = "Welcome to AhxanAI Lab! Free tier includes 100 monthly credits and 1 Developer API key.",
    val faqsSummary: String = "Q: How do credits work?\nA: Credits reset monthly per plan.\n\nQ: How are PayZapi payments verified?\nA: Directly via backend /check polling with zero webhooks.",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "",
    val targetType: String = "",
    val targetId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class ToolMode {
    TEXT,
    IMAGE_GEN,
    VIDEO_GEN,
    IMAGE_VISION,
    VOICE_TTS,
    SPEECH_STT
}

data class AiToolSpec(
    val toolId: String,
    val name: String,
    val category: String,
    val description: String,
    val inputHint: String,
    val defaultCreditCost: Long,
    val defaultModelId: String = "gemini-4-hydrogen",
    val mode: ToolMode = ToolMode.TEXT,
    val systemPrompt: String
)

object AhxanCatalog {
    fun defaultVideoLimitForPlan(planId: String): Long = when (planId.lowercase()) {
        "free" -> 5L
        "starter" -> 25L
        "creator" -> 100L
        "pro" -> 300L
        "ultra" -> 1000L
        "enterprise" -> 5000L
        else -> 5L
    }

    val defaultPlans = listOf(
        SubscriptionPlan("free", "FREE", 0L, 100L, 100L, 5L, 1L, "Basic AI models + 5 AI videos", false, true, 0L),
        SubscriptionPlan("starter", "STARTER", 99L, 1000L, 1000L, 25L, 2L, "Standard models + 25 AI videos", false, true, 1L),
        SubscriptionPlan("creator", "CREATOR", 299L, 5000L, 5000L, 100L, 5L, "Extended models + 100 AI videos", false, true, 2L),
        SubscriptionPlan("pro", "PRO", 799L, 20000L, 20000L, 300L, 10L, "Priority models + 300 AI videos", false, true, 3L),
        SubscriptionPlan("ultra", "ULTRA", 1499L, 50000L, 50000L, 1000L, 25L, "High-throughput + 1,000 AI videos", false, true, 4L),
        SubscriptionPlan("enterprise", "ENTERPRISE", 0L, 250000L, 250000L, 5000L, 100L, "Custom credits, 5,000+ AI videos & SLA", true, true, 5L)
    )

    val defaultModels = listOf(
        AiModelConfig(
            id = "gemini-4-hydrogen",
            providerName = "Firebase AI Logic",
            modelId = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            category = "Flagship",
            creditCost = 2L,
            rateLimitRpm = 30L,
            enabled = true,
            defaultModel = true,
            fallbackModelId = "gemini-3.5-flash-lite",
            supportsVision = true,
            supportsImageGen = false,
            description = "Balanced flagship model for chat, coding, vision, and structured reasoning."
        ),
        AiModelConfig(
            id = "gemini-3.5-flash-lite",
            providerName = "Firebase AI Logic",
            modelId = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            category = "Fast",
            creditCost = 1L,
            rateLimitRpm = 60L,
            enabled = true,
            defaultModel = false,
            fallbackModelId = "gemini-4-hydrogen",
            supportsVision = true,
            supportsImageGen = false,
            description = "Ultra-low latency model for quick writing, summaries, and failover."
        ),
        AiModelConfig(
            id = "gemini-3.8-flash",
            providerName = "Firebase AI Logic",
            modelId = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            category = "Balanced",
            creditCost = 2L,
            rateLimitRpm = 40L,
            enabled = true,
            defaultModel = false,
            fallbackModelId = "gemini-3.5-flash-lite",
            supportsVision = true,
            supportsImageGen = false,
            description = "High-throughput multimodal workhorse for research and analysis."
        ),
        AiModelConfig(
            id = "gemini-4-argon",
            providerName = "Firebase AI Logic",
            modelId = "gemini-4-argon",
            displayName = "Gemini 4 Argon",
            category = "Reasoning",
            creditCost = 5L,
            rateLimitRpm = 15L,
            enabled = true,
            defaultModel = false,
            fallbackModelId = "gemini-4-hydrogen",
            supportsVision = true,
            supportsImageGen = false,
            description = "Deep STEM, architecture, and complex mathematical reasoning model."
        ),
        AiModelConfig(
            id = "gemini-nano-banana-2.1",
            providerName = "Firebase AI Logic",
            modelId = "gemini-nano-banana-2.1",
            displayName = "Nano Banana 2.1",
            category = "Image",
            creditCost = 8L,
            rateLimitRpm = 10L,
            enabled = true,
            defaultModel = false,
            fallbackModelId = "",
            supportsVision = true,
            supportsImageGen = true,
            description = "Native AI image generation and image-to-image editing model."
        )
    )

    val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            toolId = "ai_chatbot",
            name = "AI Chatbot",
            category = "Core",
            description = "Direct multi-turn reasoning & instant Q&A.",
            inputHint = "Ask anything or launch full multi-turn Chat...",
            defaultCreditCost = 2L,
            systemPrompt = "You are AhxanAI Lab's intelligent assistant. Provide clear, accurate, well-structured Markdown answers."
        ),
        AiToolSpec(
            toolId = "ai_image_generator",
            name = "AI Image Generator",
            category = "Creative",
            description = "Synthesize high-resolution artwork & concepts from text.",
            inputHint = "Describe the image style, subject, lighting, and mood...",
            defaultCreditCost = 8L,
            defaultModelId = "gemini-nano-banana-2.1",
            mode = ToolMode.IMAGE_GEN,
            systemPrompt = "Generate a crisp, vivid visual matching the user's description."
        ),
        AiToolSpec(
            toolId = "ai_video_generator",
            name = "AI Video Generator",
            category = "Creative",
            description = "Create smooth AI videos from text or reference photos via Hugging Face.",
            inputHint = "Describe camera motion, scene, action, and lighting (Hinglish supported)...",
            defaultCreditCost = 10L,
            defaultModelId = "hf-ltx-video",
            mode = ToolMode.VIDEO_GEN,
            systemPrompt = "Generate a smooth cinematic video matching the prompt."
        ),
        AiToolSpec(
            toolId = "ai_voice_generator",
            name = "AI Voice Generator",
            category = "Audio",
            description = "Craft expressive scripts & speak them aloud via TTS.",
            inputHint = "Enter text or topic to narrate with adjustable voice...",
            defaultCreditCost = 2L,
            defaultModelId = "gemini-3.5-flash-lite",
            mode = ToolMode.VOICE_TTS,
            systemPrompt = "Refine or expand the user's text into a natural, engaging spoken narration script (ready for text-to-speech playback, no stage cues)."
        ),
        AiToolSpec(
            toolId = "ai_speech_to_text",
            name = "AI Speech-to-Text",
            category = "Audio",
            description = "Dictate live speech and auto-clean transcripts with AI.",
            inputHint = "Tap the mic to transcribe, or paste raw transcript to polish...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            mode = ToolMode.SPEECH_STT,
            systemPrompt = "Clean up punctuation, paragraphs, and clarity of this speech transcript while preserving exact meaning."
        ),
        AiToolSpec(
            toolId = "ai_writing_assistant",
            name = "AI Writing Assistant",
            category = "Productivity",
            description = "Draft emails, essays, blogs, and persuasive copy.",
            inputHint = "Topic, audience, tone, and key points...",
            defaultCreditCost = 2L,
            systemPrompt = "You are an expert editorial writer. Craft compelling, well-structured writing tailored to the user's prompt."
        ),
        AiToolSpec(
            toolId = "ai_coding_assistant",
            name = "AI Coding Assistant",
            category = "Developer",
            description = "Write, debug, refactor, and explain production code.",
            inputHint = "Describe the feature, bug, or paste code snippet...",
            defaultCreditCost = 2L,
            systemPrompt = "You are a principal software engineer. Provide clean, secure, idiomatic code in fenced Markdown blocks with concise explanation."
        ),
        AiToolSpec(
            toolId = "ai_pdf_assistant",
            name = "AI PDF Assistant",
            category = "Documents",
            description = "Paste document excerpts or attach page snapshots to analyze.",
            inputHint = "Paste PDF text or attach a document photo and ask your question...",
            defaultCreditCost = 3L,
            mode = ToolMode.IMAGE_VISION,
            systemPrompt = "You are a document analyst. Extract key facts, action items, and answer questions accurately from the provided text or document image."
        ),
        AiToolSpec(
            toolId = "ai_translator",
            name = "AI Translator",
            category = "Language",
            description = "Natural, context-aware translation across 50+ languages.",
            inputHint = "Specify target language (e.g. 'To Urdu:') followed by text...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Translate accurately into the requested target language while preserving tone, idioms, and formatting. If no target language is stated, translate to English and list detected source language."
        ),
        AiToolSpec(
            toolId = "ai_grammar_checker",
            name = "AI Grammar Checker",
            category = "Language",
            description = "Fix grammar, spelling, punctuation, and clarity.",
            inputHint = "Paste text to proofread and correct...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Return: 1) Corrected Text, and 2) A brief bulleted summary of grammar/style fixes."
        ),
        AiToolSpec(
            toolId = "ai_summarizer",
            name = "AI Summarizer",
            category = "Productivity",
            description = "Distill long articles or notes into crisp takeaways.",
            inputHint = "Paste article, notes, or transcript to summarize...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Summarize into: Executive TL;DR (2 sentences) followed by concise bulleted key points."
        ),
        AiToolSpec(
            toolId = "ai_study_assistant",
            name = "AI Study Assistant",
            category = "Education",
            description = "Master complex subjects with step-by-step explanations.",
            inputHint = "Enter topic, concept, or question you're studying...",
            defaultCreditCost = 2L,
            systemPrompt = "Teach this concept clearly using intuition, real-world analogies, key formulas/facts, and a quick self-check question."
        ),
        AiToolSpec(
            toolId = "ai_math_solver",
            name = "AI Math Solver",
            category = "Education",
            description = "Step-by-step derivations for algebra, calculus & stats.",
            inputHint = "Type equation or attach a photo of a math problem...",
            defaultCreditCost = 2L,
            mode = ToolMode.IMAGE_VISION,
            systemPrompt = "Solve the math problem step-by-step, showing every intermediate step clearly and boxing the final answer."
        ),
        AiToolSpec(
            toolId = "ai_quiz_generator",
            name = "AI Quiz Generator",
            category = "Education",
            description = "Generate multiple-choice quizzes with answer keys.",
            inputHint = "Topic, difficulty, and number of questions...",
            defaultCreditCost = 2L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Create a well-crafted multiple-choice quiz with 5-10 questions, 4 options each, and a separated Answer Key with brief explanations."
        ),
        AiToolSpec(
            toolId = "ai_presentation_generator",
            name = "AI Presentation Generator",
            category = "Productivity",
            description = "Build slide-by-slide outlines & speaker notes.",
            inputHint = "Presentation topic, audience, and slide count...",
            defaultCreditCost = 2L,
            systemPrompt = "Generate a structured slide deck outline with Slide Title, 3-4 crisp bullets per slide, visual cue, and Speaker Notes."
        ),
        AiToolSpec(
            toolId = "ai_resume_builder",
            name = "AI Resume Builder",
            category = "Career",
            description = "ATS-optimized resume bullets & summary generator.",
            inputHint = "Target role, years of experience, skills, and achievements...",
            defaultCreditCost = 2L,
            systemPrompt = "Generate an ATS-friendly professional summary and impact-driven bullet points with measurable metrics."
        ),
        AiToolSpec(
            toolId = "ai_title_generator",
            name = "AI Title Generator",
            category = "Creator",
            description = "High-CTR titles for YouTube, blogs, and apps.",
            inputHint = "Describe your video, article, or product...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Generate 10 high-converting, curiosity-driven titles grouped by style (Direct, How-To, Bold, Story)."
        ),
        AiToolSpec(
            toolId = "ai_hashtag_generator",
            name = "AI Hashtag Generator",
            category = "Creator",
            description = "Targeted reach, niche, and trending hashtag sets.",
            inputHint = "Topic, platform (Instagram, LinkedIn, X, YouTube)...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Provide 25 curated hashtags grouped into High-Volume, Niche-Specific, and Community tags ready to copy."
        ),
        AiToolSpec(
            toolId = "ai_ocr",
            name = "AI OCR",
            category = "Vision",
            description = "Extract clean, structured text from any photo or receipt.",
            inputHint = "Select an image via Photo Picker and optional extraction instructions...",
            defaultCreditCost = 2L,
            mode = ToolMode.IMAGE_VISION,
            systemPrompt = "Perform accurate optical character recognition on the image. Preserve layout, tables, and numbers cleanly."
        ),
        AiToolSpec(
            toolId = "ai_image_understanding",
            name = "AI Image Understanding",
            category = "Vision",
            description = "Analyze scenes, diagrams, UI screenshots, and objects.",
            inputHint = "Attach an image and ask anything about it...",
            defaultCreditCost = 2L,
            mode = ToolMode.IMAGE_VISION,
            systemPrompt = "Provide a detailed, accurate multimodal analysis answering the user's question about the attached image."
        ),
        AiToolSpec(
            toolId = "ai_text_rewriter",
            name = "AI Text Rewriter",
            category = "Language",
            description = "Paraphrase for tone: Professional, Concise, or Creative.",
            inputHint = "Specify desired tone and paste the original text...",
            defaultCreditCost = 1L,
            defaultModelId = "gemini-3.5-flash-lite",
            systemPrompt = "Rewrite the text in 2 polished variations matching the requested tone while preserving the core message."
        )
    )
}
