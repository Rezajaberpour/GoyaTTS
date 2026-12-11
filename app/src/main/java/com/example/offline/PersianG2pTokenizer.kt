package com.example.offline

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "PersianG2pTokenizer"

data class TokenizedUtterance(
    val tokens: LongArray,
    val stress: LongArray,
    val ipaText: String
)

data class TinyAvaModelConfig(
    val symbolToId: Map<String, Long>,
    val speakers: Map<String, Long>,
    val bosId: Long,
    val eosId: Long,
    val padId: Long,
    val spaceId: Long,
    val sampleRate: Int
)

class PersianG2pTokenizer(configFile: File? = null) {

    val config: TinyAvaModelConfig = loadConfig(configFile)

    companion object {
        // Fallback unified Persian + English IPA symbol list if a config omits symbols
        private val DEFAULT_SYMBOLS = listOf(
            "<pad>", "<bos>", "<eos>", "<unk>", " ", ".", ",", "!", "?", ":", ";", "-", "'",
            "p", "b", "t", "d", "k", "ɡ", "q", "ʔ", "f", "v", "s", "z", "ʃ", "ʒ", "x", "ɣ", "h",
            "tʃ", "dʒ", "m", "n", "ŋ", "l", "r", "j", "w", "θ", "ð", "ɹ",
            "æ", "e", "o", "ɒː", "iː", "uː", "ɪ", "ɛ", "ʌ", "ʊ", "ə", "ɑː", "ɔː", "ɜː", "i", "u",
            "eɪ", "aɪ", "oʊ", "aʊ", "ɔɪ", "ej", "ow", "æj", "ɒj",
            "ˈ", "ˌ", "ː"
        )

        private val PERSIAN_LEXICON: Map<String, String> = mapOf(
            "سلام" to "sælɒːm",
            "درود" to "doruːd",
            "خداحافظ" to "xodɒːhɒːfez",
            "لطفاً" to "lotfæn",
            "لطفا" to "lotfæn",
            "ممنون" to "mæmnuːn",
            "متشکرم" to "motʃækkeræm",
            "سپاسگزارم" to "sepɒːsɡozɒːræm",
            "ببخشید" to "bebæxʃiːd",
            "بله" to "bæle",
            "خیر" to "xejr",
            "نه" to "næ",
            "من" to "mæn",
            "تو" to "to",
            "او" to "uː",
            "ما" to "mɒː",
            "شما" to "ʃomɒː",
            "آنها" to "ɒːnhɒː",
            "ایشان" to "iːʃɒːn",
            "این" to "iːn",
            "آن" to "ɒːn",
            "که" to "ke",
            "را" to "rɒː",
            "به" to "be",
            "از" to "æz",
            "در" to "dær",
            "با" to "bɒː",
            "بی" to "biː",
            "برای" to "bærɒːje",
            "روی" to "ruːje",
            "زیر" to "ziːr",
            "کنار" to "kenɒːr",
            "تا" to "tɒː",
            "یا" to "jɒː",
            "و" to "væ",
            "اما" to "æmmɒː",
            "ولی" to "væliː",
            "اگر" to "æɡær",
            "چون" to "tʃon",
            "زیرا" to "ziːrɒː",
            "هم" to "hæm",
            "نیز" to "niːz",
            "است" to "æst",
            "هست" to "hæst",
            "نیست" to "niːst",
            "بود" to "buːd",
            "شد" to "ʃod",
            "می‌شود" to "miːʃævæd",
            "میشود" to "miːʃævæd",
            "می‌کنم" to "miːkonæm",
            "میکنم" to "miːkonæm",
            "می‌کند" to "miːkonæd",
            "می‌توانید" to "miːtævɒːniːd",
            "میتوانید" to "miːtævɒːniːd",
            "می‌خواهم" to "miːxɒːhæm",
            "میخواهم" to "miːxɒːhæm",
            "می‌خواهیم" to "miːxɒːhiːm",
            "دارم" to "dɒːræm",
            "دارد" to "dɒːræd",
            "دارید" to "dɒːriːd",
            "باشید" to "bɒːʃiːd",
            "کنید" to "koniːd",
            "دهید" to "dæhiːd",
            "بگویید" to "beɡuːjiːd",
            "بخوان" to "bexɒːn",
            "بخوانم" to "bexɒːnæm",
            "خواندن" to "xɒːndæn",
            "خوانش" to "xɒːneʃ",
            "گویا" to "ɡuːjɒː",
            "آوا" to "ɒːvɒː",
            "دستیار" to "dæstjɒːr",
            "صوتی" to "sowtiː",
            "صدا" to "sedɒː",
            "متن" to "mætn",
            "فارسی" to "fɒːrsiː",
            "انگلیسی" to "enɡeliːsiː",
            "زبان" to "zæbɒːn",
            "کپی" to "kopiː",
            "چسباندن" to "tʃæsbɒːndæn",
            "آفلاین" to "ɒːflɒːjn",
            "آنلاین" to "ɒːnlɒːjn",
            "اینترنت" to "iːnternet",
            "گوشی" to "ɡuːʃiː",
            "برنامه" to "bærnɒːme",
            "تنظیمات" to "tænziːmɒːt",
            "دکمه" to "dokme",
            "خودکار" to "xodkɒːr",
            "سریع" to "særiːʔ",
            "آرام" to "ɒːrɒːm",
            "آرام‌تر" to "ɒːrɒːmtær",
            "کمی" to "kæmiː",
            "لطف" to "lotf",
            "کمک" to "komæk",
            "نیاز" to "nijɒːz",
            "نشانی" to "neʃɒːniː",
            "مسیر" to "mæsiːr",
            "درست" to "dorost",
            "صبح" to "sobh",
            "بخیر" to "bexejr",
            "شب" to "ʃæb",
            "امروز" to "emruːz",
            "فردا" to "færdɒː",
            "دیروز" to "diːruːz",
            "ساعت" to "sɒːʔæt",
            "دقیقه" to "dæqiːqe",
            "درصد" to "dærsæd",
            "خوش" to "xoʃ",
            "آمدید" to "ɒːmædiːd",
            "خوش‌آمدید" to "xoʃɒːmædiːd",
            "امیدوارم" to "omiːdvɒːræm",
            "روزی" to "ruːziː",
            "روز" to "ruːz",
            "آرامش" to "ɒːrɒːmeʃ",
            "لبخند" to "læbxænd",
            "تندرستی" to "tændorostiː",
            "خانه" to "xɒːne",
            "کتاب" to "ketɒːb",
            "کتابخانه" to "ketɒːbxɒːne",
            "شهر" to "ʃæhr",
            "ایران" to "iːrɒːn",
            "تهران" to "tehrɒːn",
            "بسیار" to "besjɒːr",
            "خوب" to "xuːb",
            "عالی" to "ɒːliː",
            "زیبا" to "ziːbɒː",
            "طبیعی" to "tæbiːʔiː",
            "واضح" to "vɒːzeh",
            "رسا" to "resɒː",
            "شروع" to "ʃoruːʔ",
            "پایان" to "pɒːjɒːn",
            "توقف" to "tævæqqof",
            "پخش" to "pæxʃ",
            "سیستم" to "siːstem",
            "موتور" to "motor",
            "پیش‌فرض" to "piːʃfærz",
            "استفاده" to "estefɒːde",
            "صحبت" to "sohbæt",
            "ممنونم" to "mæmnuːnæm",
            "صبوری" to "sæbuːriː",
            "همراهی" to "hæmrɒːhiː",
            "موضوع" to "mowzuːʔ",
            "توضیح" to "towziːh",
            "نمونه" to "nemuːne",
            "خوانایی" to "xɒːnɒːjiː",
            "اندازه" to "ændɒːze",
            "بنویسید" to "beneviːsiːd",
            "بفرمایید" to "befærmɒːjiːd",
            "چای" to "tʃɒːj",
            "تازه" to "tɒːze",
            "حضور" to "hozuːr",
            "روشن" to "rowʃæn",
            "بنی‌آدم" to "bæniːʔɒːdæm",
            "اعضای" to "æʔzɒːje",
            "یکدیگرند" to "jekdiːɡærænd",
            "آفرینش" to "ɒːfæriːneʃ",
            "گوهرند" to "ɡowhærænd",
            "سارا" to "sɒːrɒː",
            "امیر" to "æmiːr",
            "پریسا" to "pæriːsɒː",
            "مانا" to "mɒːnɒː",
            "مایا" to "mɒːjɒː",
            "حتماً" to "hætmæn",
            "حتما" to "hætmæn",
            "دیدنی" to "diːdæniː",
            "ادبیات" to "ædæbijɒːt",
            "بخش" to "bæxʃ",
            "شنیده‌ام" to "ʃeniːdeæm",
            "دوست" to "duːst",
            "سلامت" to "sælɒːmæt",
            "پیام" to "pæjɒːm",
            "صفحه" to "sæfhe",
            "فضا" to "fæzɒː",
            "کادر" to "kɒːdr"
        )

        private val PERSIAN_DIGITS_ONES = arrayOf(
            "صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه"
        )
        private val PERSIAN_TEENS = arrayOf(
            "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده"
        )
        private val PERSIAN_TENS = arrayOf(
            "", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود"
        )
        private val PERSIAN_HUNDREDS = arrayOf(
            "", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد"
        )

        private val PERSIAN_CONSONANTS: Map<Char, String> = mapOf(
            'ب' to "b", 'پ' to "p", 'ت' to "t", 'ث' to "s",
            'ج' to "dʒ", 'چ' to "tʃ", 'ح' to "h", 'خ' to "x",
            'د' to "d", 'ذ' to "z", 'ر' to "r", 'ز' to "z",
            'ژ' to "ʒ", 'س' to "s", 'ش' to "ʃ", 'ص' to "s",
            'ض' to "z", 'ط' to "t", 'ظ' to "z", 'ع' to "ʔ",
            'غ' to "ɣ", 'ف' to "f", 'ق' to "q", 'ک' to "k",
            'گ' to "ɡ", 'ل' to "l", 'م' to "m", 'ن' to "n",
            'ه' to "h", 'ء' to "ʔ", 'ئ' to "j"
        )
    }

