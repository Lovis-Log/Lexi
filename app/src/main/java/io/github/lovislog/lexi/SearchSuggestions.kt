package io.github.lovislog.lexi

import java.io.BufferedReader
import java.util.Locale
import kotlin.math.abs

internal data class SearchSuggestion(val text: String, val gloss: String = "") {
    val key = text.searchKey()
}

internal data class SearchSpelling(
    val original: LookupInput,
    val alternatives: List<String>,
    val automatic: Boolean,
) {
    val corrected: LookupInput?
        get() = if (automatic) original.copy(text = alternatives.first()) else null
}

internal data class SearchWord(val text: String, val gloss: String, val rank: Int)

internal class SearchDictionary(
    entries: List<SearchWord>,
    chineseEntries: List<SearchWord> = emptyList(),
) {
    private val words = entries.sortedWith(compareBy(SearchWord::rank, SearchWord::text))
    private val byText = words.associateBy(SearchWord::text)
    private val zhWords = chineseEntries.sortedWith(compareBy(SearchWord::rank, SearchWord::text))
    private val zhByText = zhWords.associateBy(SearchWord::text)
    private val phrasesJoined = words.filter { ' ' in it.text }.groupBy { it.text.replace(" ", "") }
    private val prefixes = TrieNode()
    private val zhPrefixes = TrieNode()
    private val deletes: Map<String, List<SearchWord>> by lazy {
        // Bound SymSpell delete index to the top-ranked single/short English lexicon entries
        // so 66k-word expansion never causes memory spikes on low-RAM devices.
        val indexed = words.filter { it.rank <= SymSpellMaxRank && it.text.length in 3..24 }
        val map = HashMap<String, MutableList<SearchWord>>(indexed.size * 3)
        indexed.forEach { word ->
            val prefix = word.text.take(SymSpellPrefix)
            deletionKeys(prefix, MaxDistance).forEach { key ->
                map.getOrPut(key, ::ArrayList).add(word)
            }
        }
        map
    }
    val basicWords: Set<String> = entries.asSequence()
        .filter { it.rank <= BasicWordRank && ' ' !in it.text }
        .mapTo(CommonIrregularForms.toMutableSet(), SearchWord::text)

    init {
        words.forEach { word -> addToTrie(prefixes, word) }
        zhWords.forEach { word -> addToTrie(zhPrefixes, word) }
    }

    fun suggestions(typed: String, personal: List<SearchSuggestion>): List<SearchSuggestion> {
        val trimmed = typed.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.containsHan()) return chineseSuggestions(trimmed.searchKey(), personal)
        val query = typed.searchKey()
        if (query.isEmpty() || !SearchText.matches(query)) return emptyList()
        val candidates = LinkedHashMap<String, SearchSuggestion>()
        val exactDict = byText[query]
        val hasExactPersonal = personal.any { it.key == query }
        val personalLimit = if (exactDict != null && !hasExactPersonal) MaxSuggestions - 1 else MaxSuggestions
        personal.asSequence()
            .filter { it.key.startsWith(query) }
            .distinctBy(SearchSuggestion::key)
            .take(personalLimit)
            .forEach { candidates[it.key] = it }

        fun add(words: List<SearchWord>) {
            for (word in words) {
                if (candidates.size == MaxSuggestions) break
                candidates.putIfAbsent(word.text, SearchSuggestion(word.text, word.gloss))
            }
        }

        add(listOfNotNull(exactDict))
        add(prefixMatches(query))
        if (candidates.size < PrefixOnlyCount && query.length >= 2) {
            add(joinedMatches(query))
            if (!knows(query)) {
                add(fuzzyMatches(query).map(SpellingMatch::word))
                if (candidates.size < PrefixOnlyCount) {
                    stems(query).forEach { add(prefixMatches(it)) }
                }
            }
        }
        return candidates.values.toList()
    }

    fun quickGloss(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val key = trimmed.searchKey()
        val gloss = if (trimmed.containsHan()) zhByText[key]?.gloss else byText[key]?.gloss
        return gloss?.takeIf { it.isNotBlank() }
    }

    private fun chineseSuggestions(query: String, personal: List<SearchSuggestion>): List<SearchSuggestion> {
        if (query.isEmpty()) return emptyList()
        val candidates = LinkedHashMap<String, SearchSuggestion>()
        val exactDict = zhByText[query]
        val hasExactPersonal = personal.any { it.key == query }
        val personalLimit = if (exactDict != null && !hasExactPersonal) MaxSuggestions - 1 else MaxSuggestions
        personal.asSequence()
            .filter { it.key.startsWith(query) }
            .distinctBy(SearchSuggestion::key)
            .take(personalLimit)
            .forEach { candidates[it.key] = it }
        if (candidates.size < personalLimit) {
            personal.asSequence()
                .filter { it.key.contains(query) }
                .distinctBy(SearchSuggestion::key)
                .take(personalLimit - candidates.size)
                .forEach { candidates.putIfAbsent(it.key, it) }
        }

        fun add(words: List<SearchWord>) {
            for (word in words) {
                if (candidates.size == MaxSuggestions) break
                candidates.putIfAbsent(word.text, SearchSuggestion(word.text, word.gloss))
            }
        }

        add(listOfNotNull(exactDict))
        add(zhPrefixMatches(query))
        if (candidates.size < MaxSuggestions && query.length >= 2) add(substringMatches(query))
        return candidates.values.toList()
    }

    private fun addToTrie(root: TrieNode, word: SearchWord) {
        var node = root
        word.text.forEach { ch ->
            node = node.children.getOrPut(ch, ::TrieNode)
            if (node.best.size < MaxSuggestions) node.best.add(word)
        }
    }

    fun spelling(input: LookupInput): SearchSpelling? {
        val query = input.localSpellingKey() ?: return null
        if (knows(query)) return null

        val joined = joinedMatches(query)
        if (joined.size == 1) return SearchSpelling(input, listOf(joined.single().text), automatic = true)
        if (joined.size > 1) return SearchSpelling(input, joined.take(3).map(SearchWord::text), automatic = false)

        val tokens = query.split(' ')
        if (tokens.all(::knows)) return null
        val matches = fuzzyMatches(query).filter { match ->
            val corrected = match.word.text.split(' ')
            corrected.size == tokens.size && tokens.indices.all { i -> tokens[i] == corrected[i] || !knows(tokens[i]) }
        }
        val best = matches.firstOrNull() ?: return null
        val comparable = matches.takeWhile { it.distance == best.distance }.filter { it.word.rank <= CommonRank }
        val automatic = comparable.size == 1 && best.word == comparable.single().word &&
            query.length >= if (best.distance == 1) 4 else 8
        if (automatic) return SearchSpelling(input, listOf(best.word.text), automatic = true)
        val alternatives = matches.takeWhile { it.distance <= best.distance + 1 }.take(3)
        return alternatives.takeIf { it.size >= 2 }?.let {
            SearchSpelling(input, it.map { match -> match.word.text }, automatic = false)
        }
    }

    private fun knows(text: String): Boolean =
        text in byText || text in ProtectedColloquialisms || text in CommonIrregularForms ||
            stems(text).any { it in byText }

    private fun prefixMatches(text: String): List<SearchWord> {
        var node = prefixes
        text.forEach { ch -> node = node.children[ch] ?: return emptyList() }
        return node.best
    }

    private fun zhPrefixMatches(text: String): List<SearchWord> {
        var node = zhPrefixes
        text.forEach { ch -> node = node.children[ch] ?: return emptyList() }
        return node.best
    }

    private fun substringMatches(query: String): List<SearchWord> {
        val matches = ArrayList<SearchWord>()
        var scanned = 0
        for (word in zhWords) {
            if (matches.size >= MaxSuggestions || scanned >= TopChineseScanLimit) break
            scanned++
            if (word.text.contains(query)) matches.add(word)
        }
        return matches
    }

    private fun joinedMatches(query: String): List<SearchWord> =
        if (' ' in query) emptyList() else phrasesJoined[query].orEmpty()

    private fun fuzzyMatches(query: String): List<SpellingMatch> {
        if (query.length !in 2..MaxSpellingLength) return emptyList()
        val limit = if (query.length <= 4) 1 else MaxDistance
        val seen = HashSet<String>()
        val matches = ArrayList<SpellingMatch>()
        val distance = EditDistance(query, limit)
        for (key in deletionKeys(query.take(SymSpellPrefix), limit)) {
            for (word in deletes[key].orEmpty()) {
                if (abs(word.text.length - query.length) > limit || !seen.add(word.text)) continue
                val edits = distance.to(word.text)
                if (edits <= limit) matches.add(SpellingMatch(word, edits))
            }
        }
        return matches.sortedWith(compareBy({ it.distance }, { it.word.rank }, { it.word.text }))
    }

    private class TrieNode {
        val children: MutableMap<Char, TrieNode> = HashMap()
        val best = ArrayList<SearchWord>(2)
    }

    private data class SpellingMatch(val word: SearchWord, val distance: Int)

    companion object {
        fun read(reader: BufferedReader): SearchDictionary = SearchDictionary(readWords(reader))

        fun read(enReader: BufferedReader, zhReader: BufferedReader? = null): SearchDictionary =
            SearchDictionary(readWords(enReader), zhReader?.let(::readWords).orEmpty())

        fun readWords(reader: BufferedReader): List<SearchWord> = reader.useLines { lines ->
            lines.mapNotNull { line -> parseWord(line) }.toList()
        }

        private fun parseWord(line: String): SearchWord? {
            val parts = line.trimEnd('\r').split('\t', limit = 3)
            val rank = parts.firstOrNull()?.toIntOrNull() ?: return null
            if (parts.size < 2 || parts[1].isBlank()) return null
            return SearchWord(parts[1], parts.getOrElse(2) { "" }, rank)
        }
    }
}

