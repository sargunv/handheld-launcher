package dev.sargunv.handheld.data.library

import dev.sargunv.handheld.data.cache.LibraryCache
import dev.sargunv.handheld.domain.LibraryGame
import dev.sargunv.handheld.domain.LocalGame
import dev.sargunv.handheld.domain.Rom
import java.text.Normalizer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart

/**
 * Finds games by title, among the server's library as this device last saw it and [localGames], so
 * it works offline.
 */
class LibrarySearch
internal constructor(
  private val library: LibraryCache,
  private val localGames: Flow<List<LocalGame>>,
) {
  /**
   * The games whose titles match each [query] in turn, best match first, and again whenever the
   * library changes. A blank query matches nothing. A new query drops the search for the one
   * before, so it can follow the player's typing. The server's games show at once; local games join
   * once the device's scan knows them, which takes a scan by content.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun results(query: Flow<String>): Flow<List<LibraryGame>> =
    combine(
        query.distinctUntilChanged(),
        library.titles(),
        localGames.onStart { emit(emptyList()) },
        ::Triple,
      )
      .mapLatest { (text, titles, local) ->
        val match = TitleQuery(text)
        if (match.isEmpty) return@mapLatest emptyList()
        val romRanks = titles.mapNotNull { rom -> match.rank(rom.title)?.let { rom.id to it } }
        val ranks = romRanks.toMap()
        val roms = library.roms(romRanks.map { it.first }).map { it to ranks.getValue(it.id) }
        val locals = local.mapNotNull { game -> match.rank(game.title)?.let { game to it } }
        // Best match first, then by title, a ROM before a local game of the same title.
        (roms + locals)
          .sortedWith(compareBy({ it.second }, { it.first.sortKey }, { it.first !is Rom }))
          .map { it.first }
      }

  /** The games whose titles match [query], as [results] finds them. */
  fun results(query: String): Flow<List<LibraryGame>> = results(flowOf(query))
}

/**
 * What the player typed, as the words a title has to hold. Matching ignores case, accents and
 * punctuation, and each word may match anywhere in the title, so "zelda link" finds "The Legend of
 * Zelda: A Link to the Past" and "pokemon" finds "Pokémon".
 */
internal class TitleQuery(text: String) {
  private val words = fold(text).split(' ').filter { it.isNotEmpty() }
  private val phrase = words.joinToString(" ")

  val isEmpty: Boolean
    get() = words.isEmpty()

  /**
   * How well [title] matches, best first: [EXACT], a [PREFIX] of the whole title, each word at the
   * [WORD_START] of one of the title's, or a match [ANYWHERE]. Null when it doesn't match.
   */
  fun rank(title: String): Int? {
    if (isEmpty) return null
    val folded = fold(title)
    if (words.any { it !in folded }) return null
    val titleWords = folded.split(' ')
    return when {
      folded == phrase -> EXACT
      folded.startsWith(phrase) -> PREFIX
      words.all { word -> titleWords.any { it.startsWith(word) } } -> WORD_START
      else -> ANYWHERE
    }
  }

  companion object {
    const val EXACT = 0
    const val PREFIX = 1
    const val WORD_START = 2
    const val ANYWHERE = 3

    /**
     * [text] in lowercase without accents, with each run of other than letters and digits as one
     * space.
     */
    fun fold(text: String): String =
      Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Diacritics, "")
        .replace(Separators, " ")
        .trim()

    private val Diacritics = Regex("\\p{Mn}+")
    private val Separators = Regex("[^\\p{L}\\p{N}]+")
  }
}
