package com.example.model

enum class AppTab {
    SPEAK,
    LIBRARY,
    ACCESSIBILITY
}

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class TtsEngineMode(val label: String, val subtitle: String) {
    AUTO_HYBRID(
        "Smart Hybrid (Online + Tiny-Ava)",
        "Uses Studio AI online & caches audio; uses Tiny-Ava ONNX or system TTS offline"
    ),
    TINY_AVA_OFFLINE(
        "Tiny-Ava Offline (ONNX)",
        "100% offline neural Persian & English speech (~34 MB HuggingFace model)"
    ),
    GEMINI_STUDIO(
        "Studio AI Voice",
        "Expressive Gemini Persian voice (automatically cached for offline replay)"
    ),
    ON_DEVICE_TTS(
        "System Device TTS",
        "100% offline using local Android fa-IR speech engine & cached audio"
    )
}

enum class AiProviderRoute(val label: String, val subtitle: String) {
    AUTO_SMART(
        "خودکار هوشمند (Gemini + Perplexity)",
        "در صورت محدودیت توکن یا سهمیه، خودکار به مسیر جایگزین یا آفلاین می‌رود"
    ),
    PERPLEXITY_PRIMARY(
        "اولویت Perplexity AI",
        "ابتدا Perplexity (Sonar) و در صورت محدودیت به Gemini یا آفلاین می‌رود"
    ),
    GEMINI_PRIMARY(
        "اولویت Gemini",
        "ابتدا Gemini و در صورت پر شدن توکن به Perplexity یا آفلاین می‌رود"
    ),
    OFFLINE_ONLY(
        "فقط آفلاین (۰ توکن)",
        "بدون مصرف اینترنت یا توکن؛ استفاده از موتور آفلاین و تلفظ محلی"
    )
}

data class PersianVoice(
    val id: String,
    val displayName: String,
    val persianLabel: String,
    val genderLabel: String,
    val timbre: String
)

data class DeliveryStyle(
    val id: String,
    val label: String,
    val persianLabel: String,
    val stylePrompt: String,
    val summary: String
)

enum class PhraseCategory(val label: String, val persianLabel: String) {
    ACCESSIBILITY("Accessibility", "دسترسی‌پذیری"),
    GREETINGS("Daily & Warmth", "روزمره و احوال‌پرسی"),
    POETRY("Persian Poetry", "شعر و ادب"),
    DIALOGUE("2-Voice Story", "گفت‌وگوی دوصدایی")
}

data class DialogueLine(
    val speakerName: String,
    val persianText: String,
    val stylePrompt: String
)

data class PersianPhrase(
    val id: String,
    val persianText: String,
    val transliteration: String,
    val englishMeaning: String,
    val category: PhraseCategory,
    val defaultStyleId: String = "clear_accessible",
    val dialogueLines: List<DialogueLine> = emptyList()
)

data class ReadingAidInfo(
    val persianWithEzafeHints: String,
    val transliteration: String,
    val englishTranslation: String,
    val pronunciationNote: String,
    val providerUsed: String = ""
)

data class SpokenHistoryItem(
    val id: String,
    val text: String,
    val voiceName: String,
    val styleLabel: String,
    val timestampMillis: Long,
    val wavBytes: ByteArray?,
    val durationMs: Int,
    val isCachedOffline: Boolean = false
)

data class OfflinePackProgress(
    val isDownloading: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0
)

data class AccessibilitySettings(
    val fontScale: Float = 1.0f,
    val highContrast: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val playbackSpeed: Float = 1.0f,
    val autoReadingAid: Boolean = true,
    val autoSpeakClipboard: Boolean = false,
    val hapticFeedback: Boolean = true,
    val selectedVoiceId: String = "Sulafat",
    val tinyAvaVoiceId: String = "parisa",
    val selectedStyleId: String = "clear_accessible",
    val engineMode: TtsEngineMode = TtsEngineMode.AUTO_HYBRID,
    val aiProviderRoute: AiProviderRoute = AiProviderRoute.AUTO_SMART,
    val perplexityModelId: String = "sonar",
    val tokenSaverMode: Boolean = true
)

