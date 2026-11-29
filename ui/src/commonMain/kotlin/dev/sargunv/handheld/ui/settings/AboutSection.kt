package dev.sargunv.handheld.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import dev.sargunv.handheld.ui.about.APP_LICENCE
import dev.sargunv.handheld.ui.about.SourceUrl
import dev.sargunv.handheld.ui.design.SettingRow
import dev.sargunv.handheld.ui.places.AppState

/** The About section: the version, licence and source, and a row that opens About with [onOpen]. */
internal fun LazyListScope.about(state: AppState, onOpen: () -> Unit) {
  item(key = "version") {
    SettingRow("settings:about:version", "Version", state.platform.appInfo.version)
  }
  item(key = "licence") { SettingRow("settings:about:licence", "Licence", APP_LICENCE) }
  item(key = "source") {
    SettingRow("settings:about:source", "Source", SourceUrl.removePrefix("https://"))
  }
  item(key = "open") {
    SettingRow("settings:about:open", "Third-party licences", null, onConfirm = onOpen)
  }
}
