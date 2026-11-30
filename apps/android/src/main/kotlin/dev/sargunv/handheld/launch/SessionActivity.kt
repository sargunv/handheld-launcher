package dev.sargunv.handheld.launch

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import co.touchlab.kermit.Logger
import dev.sargunv.handheld.achievements.answer
import dev.sargunv.handheld.achievements.message
import dev.sargunv.handheld.data.settings.AButtonPosition
import dev.sargunv.handheld.data.settings.InputSettings
import dev.sargunv.handheld.domain.GameKey
import dev.sargunv.handheld.exposeTestTags
import dev.sargunv.handheld.handheldApp
import dev.sargunv.handheld.rememberSecondaryDisplay
import dev.sargunv.handheld.secondaryDisplay
import dev.sargunv.handheld.session.AchievementEvent
import dev.sargunv.handheld.session.AchievementOptions
import dev.sargunv.handheld.session.AchievementsReply
import dev.sargunv.handheld.session.AchievementsRequest
import dev.sargunv.handheld.session.GameSession
import dev.sargunv.handheld.session.GameSessionView
import dev.sargunv.handheld.session.LowerScreenView
import dev.sargunv.handheld.session.SessionException
import dev.sargunv.handheld.session.SessionListener
import dev.sargunv.handheld.session.SessionOptions
import dev.sargunv.handheld.session.startSession
import dev.sargunv.handheld.ui.dualscreen.DualScreen
import dev.sargunv.handheld.ui.dualscreen.DualScreenLayout
import dev.sargunv.handheld.ui.focus.FocusRoot
import dev.sargunv.handheld.ui.input.ActionInputRoot
import dev.sargunv.handheld.ui.input.HeldKeys
import dev.sargunv.handheld.ui.manual.GameManual
import dev.sargunv.handheld.ui.manual.manualOf
import dev.sargunv.handheld.ui.play.GameOverlay
import dev.sargunv.handheld.ui.play.PlayLowerScreen
import dev.sargunv.handheld.ui.play.QuickMenu
import dev.sargunv.handheld.ui.play.QuickMenuState
import dev.sargunv.handheld.ui.play.StateSlotsPanel
import dev.sargunv.handheld.ui.play.Toast
import dev.sargunv.handheld.ui.play.ToastState
import dev.sargunv.handheld.ui.play.unlockedToast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What [SessionActivity] plays: the core and content, where its saves and save states go, one file
 * per slot, how it's controlled, and how it takes part in RetroAchievements.
 */
@Serializable
data class SessionLaunch(
  val game: GameKey,
  val title: String,
  val core: String,
  val content: String,
  val saveDir: String,
  val saveRam: String,
  val states: List<String>,
  val input: InputSettings,
  /**
   * The core's options that draw a two-screen system's screens stacked, for playing on two
   * displays, or none for a one-screen system.
   */
  val stackedScreensOptions: Map<String, String>,
  /** The bottom screen's share of the stacked frame's width, centred, or null for all of it. */
  val lowerScreenWidthShare: Float?,
  val achievementsConsole: Int?,
  val hardcore: Boolean,
  /** The emulator the game's save syncs under, or null when it doesn't sync. */
  val saveEmulator: String? = null,
)

/**
 * A game in the built-in session, full screen. Back, or a controller's guide button, pauses it and
 * opens the quick menu over it. A two-screen system's game, on a device with a second display,
 * shows its bottom screen there.
 */
class SessionActivity : ComponentActivity() {
  private lateinit var view: GameSessionView
  private lateinit var menu: ComposeView
  private var session: GameSession? = null
    set(value) {
      field = value
      view.session = value
      lowerView?.session = value
    }

  private val launch by lazy {
    Json.decodeFromString<SessionLaunch>(intent.getStringExtra(EXTRA_LAUNCH)!!)
  }

  /** The game's lower screen on the second display, while it shows. */
  private var lowerView: LowerScreenView? = null

  /**
   * Whether the game draws its two screens stacked for showing on two displays, as decided when it
   * started.
   */
  private var twoScreens = false