    private fun loadConfig(file: File?): TinyAvaModelConfig {
        val fallbackMap = DEFAULT_SYMBOLS.mapIndexed { index, s -> s to index.toLong() }.toMap()
        val fallbackSpeakers = mapOf("parisa" to 0L, "mana" to 1L, "maya" to 2L)

        if (file == null || !file.exists()) {
            return TinyAvaModelConfig(
                symbolToId = fallbackMap,
                speakers = fallbackSpeakers,
                bosId = fallbackMap["<bos>"] ?: 1L,
                eosId = fallbackMap["<eos>"] ?: 2L,
                padId = fallbackMap["<pad>"] ?: 0L,
                spaceId = fallbackMap[" "] ?: 4L,
                sampleRate = 24_000
            )
        }

        return try {
            val json = JSONObject(file.readText())
            val symbolMap = LinkedHashMap<String, Long>()

            // Flexible parsing for symbols / vocab / ipa_to_id / tokens
            val arrayCandidates = listOf("symbols", "vocab", "phonemes", "ipa", "tokens", "chars")
            for (key in arrayCandidates) {
                val arr = json.optJSONArray(key)
                if (arr != null && arr.length() > 0) {
                    for (i in 0 until arr.length()) {
                        symbolMap[arr.getString(i)] = i.toLong()
                    }
                    break
                }
                val obj = json.optJSONObject(key)
                if (obj != null && obj.length() > 0) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        symbolMap[k] = obj.optLong(k, 0L)
                    }
                    break
                }
            }