object GoyaCatalog {
    val perplexityModels = listOf(
        "sonar" to "Sonar (سریع و کم‌مصرف توکن)",
        "sonar-pro" to "Sonar Pro (تحلیل عمیق‌تر)"
    )

    val tinyAvaVoices = listOf(
        PersianVoice("parisa", "Parisa", "پریسا", "Female", "Warm Persian (v2)"),
        PersianVoice("mana", "Mana", "مانا", "Female", "Studio Persian (v2)"),
        PersianVoice("maya", "Maya", "مایا", "Female", "English Bilingual (v2)")
    )

    val voices = listOf(
        PersianVoice("Sulafat", "Sulafat", "سُلافَت", "Female", "Warm & melodic"),
        PersianVoice("Kore", "Kore", "کوره", "Female", "Clear & crisp"),
        PersianVoice("Algieba", "Algieba", "الجیبا", "Male", "Smooth & resonant"),
        PersianVoice("Achird", "Achird", "اَکیرد", "Male", "Friendly & natural"),
        PersianVoice("Vindemiatrix", "Vindemiatrix", "ویندِمیاتریکس", "Female", "Gentle & calm"),
        PersianVoice("Charon", "Charon", "خارون", "Male", "Studio narrator")
    )

    val styles = listOf(
        DeliveryStyle(
            id = "clear_accessible",
            label = "Clear Reader",
            persianLabel = "خوانشِ رسا",
            stylePrompt = "clear, well-articulated, steady pace, easy to understand for accessibility",
            summary = "Crisp articulation and steady cadence for effortless listening"
        ),
        DeliveryStyle(
            id = "warm_story",
            label = "Storyteller",
            persianLabel = "قصه‌گو",
            stylePrompt = "warm, expressive, engaging Persian literary narrator",
            summary = "Rich emotional warmth ideal for poetry and prose"
        ),
        DeliveryStyle(
            id = "calm_guide",
            label = "Calm Guide",
            persianLabel = "آرام و ملایم",
            stylePrompt = "gentle, soothing, unhurried and reassuring",
            summary = "Unrushed, comforting tone for mindful reading"
        ),
        DeliveryStyle(
            id = "conversational",
            label = "Everyday",
            persianLabel = "محاوره‌ای",
            stylePrompt = "natural, friendly everyday Tehran Persian conversation",
            summary = "Relaxed, natural rhythm for daily phrases"
        )
    )

