package dev.sargunv.handheld.ui

/**
 * A note's text: [label], what happened, and on the line under it the [detail], such as why, when
 * there's one.
 */
fun labelled(label: String, detail: String?): String =
  if (detail.isNullOrBlank()) label else "$label\n$detail"