  /** Whether the session turned down the lower screen, so the game plays on one display. */
  private var lowerUnsupported by mutableStateOf(false)
  private val heldKeys = HeldKeys()

  /** Whether the play has heard how the game ended. */
  private var ended = false

  /** The quick menu, once the session has started. */
  private var quickMenu by mutableStateOf<QuickMenuState?>(null)

  /** The quick menu's hold on the session, once it has started. */
  private var sessionMenu by mutableStateOf<SessionQuickMenu?>(null)

  /**
   * The game's manual, once it's read from the library, when RomM has one. The quick menu and the
   * lower screen share it, so they show the same page.
   */
  private var manual by mutableStateOf<GameManual?>(null)

  /** Whether the quick menu is open, and the game paused under it. */
  private var menuOpen by mutableStateOf(false)

  /** The toasts over the game, such as unlocked achievements. */
  private val toasts = ToastState()

  /**
   * The keys pressed in the menu, including the one that opened it, so the rest of each press
   * (repeats and release) stays from the game once the menu closes.
   */
  private val menuKeys = mutableSetOf<Int>()

  private val listener =
    object : SessionListener {
      override fun coreQuit() {
        log.i { "the core quit" }
        runOnUiThread { stopAndFinish() }
      }

      override fun achievementEvent(event: AchievementEvent) {
        val toast =
          when (event) {
            is AchievementEvent.Unlocked ->
              unlockedToast(event.achievement.title, event.achievement.points.toInt())
            is AchievementEvent.Failed -> Toast("RetroAchievements", event.reason.message())
          }
        runOnUiThread { toasts.show(toast) }
      }