internal fun searchPersonalEntries(
    history: List<HistoryEntry>,
    cards: List<SavedCard>,
): List<SearchSuggestion> {
    val entries = history.asSequence().map { SearchSuggestion(it.row.text, briefGloss(it.meaning)) } +
        cards.asSequence().map { SearchSuggestion(it.result.input.text, briefGloss(it.result.listMeaning)) }
    return entries.filter { SearchText.matches(it.key) || it.key.containsHan() }
        .distinctBy(SearchSuggestion::key).toList()
}

private fun briefGloss(text: String): String = text.lineSequence().firstOrNull().orEmpty()
    .replace(Spaces, " ").trim().take(36)

internal val ProtectedColloquialisms = setOf(
    "ain't", "coulda", "dunno", "gimme", "gonna", "gotta", "imma", "kinda", "lemme", "lotta",
    "nah", "nope", "outta", "shoulda", "sorta", "tbh", "tho", "thru", "wanna", "whatcha", "woulda", "y'all", "yep",
)

private val CommonIrregularForms = setOf(
    "am", "are", "is", "was", "were", "been", "has", "had", "did", "done",
    "began", "begun", "bent", "bit", "bitten", "blew", "blown", "bought", "broke", "broken", "brought", "built",
    "caught", "chose", "chosen", "came", "cut", "dealt", "drew", "drawn", "drank", "drunk", "drove", "driven",
    "ate", "eaten", "fell", "fallen", "felt", "fled", "flew", "flown", "forgot", "forgotten", "found", "froze", "frozen",
    "gave", "given", "got", "gotten", "grew", "grown", "heard", "held", "hid", "hidden", "hit", "hurt",
    "kept", "knew", "known", "laid", "led", "left", "lent", "lit", "lost", "made", "meant", "met",
    "paid", "put", "ran", "rode", "ridden", "rose", "risen", "said", "sang", "sung", "sat", "saw", "seen",
    "sent", "shook", "shaken", "shot", "shown", "shut", "slept", "sold", "spoke", "spoken", "spent", "stood",
    "stole", "stolen", "struck", "stuck", "swam", "swum", "swept", "taught", "thought", "took", "taken",
    "threw", "thrown", "told", "tore", "torn", "understood", "woke", "woken", "went", "gone", "wore", "worn",
    "won", "wrote", "written", "children", "feet", "geese", "men", "mice", "teeth", "women",
)

