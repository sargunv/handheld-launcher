package dev.sargunv.handheld.data.library

import co.touchlab.kermit.Logger
import dev.sargunv.handheld.data.JsonFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/**
 * The shape of each cover's art, width over height, by its URL, as it was when it last loaded, kept
 * in [file]. The server doesn't say how big its art is, and the art is rarely its platform's box
 * shape, so a cover takes its shape from here before its art has loaded, offline and after a
 * restart too. A new shape shows at once and goes to the file after, as the settings do.
 */
class CoverAspects(file: File, scope: CoroutineScope) {
  private val stored = JsonFile(file, Aspects.serializer())
  private val current = MutableStateFlow(stored.read()?.aspects.orEmpty())

  /** The shape of the art at [url] when it last loaded, or null when it never has. */
  operator fun get(url: String): Float? = current.value[url]

  /** Notes that the art at [url] loaded at [aspect]. */
  fun record(url: String, aspect: Float) {
    if (current.value[url] != aspect) current.update { it + (url to aspect) }
  }

  init {
    // Undispatched, so it's following the shapes before any change. Shapes that come while a
    // write runs go in the next one.
    scope.launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) {
      current.drop(1).conflate().collect {
        try {
          stored.write(Aspects(it))
        } catch (e: IOException) {
          Logger.withTag("CoverAspects").w(e) { "Couldn't write $file" }
        }
      }
    }
  }

  @Serializable private data class Aspects(val aspects: Map<String, Float> = emptyMap())
}