      override fun achievementsRequest(request: AchievementsRequest, reply: AchievementsReply) {
        lifecycleScope.launch(Dispatchers.IO) {
          handheldApp.retroAchievementsClient.answer(request, reply)
        }
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    window.decorView.setBackgroundColor(Color.BLACK)
    WindowCompat.setDecorFitsSystemWindows(window, false)
    WindowCompat.getInsetsController(window, window.decorView).apply {
      hide(WindowInsetsCompat.Type.systemBars())
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
    twoScreens = launch.stackedScreensOptions.isNotEmpty() && secondaryDisplay() != null
    view = GameSessionView(this)
    view.aIsEast = launch.input.aButtonPosition == AButtonPosition.East
    // The menu draws over the game's surface, which shows through where it's clear.
    menu =
      ComposeView(this).apply {
        // Closed, the menu can't take the focus from the game.
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        setContent { SessionContent() }
      }
    setContentView(
      FrameLayout(this).apply {
        addView(view, MATCH_PARENT, MATCH_PARENT)
        addView(menu, MATCH_PARENT, MATCH_PARENT)
      },
    )
    view.requestFocus()
    onBackPressedDispatcher.addCallback(this) {
      when {
        menuOpen -> quickMenu?.back()
        session != null -> openMenu()
        else -> stopAndFinish()
      }
    }
    lifecycleScope.launch { manual = handheldApp.data.manualOf(launch.game) }
    lifecycleScope.launch { start() }
  }

  /**
   * What shows over the game on this display, and on the second display when there is one. While
   * the game runs, its toasts and fast forward's mark show over it, and the second display shows
   * the game's lower screen with [twoScreens], or else the black [PlayLowerScreen], which a tap
   * wakes to show the manual and the saves, and a shortcut to the quick menu. While the quick menu
   * is open, it shows over the game, with the save-state slots for touch on the second display.
   */
  @Composable
  private fun SessionContent() {
    val secondary = rememberSecondaryDisplay()
    val separate = secondary.display != null
    val lowerScreen = twoScreens && separate && !lowerUnsupported
    val state = quickMenu
    if (!menuOpen) {
      GameOverlay(toasts, fastForward = state?.fastForward == true, Modifier.exposeTestTags())
    }
    if (menuOpen && state != null) {
      val layout = if (separate) DualScreenLayout.Separate else DualScreenLayout.Single
      ActionInputRoot(heldKeys, Modifier.exposeTestTags()) {
        FocusRoot {
          Box(Modifier.fillMaxSize()) {
            DualScreen(
              layout,
              primary = { QuickMenu(state, manual = manual) },
              secondary = { StateSlotsPanel(state) },
            )
          }
        }
      }
    }
    secondary.Show {
      Box(Modifier.fillMaxSize()) {
        if (lowerScreen) {
          LowerScreen()
        } else {
          // It stays composed under the slots, so its timers carry on through the menu.
          val record by remember { handheldApp.data.record(launch.game) }.collectAsState(null)
          PlayLowerScreen(
            launch.title,
            record,
            launch.saveEmulator,
            manual = manual,
            achievements = sessionMenu?.let { it::achievements },
            onMenu = ::openMenu,
          )
        }
        if (menuOpen && state != null) StateSlotsPanel(state)
      }
    }
  }

  /** The game's lower screen, which the session presents to while it's composed. */
  @Composable
  private fun LowerScreen() {
    AndroidView(
      factory = { context ->
        LowerScreenView(context).also {
          it.onUnsupported = { lowerUnsupported = true }
          it.touchable = !menuOpen
          it.session = session
          lowerView = it
        }
      },
      modifier = Modifier.fillMaxSize(),
      onRelease = {
        it.session = null
        if (lowerView === it) lowerView = null
      },
    )
  }

  /** Pauses the game and opens the quick menu over it. */
  private fun openMenu() {
    if (menuOpen || session == null) return
    // Not running releases what the game held, and the menu takes the focus, which the game can't
    // hold meanwhile, so the game hears nothing until the menu closes.
    val state = quickMenu ?: return
    view.running = false
    lowerView?.touchable = false
    setGameFocusable(false)
    state.open()
    menu.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    menuOpen = true
  }

  /** Closes the quick menu, and runs the game again with the controls back in its hands. */
  private fun closeMenu() {
    if (!menuOpen) return
    menuOpen = false
    menu.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
    setGameFocusable(true)
    lowerView?.touchable = true
    view.running = true
    view.requestFocus()
  }

  private fun setGameFocusable(focusable: Boolean) {
    view.isFocusable = focusable
    view.isFocusableInTouchMode = focusable
  }

  /** Stops the session, which writes its save memory, and closes. */
  private fun stopAndFinish() {
    if (isFinishing) return
    stopSession()
    finish()
  }

  /**
   * Stops the session, which writes its save memory, and tells the play how that went. Calls still
   * on their way to the session, such as the quick menu's, find it stopped.
   */
  private fun stopSession() {
    val stopping = session ?: return
    session = null
    val saveError =
      try {
        stopping.stop()
        null
      } catch (e: SessionException) {
        log.e(e) { "couldn't write the save memory" }
        e.label()
      }
    end(SessionEnd.Stopped(saveError))
  }

  /** Tells the play how the game ended, the first time only. */
  private fun end(outcome: SessionEnd) {
    if (ended) return
    ended = true
    handheldApp.plays.sessionEnded(outcome)
  }

  override fun onPause() {
    super.onPause()
    // Something else closed the session, such as HOME, which clears the launcher's task to bring
    // it to the front. The save memory is written now, before the launcher resumes.
    if (isFinishing) stopSession()
  }

  private suspend fun start() {
    val achievements = achievementOptions()
    val started =
      try {
        startSession(options(achievements), listener)
      } catch (e: SessionException) {
        log.e(e) { "can't start the session" }
        end(SessionEnd.StartFailed(e.label()))
        finish()
        return
      }
    val hold =
      SessionQuickMenu(
        session = { session },
        title = launch.title,
        statePaths = launch.states,
        hardcore = achievements?.hardcore == true,
        achievementsOn = achievements != null,
        store = handheldApp.data.settings,
        onResume = ::closeMenu,
        onQuit = ::stopAndFinish,
      )
    sessionMenu = hold
    quickMenu = QuickMenuState(hold, lifecycleScope).also(::keepScreenOnUnlessIdle)
    session = started
    followSettings(hold)
  }

  /**
   * Follows the settings the quick menu changes while the game is paused: where the A button sits
   * applies at once, and turning hardcore off ends it for the rest of the session. Turning it on
   * waits for the next start, as RetroAchievements requires.
   */
  private fun followSettings(hold: SessionQuickMenu) {
    lifecycleScope.launch {
      handheldApp.data.settings.settings.collect { settings ->
        view.aIsEast = settings.input.aButtonPosition == AButtonPosition.East
        if (!settings.achievements.hardcore) hold.leaveHardcore()
      }
    }
  }

  /**
   * Keeps the screen on while the game runs, and while the quick menu is open until it dims for
   * being idle: from then on the screen sleeps as the system's timeout says.
   */
  private fun keepScreenOnUnlessIdle(menu: QuickMenuState) {
    lifecycleScope.launch {
      snapshotFlow { menuOpen && menu.dimmed }
        .collect { idle ->
          if (idle) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
          else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
  }

  /**
   * How the game takes part in RetroAchievements: when the device is signed in and the platform has
   * achievements, with the account's token and the hardcore setting the launcher passed.
   */
  private suspend fun achievementOptions(): AchievementOptions? {
    val console = launch.achievementsConsole
    if (console == null) {
      log.i { "RetroAchievements has no achievements for the game's platform" }
      return null
    }
    val account = handheldApp.retroAchievementsStore.load()
    if (account == null) {
      log.i { "not signed in to RetroAchievements" }
      return null
    }
    return AchievementOptions(
      username = account.username,
      token = account.token,
      consoleId = console.toUInt(),
      hardcore = launch.hardcore,
    )
  }

  private fun options(achievements: AchievementOptions?) =
    SessionOptions(
      corePath = launch.core,
      contentPath = launch.content,
      // A zipped game whose core can't open zips is extracted here.
      contentCacheDir = File(cacheDir, "session-content").path,
      systemDir = File(filesDir, "system").path,
      saveDir = launch.saveDir,
      saveRamPath = launch.saveRam,
      coreOptions = if (twoScreens) launch.stackedScreensOptions else emptyMap(),
      lowerScreenWidthShare = launch.lowerScreenWidthShare.takeIf { twoScreens },
      achievements = achievements,
    )

  @SuppressLint("RestrictedApi")
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    heldKeys.track(ComposeKeyEvent(event))
    // Back opens the menu through the back callback. The guide button, which games never get, does
    // what back does, for controllers without a back button.
    val key = event.keyCode
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
      // A new press starts over, even if an earlier one's release went to another window.
      menuKeys -= key
      if (key == KeyEvent.KEYCODE_BUTTON_MODE) {
        menuKeys += key
        onBackPressedDispatcher.onBackPressed()
        return true
      } else if (menuOpen) {
        menuKeys += key
      }
    } else if (key in menuKeys) {
      if (event.action == KeyEvent.ACTION_UP) menuKeys -= key
      if (!menuOpen) return true
    }
    // The game takes its controls while the menu is closed, wherever the focus is.
    if (!menuOpen && view.dispatchKeyEvent(event)) return true
    return super.dispatchKeyEvent(event)
  }

  override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
    (!menuOpen && view.dispatchGenericMotionEvent(event)) || super.dispatchGenericMotionEvent(event)

  override fun onDestroy() {
    // The session still runs here only when the activity is destroyed without finishing. One
    // destroyed while it starts ends the play too.
    stopSession()
    end(SessionEnd.Stopped(saveError = null))
    super.onDestroy()
  }

  companion object {
    private const val EXTRA_LAUNCH = "launch"

    /** The intent that plays [launch]. */
    fun intent(context: Context, launch: SessionLaunch): Intent =
      Intent(context, SessionActivity::class.java)
        .putExtra(EXTRA_LAUNCH, Json.encodeToString(launch))
  }
}

private val log = Logger.withTag("SessionActivity")