internal fun String.searchKey(): String = trim().replace('’', '\'').lowercase(Locale.ROOT).replace(Spaces, " ")

internal fun LookupInput.localSpellingKey(): String? = text.searchKey().takeIf { key ->
    key.length in 2..MaxSpellingLength && SearchText.matches(key) && key.count { it == ' ' } < 3 &&
        text.none(Char::isUpperCase) && format != LookupFormat.ENGLISH_SENTENCE
}

private fun stems(text: String): List<String> {
    if (' ' in text || text.length < 4) return emptyList()
    return when {
        text.endsWith("ies") && text.length >= 5 -> listOf(text.dropLast(3) + "y")
        text.endsWith("ing") && text.length >= 6 -> stemVariants(text.dropLast(3))
        text.endsWith("ed") && text.length >= 5 -> stemVariants(text.dropLast(2))
        text.endsWith("es") && text.length >= 5 -> listOf(text.dropLast(1), text.dropLast(2))
        text.endsWith("s") && !text.endsWith("ss") -> listOf(text.dropLast(1))
        else -> emptyList()
    }
}

internal fun String.isBasicExampleWord(basicWords: Set<String>): Boolean {
    val word = searchKey().substringBefore("'")
    return word in basicWords || stems(word).any { it in basicWords } || word in ExampleFunctionWords
}