            if (symbolMap.isEmpty()) {
                val obj = json.optJSONObject("symbol_to_id") ?: json.optJSONObject("ipa_to_id")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        symbolMap[k] = obj.optLong(k, 0L)
                    }
                }
            }

            val finalSymbols = if (symbolMap.isNotEmpty()) symbolMap else fallbackMap

            // Flexible parsing for speakers / voices
            val speakersMap = LinkedHashMap<String, Long>()
            val speakerObj = json.optJSONObject("speakers")
                ?: json.optJSONObject("voices")
                ?: json.optJSONObject("speaker_map")
            if (speakerObj != null) {
                val keys = speakerObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    speakersMap[k.lowercase()] = speakerObj.optLong(k, 0L)
                }
            } else {
                val speakerArr = json.optJSONArray("speakers") ?: json.optJSONArray("voices")
                if (speakerArr != null) {
                    for (i in 0 until speakerArr.length()) {
                        val item = speakerArr.opt(i)
                        if (item is String) {
                            speakersMap[item.lowercase()] = i.toLong()
                        } else if (item is JSONObject) {
                            val name = item.optString("name", item.optString("id", "voice_$i")).lowercase()
                            val id = item.optLong("id", i.toLong())
                            speakersMap[name] = id
                        }
                    }
                }
            }

            val finalSpeakers = if (speakersMap.isNotEmpty()) speakersMap else fallbackSpeakers
            val bosId = finalSymbols["<bos>"] ?: finalSymbols["^"] ?: json.optLong("bos_id", 1L)
            val eosId = finalSymbols["<eos>"] ?: finalSymbols["$"] ?: json.optLong("eos_id", 2L)
            val padId = finalSymbols["<pad>"] ?: finalSymbols["_"] ?: json.optLong("pad_id", 0L)
            val spaceId = finalSymbols[" "] ?: 4L
            val sampleRate = json.optInt("sample_rate", 24_000).coerceIn(8_000, 48_000)

            TinyAvaModelConfig(
                symbolToId = finalSymbols,
                speakers = finalSpeakers,
                bosId = bosId,
                eosId = eosId,
                padId = padId,
                spaceId = spaceId,
                sampleRate = sampleRate
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed parsing tiny-ava config JSON, using fallback IPA map", e)
            TinyAvaModelConfig(
                symbolToId = fallbackMap,
                speakers = fallbackSpeakers,
                bosId = 1L,
                eosId = 2L,
                padId = 0L,
                spaceId = 4L,
                sampleRate = 24_000
            )
        }
    }

    fun resolveSpeakerId(voiceId: String): Long {
        val lower = voiceId.lowercase()
        config.speakers[lower]?.let { return it }
        return when {
            "mana" in lower || "kore" in lower || "vindemiatrix" in lower ->
                config.speakers["mana"] ?: config.speakers.values.elementAtOrElse(1) { 0L }
            "maya" in lower || "en" in lower ->
                config.speakers["maya"] ?: config.speakers.values.lastOrNull() ?: 0L
            else ->
                config.speakers["parisa"] ?: config.speakers.values.firstOrNull() ?: 0L
        }
    }

    fun tokenize(rawText: String): TokenizedUtterance {
        val normalized = normalizeText(rawText)
        val rawWords = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }

        val tokenList = ArrayList<Long>()
        val stressList = ArrayList<Long>()

        tokenList.add(config.bosId)
        stressList.add(0L)

        // Pre-sort multi-char IPA symbols longest-first for greedy matching
        val sortedSymbols = config.symbolToId.keys
            .filter { it.isNotEmpty() && !it.startsWith("<") }
            .sortedByDescending { it.length }

        rawWords.forEachIndexed { idx, token ->
            if (idx > 0) {
                tokenList.add(config.spaceId)
                stressList.add(0L)
            }

            val (ipa, wordStress) = wordToIpa(token)
            var cursor = 0
            while (cursor < ipa.length) {
                var matchedSymbol: String? = null
                for (sym in sortedSymbols) {
                    if (ipa.startsWith(sym, startIndex = cursor)) {
                        matchedSymbol = sym
                        break
                    }
                }
                if (matchedSymbol != null) {
                    val symId = config.symbolToId[matchedSymbol]
                    if (symId != null) {
                        tokenList.add(symId)
                        stressList.add(wordStress)
                    }
                    cursor += matchedSymbol.length
                } else {
                    val ch = ipa[cursor].toString()
                    val chId = config.symbolToId[ch]
                    if (chId != null) {
                        tokenList.add(chId)
                        stressList.add(wordStress)
                    }
                    cursor++
                }
            }
        }

        tokenList.add(config.eosId)
        stressList.add(0L)

        val readableIpa = rawWords.joinToString(" ") { wordToIpa(it).first }
        return TokenizedUtterance(
            tokens = tokenList.toLongArray(),
            stress = stressList.toLongArray(),
            ipaText = readableIpa
        )
    }

    fun hasSpeakableContent(input: String): Boolean {
        return input.any { it.isLetterOrDigit() }
    }

    fun normalizeText(input: String): String {
        var text = input.trim()
            .replace('ي', 'ی')
            .replace('ى', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace("ـ", "")
            .replace('،', ',')
            .replace('؛', ';')
            .replace('؟', '?')
            .replace('«', ' ')
            .replace('»', ' ')
            .replace('"', ' ')
            .replace("•", " ")

        // Normalize Persian/Arabic digits & decimal separator to ASCII first
        val asciiDigits = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '۰'..'۹' -> asciiDigits.append(('0'.code + (ch - '۰')).toChar())
                in '٠'..'٩' -> asciiDigits.append(('0'.code + (ch - '٠')).toChar())
                '٫' -> asciiDigits.append('.')
                '%', '٪' -> asciiDigits.append(" درصد ")
                else -> asciiDigits.append(ch)
            }
        }
        text = asciiDigits.toString()

        // Expand clock times like 14:30
        text = Regex("\\b(\\d{1,2}):(\\d{2})\\b").replace(text) { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: 0
            val min = match.groupValues[2].toIntOrNull() ?: 0
            val hourWord = numberToPersianWords(hour)
            if (min == 0) "ساعت $hourWord" else "ساعت $hourWord و ${numberToPersianWords(min)} دقیقه"
        }

        // Expand decimals like 3.5 -> سه ممیز پنج
        text = Regex("\\b(\\d{1,4})\\.(\\d{1,3})\\b").replace(text) { match ->
            val whole = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            val frac = match.groupValues[2].toIntOrNull() ?: return@replace match.value
            "${numberToPersianWords(whole)} ممیز ${numberToPersianWords(frac)}"
        }

        // Expand standalone integers up to 999,999
        text = Regex("\\b(\\d{1,6})\\b").replace(text) { match ->
            val num = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            numberToPersianWords(num)
        }

        return text.replace(Regex("\\s+"), " ").trim()
    }

    private fun numberToPersianWords(n: Int): String {
        if (n == 0) return PERSIAN_DIGITS_ONES[0]
        if (n < 10) return PERSIAN_DIGITS_ONES[n]
        if (n < 20) return PERSIAN_TEENS[n - 10]
        if (n < 100) {
            val t = n / 10
            val o = n % 10
            return if (o == 0) PERSIAN_TENS[t] else "${PERSIAN_TENS[t]} و ${PERSIAN_DIGITS_ONES[o]}"
        }
        if (n < 1000) {
            val h = n / 100
            val rem = n % 100
            return if (rem == 0) PERSIAN_HUNDREDS[h] else "${PERSIAN_HUNDREDS[h]} و ${numberToPersianWords(rem)}"
        }
        val thousands = n / 1000
        val rem = n % 1000
        val head = if (thousands == 1) "هزار" else "${numberToPersianWords(thousands)} هزار"
        return if (rem == 0) head else "$head و ${numberToPersianWords(rem)}"
    }

    private fun wordToIpa(token: String): Pair<String, Long> {
        val leadingPunct = token.takeWhile { it in ".,!?:;-'" }
        val trailingPunct = token.takeLastWhile { it in ".,!?:;-'" }
        val core = token.removePrefix(leadingPunct).removeSuffix(trailingPunct)
        if (core.isEmpty()) return token to 0L

        val hasExplicitEzafe = core.endsWith("ِ") || core.endsWith("ٔ") || core.endsWith("یِ")
        val cleanCore = core.replace("‌", "")
        val stressTier = if (hasExplicitEzafe) 2L else 1L

        val coreIpa = when {
            PERSIAN_LEXICON.containsKey(core) -> PERSIAN_LEXICON.getValue(core)
            PERSIAN_LEXICON.containsKey(cleanCore) -> PERSIAN_LEXICON.getValue(cleanCore)
            core.any { it in '\u0600'..'\u06FF' } -> persianWordToIpa(core)
            else -> englishWordToIpa(core)
        }
        return "$leadingPunct$coreIpa$trailingPunct" to stressTier
    }

    private fun persianWordToIpa(word: String): String {
        val stripped = word.replace("\u200C", "")
        if (stripped.startsWith("نمی") && stripped.length > 4) {
            val stem = stripped.substring(3)
            val stemIpa = PERSIAN_LEXICON[stem] ?: persianStemToIpa(stem)
            return "nemiː$stemIpa"
        }
        if (stripped.startsWith("می") && stripped.length > 3) {
            val stem = stripped.substring(2)
            val stemIpa = PERSIAN_LEXICON[stem] ?: persianStemToIpa(stem)
            return "miː$stemIpa"
        }
        if (stripped.endsWith("های") && stripped.length > 4) {
            val base = stripped.dropLast(3)
            val baseIpa = PERSIAN_LEXICON[base] ?: persianStemToIpa(base)
            return "${baseIpa}hɒːje"
        }
        if (stripped.endsWith("ها") && stripped.length > 3) {
            val base = stripped.dropLast(2)
            val baseIpa = PERSIAN_LEXICON[base] ?: persianStemToIpa(base)
            return "${baseIpa}hɒː"
        }
        return persianStemToIpa(stripped)
    }

    private fun persianStemToIpa(word: String): String {
        val sb = StringBuilder()
        var i = 0
        var lastWasConsonant = false

        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)

            when (ch) {
                'آ' -> {
                    sb.append("ɒː")
                    lastWasConsonant = false
                }
                'ا' -> {
                    if (i == 0) {
                        // Word-initial alef defaults to 'æ' unless followed by و/ی
                        when (next) {
                            'و' -> { sb.append("uː"); i++ }
                            'ی' -> { sb.append("iː"); i++ }
                            else -> sb.append("æ")
                        }
                    } else {
                        sb.append("ɒː")
                    }
                    lastWasConsonant = false
                }
                'و' -> {
                    if (i == 0) {
                        sb.append("v")
                        lastWasConsonant = true
                    } else if (next == null || lastWasConsonant) {
                        sb.append("uː")
                        lastWasConsonant = false
                    } else {
                        sb.append("v")
                        lastWasConsonant = true
                    }
                }
                'ی' -> {
                    if (i == 0) {
                        sb.append("j")
                        lastWasConsonant = true
                    } else if (lastWasConsonant || next == null) {
                        sb.append("iː")
                        lastWasConsonant = false
                    } else {
                        sb.append("j")
                        lastWasConsonant = true
                    }
                }
                'ه' -> {
                    if (i == word.lastIndex && word.length >= 3 && lastWasConsonant) {
                        sb.append("e")
                        lastWasConsonant = false
                    } else {
                        sb.append("h")
                        lastWasConsonant = true
                    }
                }
                'َ' -> { sb.append("æ"); lastWasConsonant = false }
                'ِ' -> { sb.append("e"); lastWasConsonant = false }
                'ُ' -> { sb.append("o"); lastWasConsonant = false }
                'ً' -> { sb.append("æn"); lastWasConsonant = true }
                'ٔ' -> { sb.append("je"); lastWasConsonant = false }
                'ْ', 'ّ' -> { /* silent/gemination handled naturally */ }
                else -> {
                    val cons = PERSIAN_CONSONANTS[ch]
                    if (cons != null) {
                        // Insert natural short vowel 'æ'/'e' between two adjacent consonants in unvocalized Persian
                        if (lastWasConsonant && next != null && next !in setOf('ا', 'آ', 'و', 'ی', 'َ', 'ِ', 'ُ', 'ْ')) {
                            sb.append("æ")
                        }
                        sb.append(cons)
                        lastWasConsonant = true
                    } else if (ch in ".,!?:;-") {
                        sb.append(ch)
                        lastWasConsonant = false
                    }
                }
            }
            i++
        }
        return sb.toString()
    }

    private fun englishWordToIpa(word: String): String {
        val w = word.lowercase()
        val sb = StringBuilder()
        var i = 0
        while (i < w.length) {
            val two = if (i + 1 < w.length) w.substring(i, i + 2) else ""
            when (two) {
                "sh" -> { sb.append("ʃ"); i += 2; continue }
                "ch" -> { sb.append("tʃ"); i += 2; continue }
                "th" -> { sb.append("θ"); i += 2; continue }
                "ph" -> { sb.append("f"); i += 2; continue }
                "ng" -> { sb.append("ŋ"); i += 2; continue }
                "ee", "ea" -> { sb.append("iː"); i += 2; continue }
                "oo" -> { sb.append("uː"); i += 2; continue }
                "ou", "ow" -> { sb.append("aʊ"); i += 2; continue }
                "ai", "ay" -> { sb.append("eɪ"); i += 2; continue }
            }
            when (val c = w[i]) {
                'a' -> sb.append("æ")
                'e' -> if (i != w.lastIndex || w.length <= 2) sb.append("ɛ")
                'i' -> sb.append("ɪ")
                'o' -> sb.append("oʊ")
                'u' -> sb.append("ʌ")
                'c' -> sb.append(if (w.getOrNull(i + 1) in setOf('e', 'i', 'y')) "s" else "k")
                'g' -> sb.append("ɡ")
                'j' -> sb.append("dʒ")
                'q' -> sb.append("k")
                'r' -> sb.append("ɹ")
                'x' -> sb.append("ks")
                'y' -> sb.append(if (i == 0) "j" else "i")
                in 'a'..'z' -> sb.append(c)
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