    val phrases = listOf(
        PersianPhrase(
            id = "acc_1",
            persianText = "سلام، من از دستیار صوتی فارسی استفاده می‌کنم. لطفاً کمی آرام‌تر صحبت کنید.",
            transliteration = "Salām, man az dastyār-e soti-ye Fārsi estefādeh mikonam. Lotfan kami ārāmtar sohbat konid.",
            englishMeaning = "Hello, I am using a Persian voice assistant. Please speak a little slower.",
            category = PhraseCategory.ACCESSIBILITY,
            defaultStyleId = "clear_accessible"
        ),
        PersianPhrase(
            id = "acc_2",
            persianText = "ممنون از صبوری و همراهی شما. آیا می‌توانید این موضوع را برایم توضیح دهید؟",
            transliteration = "Mamnun az saburi va hamrāhi-ye shomā. Āyā mitavānid in mozu' rā barāyam tozih dahid?",
            englishMeaning = "Thank you for your patience and support. Could you explain this to me?",
            category = PhraseCategory.ACCESSIBILITY,
            defaultStyleId = "clear_accessible"
        ),
        PersianPhrase(
            id = "acc_3",
            persianText = "من به کمک نیاز دارم؛ لطفاً نشانی یا مسیر درست را به من نشان دهید.",
            transliteration = "Man beh komak niyāz dāram; lotfan neshāni yā masir-e dorost rā beh man neshān dahid.",
            englishMeaning = "I need assistance; please show me the address or the right direction.",
            category = PhraseCategory.ACCESSIBILITY,
            defaultStyleId = "clear_accessible"
        ),
        PersianPhrase(
            id = "grt_1",
            persianText = "صبح بخیر! امیدوارم امروز روزی سرشار از آرامش، لبخند و تندرستی داشته باشید.",
            transliteration = "Sobh bekheir! Omidvāram emruz ruzi sarshār az ārāmesh, labkhand va tandorosti dāshteh bāshid.",
            englishMeaning = "Good morning! I hope today brings you peace, smiles, and good health.",
            category = PhraseCategory.GREETINGS,
            defaultStyleId = "conversational"
        ),
        PersianPhrase(
            id = "grt_2",
            persianText = "خوش آمدید! بفرمایید چای تازه دم کشیده است و خانه با حضور شما روشن شد.",
            transliteration = "Khosh āmadid! Befarmāyid chāy-e tāzeh dam keshideh ast va khāneh bā hozur-e shomā roshan shod.",
            englishMeaning = "Welcome! Please come in, fresh tea is brewed and the home is brighter with you here.",
            category = PhraseCategory.GREETINGS,
            defaultStyleId = "warm_story"
        ),
        PersianPhrase(
            id = "poe_1",
            persianText = "بنی‌آدم اعضای یکدیگرند، که در آفرینش ز یک گوهرند.",
            transliteration = "Bani-Ādam a'zā-ye yekdigarand, keh dar āfarinesh ze yek goharand.",
            englishMeaning = "Human beings are members of a whole, in creation of one essence and soul. — Saadi",
            category = PhraseCategory.POETRY,
            defaultStyleId = "warm_story"
        ),
        PersianPhrase(
            id = "poe_2",
            persianText = "شب تاریک و بیم موج و گردابی چنین هایل، کجا دانند حال ما سبکباران ساحل‌ها.",
            transliteration = "Shab-e tārik o bim-e moj o gerdābi chenin hāyel, kojā dānand hāl-e mā sabok-bārān-e sāhel-hā.",
            englishMeaning = "A dark night, fear of waves, and such a dreadful whirlpool—how could those lightly laden on the shore know our state? — Hafez",
            category = PhraseCategory.POETRY,
            defaultStyleId = "warm_story"
        ),
        PersianPhrase(
            id = "poe_3",
            persianText = "تو مگو ما را بدان شه بار نیست، با کریمان کارها دشوار نیست.",
            transliteration = "To magu mā rā bedān shah bār nist, bā karimān kārhā doshvār nist.",
            englishMeaning = "Do not say we have no access to that Beloved; with the generous, nothing is difficult. — Rumi",
            category = PhraseCategory.POETRY,
            defaultStyleId = "calm_guide"
        ),
        PersianPhrase(
            id = "dlg_1",
            persianText = "سارا: امروز می‌خواهیم کتابخانهٔ شهر را ببینیم؟\nامیر: بله حتماً! شنیده‌ام بخش ادبیات فارسی‌اش بسیار دیدنی است.",
            transliteration = "Sārā: Emruz mikhāhim ketāb-khāneh-ye shahr rā bebinim?\nAmir: Baleh hatman! Shenideh-am bakhsh-e adabiyāt-e Fārsi-ash besyār didani ast.",
            englishMeaning = "Sara: Shall we visit the city library today? Amir: Yes, definitely! I heard its Persian literature section is wonderful.",
            category = PhraseCategory.DIALOGUE,
            defaultStyleId = "conversational",
            dialogueLines = listOf(
                DialogueLine(
                    speakerName = "Sara",
                    persianText = "امروز می‌خواهیم کتابخانهٔ شهر را ببینیم؟",
                    stylePrompt = "curious, bright, friendly tone"
                ),
                DialogueLine(
                    speakerName = "Amir",
                    persianText = "بله حتماً! شنیده‌ام بخش ادبیات فارسی‌اش بسیار دیدنی است.",
                    stylePrompt = "enthusiastic, warm, conversational tone"
                )
            )
        )
    )
}