private val ExampleFunctionWords = setOf(
    "a", "an", "the", "i", "me", "you", "he", "she", "it", "we", "they", "us", "them", "him", "her",
    "my", "your", "his", "its", "our", "their", "this", "these", "that", "those", "is", "am", "are",
    "was", "were", "be", "been", "has", "have", "had", "do", "did", "does", "and", "but", "or",
    "if", "as", "at", "by", "for", "from", "in", "into", "of", "on", "to", "with", "not", "can",
    "could", "will", "would", "should", "may", "must", "all", "some", "no", "what", "when", "who",
)

private fun stemVariants(base: String): List<String> =
    if (base.length >= 3 && base.last() == base[base.lastIndex - 1]) {
        listOf(base, base + "e", base.dropLast(1))
    } else {
        listOf(base, base + "e")
    }

private fun deletionKeys(text: String, distance: Int): Set<String> {
    val keys = LinkedHashSet<String>()
    fun add(value: String, remaining: Int) {
        if (!keys.add(value) || remaining == 0 || value.length < 2) return
        for (index in value.indices) add(value.removeRange(index, index + 1), remaining - 1)
    }
    add(text, distance)
    return keys
}

private class EditDistance(private val source: String, private val limit: Int) {
    private val rows = Array(3) { IntArray(source.length + limit + 1) }

    fun to(target: String): Int {
        for (j in 0..target.length) rows[0][j] = j
        for (i in 1..source.length) {
            val row = rows[i % 3]
            val previous = rows[(i - 1) % 3]
            row[0] = i
            for (j in 1..target.length) {
                val cost = if (source[i - 1] == target[j - 1]) 0 else 1
                row[j] = minOf(row[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && source[i - 1] == target[j - 2] && source[i - 2] == target[j - 1]) {
                    row[j] = minOf(row[j], rows[(i - 2) % 3][j - 2] + 1)
                }
            }
        }
        return rows[source.length % 3][target.length]
    }
}

private val Spaces = Regex("\\s+")
private val SearchText = Regex("[a-z][a-z' -]*")
private const val MaxSuggestions = 6
private const val TopChineseScanLimit = 20_000
private const val PrefixOnlyCount = 4
private const val SymSpellPrefix = 7
private const val SymSpellMaxRank = 25_000
private const val MaxDistance = 2
private const val MaxSpellingLength = 48
private const val CommonRank = 12_000
private const val BasicWordRank = 1_500
